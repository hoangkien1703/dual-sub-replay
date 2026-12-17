package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import com.kienhoang.dualsubreplay.data.wordCore
import kotlin.math.abs

private val senseWords = Regex("\\S+")
private val particles = setOf("in", "out", "up", "down", "off", "on", "away", "back", "over", "apart")
private val particleVerbs =
    setOf(
        "bring",
        "call",
        "come",
        "cut",
        "draw",
        "figure",
        "find",
        "get",
        "give",
        "go",
        "keep",
        "let",
        "look",
        "make",
        "move",
        "pick",
        "point",
        "pull",
        "put",
        "run",
        "set",
        "show",
        "take",
        "throw",
        "turn",
        "work",
    )
private val clauseStarts =
    connectors + setOf("that", "where", "who", "what", "how", "why", "unless", "since", "though", "even", "before", "after")
private val subjectStarts = setOf("i", "ill", "im", "ive", "you", "we", "he", "she", "it", "they", "theyre", "weve", "youre")
private val unfinished =
    openWords + clauseStarts +
        setOf("you", "she", "he", "it", "as", "not", "am", "be", "been", "being", "should", "could", "do", "did", "does", "a", "an")

private val dependentEndings =
    setOf(
        "a",
        "an",
        "the",
        "my",
        "our",
        "his",
        "her",
        "their",
        "your",
        "its",
        "into",
        "of",
        "to",
        "can",
        "could",
        "will",
        "would",
        "should",
    )

/**
 * A display cue can linger several seconds past its last spoken word. Extend one open
 * translation unit across a tight word boundary, including overlapping pieces with the
 * same end time. Do not let the exception grow a chain of separate utterances.
 */
internal fun canExtendSenseUnit(
    display: List<SubtitleSegment>,
    previous: CaptionTranslationUnit,
    next: CaptionTranslationUnit,
): Boolean {
    val first = display[previous.indices.first()]
    val left = display[previous.indices.last()]
    val right = display[next.indices.first()]
    val end = display[next.indices.last()].endMs
    if (end - first.startMs > 12_000L || previous.text.length + next.text.length > 168) return false
    val extended = left.endMs - first.startMs > MAX_UNIT_DURATION_MS || previous.text.length > MAX_UNIT_CHARACTERS
    if (extended && end > left.endMs) return false
    val last = previous.text.trimEnd().substringAfterLast(' ')
    val head = wordCore(next.text.trimStart().substringBefore(' '))
    if (last.isEmpty() || last.last() in ",;:—" || head.isEmpty() || head in connectors) return false
    val a = left.words.lastOrNull()
    val b = right.words.firstOrNull()
    if (a != null && b != null && (b.startMs <= a.startMs || b.startMs - a.endMs > MAX_JOIN_PAUSE_MS)) return false
    // Overlapping auto-captions can share the final display time. Keep their short
    // tail with the extended unit, instead of stranding a preposition on its own.
    if (extended && end == left.endMs && next.text.length <= MAX_SENTENCE_TAIL_CHARACTERS) return true
    val tail = wordCore(last)
    return tail in dependentEndings || SenseBoundaryPlanner.openPreposition(tail) || SenseBoundaryPlanner.subjectAndCopula(tail, head) ||
        last.endsWith("'s") || last.endsWith("’s") ||
        (
            head in particles &&
                previous.text
                    .split(' ')
                    .takeLast(4)
                    .any { wordCore(it) in particleVerbs }
        )
}

internal fun englishSenseGroups(sentence: SubtitleSegment): List<SubtitleSegment> {
    val original = legacyEnglishSenseGroups(sentence)
    val candidate = plannedSenseRows(sentence, original) ?: return original
    // Permit a half-second of slack for a short, uninterrupted self-explanation.
    if (original.size == 1 && sentence.endMs - sentence.startMs <= 6500 &&
        reformulation.containsMatchIn(sentence.originalText) &&
        sentence.words.zipWithNext().none { (a, b) -> b.startMs - a.endMs >= 350 }
    ) {
        return original
    }
    if (original.size < 2 || original.any { it.endMs - it.startMs !in 900L..6000L }) return candidate
    if (original.first().startMs != sentence.startMs || original.last().endMs != sentence.endMs ||
        original.zipWithNext().any { (a, b) -> a.endMs != b.startMs } ||
        original.any { row -> row.words.any { it.startMs < row.startMs || it.endMs > row.endMs } }
    ) {
        return candidate
    }
    return if (losesProtectedPhrase(original, candidate)) original else candidate
}

private val reformulation = Regex("""\b(?:(?:i|we|you) mean|that is to say|in other words)\b""", RegexOption.IGNORE_CASE)
private val comparison = Regex("""^the (?:more|less|fewer|better|worse|[a-z]+er)\b""", RegexOption.IGNORE_CASE)

/** Keep a clear paired comparison or a separable verb when both plans fit the speech clock. */
internal fun losesProtectedPhrase(
    original: List<SubtitleSegment>,
    candidate: List<SubtitleSegment>,
): Boolean {
    val starts = candidate.map { it.originalText.lowercase() }
    if (original.count { comparison.containsMatchIn(it.originalText) } >= 2 &&
        starts.count(comparison::containsMatchIn) < 2
    ) {
        return true
    }
    return candidate.zipWithNext().any { (left, right) ->
        val before =
            left.originalText
                .split(' ')
                .takeLast(4)
                .map(::wordCore)
        val after = right.originalText.split(' ').map(::wordCore)
        val head = after.first()
        val splitVerb = head in particles && after.getOrNull(1) in phrases && before.any { it in particleVerbs }
        val splitInstrument =
            head == "with" && after.drop(1).take(5).any { it in connectors } &&
                hasParticleBeforePhrase(left.originalText) &&
                original.drop(1).any { wordCore(it.originalText.substringBefore(' ')) in connectors }
        (splitVerb || splitInstrument) && original.none { it.startMs == right.startMs }
    }
}

// Only extend a separable verb across a following prepositional phrase. A plain
// "with" can introduce a coordinated noun list which should remain together.
private fun hasParticleBeforePhrase(text: String): Boolean {
    val words = text.split(' ').map(::wordCore)
    return (1 until words.lastIndex).any { i ->
        words[i] in particles && words[i + 1] in phrases &&
            words.subList(maxOf(0, i - 4), i).any { it in particleVerbs }
    }
}

/** Compare whole plans. A weak boundary costs more than letting the learner read a few extra words. */
internal fun legacyEnglishSenseGroups(sentence: SubtitleSegment): List<SubtitleSegment> {
    val text = sentence.originalText
    val tokens = senseWords.findAll(text).toList()
    if (tokens.size < 5 || sentence.words.isEmpty()) return listOf(sentence)
    val cores = tokens.map { wordCore(it.value) }
    val timed = sentence.words.takeIf { it.size == tokens.size && it.map { word -> wordCore(word.text) } == cores }
    val costs = IntArray(tokens.size + 1)
    val next = IntArray(tokens.size)
    for (i in tokens.indices.reversed()) {
        val gap = if (timed == null || i == 0) 0 else timed[i].startMs - timed[i - 1].endMs
        val edge = if (i == 0) 0 else senseCost(cores, i, tokens[i - 1].value, gap)
        costs[i] = Int.MAX_VALUE
        for (j in i until tokens.size) {
            val width = tokens[j].range.last - tokens[i].range.first + 1
            if (width > 78 && j > i) break
            val duration = if (timed == null) 0L else timed[j].endMs - timed[i].startMs
            val cost = edge + groupCost(width, j - i + 1, duration) + costs[j + 1]
            if (cost < costs[i]) {
                costs[i] = cost
                next[i] = j + 1
            }
        }
    }
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < tokens.size) {
        var end = next[start]
        while (timed != null && end < tokens.size && timed[end].startMs <= timed[end - 1].startMs) end++
        chunks += text.substring(tokens[start].range.first, tokens[end - 1].range.last + 1)
        start = end
    }
    val compact = compactGroups(chunks, timed)
    if (compact.size == 1) return listOf(sentence)
    val rows = SubtitleMerger.buildSplitSegments(sentence, compact)
    // A partial anchor list must not acquire estimates or split two words with the same onset.
    if (rows.flatMap { it.words } != sentence.words ||
        rows.zipWithNext().any { (a, b) -> a.words.last().startMs >= b.words.first().startMs }
    ) {
        return listOf(sentence)
    }
    return rows
}

private fun groupCost(
    width: Int,
    count: Int,
    duration: Long,
): Int {
    val over = (width - 48).coerceIn(0, 200)
    val short =
        when (count) {
            1 -> 210
            2 -> 52
            else -> 0
        }
    val fleeting = if (duration in 1L..999L) 14 + ((1_000 - duration) / 22).toInt() else 0
    val long = ((duration - 5_500).coerceIn(0, 30_000) / 60).toInt()
    return 20 + short + fleeting + abs(width - 39) / 3 + over * over / 3 + long
}

private fun senseCost(
    words: List<String>,
    i: Int,
    previous: String,
    gap: Long,
): Int {
    val left = words[i - 1]
    val right = words[i]
    val particle = (i..minOf(words.lastIndex, i + 3)).firstOrNull { words[it] in particles }
    val verb = (maxOf(0, i - 4) until i).lastOrNull { words[it] in particleVerbs }
    return when {
        previous.last() in ",;:—" -> -46
        verb != null && particle != null && particle - verb <= 4 && words.subList(verb + 1, particle).none { it in clauseStarts } -> 450
        left in particles && verb != null && (right in phrases || right in clauseStarts) -> -15
        attachedObject(left, right) -> 260
        SenseBoundaryPlanner.openPreposition(left) || SenseBoundaryPlanner.subjectAndCopula(left, right) -> 300
        left in unfinished || previous.endsWith("'s") || previous.endsWith("’s") -> 300
        else -> groupStartCost(right, words.getOrNull(i + 1), gap)
    }
}

private val objectHeads =
    setOf("give", "gives", "gave", "show", "shows", "tell", "told", "saw", "ask", "asked", "about", "around", "behind", "than")

private fun attachedObject(
    left: String,
    right: String,
): Boolean =
    (left in objectHeads && (right == "you" || right == "it")) ||
        (left == "lot" && right == "of") || (left == "focus" && right == "on")

private fun groupStartCost(
    right: String,
    following: String?,
    gap: Long,
): Int =
    when {
        right in connectors && following in subjectStarts -> -22
        right in connectors -> -10
        right in clauseStarts -> -6
        right == "the" && (following == "more" || following == "less") -> -14
        right == "on" && following in clauseStarts -> 8
        right == "i" && following == "mean" -> 18
        right == "you" || right == "it" -> 18
        right in subjectStarts -> -2
        gap >= 350 -> -4
        right in phrases -> 8
        else -> 64
    }

private fun compactGroups(
    chunks: List<String>,
    timed: List<SubtitleWord>?,
): List<String> {
    // Chinese often moves an instrument in front of the action. Keep the two together
    // if they fit, leaving the following coordinated action as a separate replay.
    val compact = chunks.toMutableList()
    val starts = chunks.runningFold(0) { total, group -> total + senseWords.findAll(group).count() }.toMutableList()
    for (i in compact.lastIndex downTo 1) {
        if (timed != null && timed[starts[i + 1] - 1].endMs - timed[starts[i - 1]].startMs > 6_000) continue
        val previous = compact[i - 1]
        val nextGroup = compact[i]
        val particle = wordCore(previous.substringAfterLast(' ')) in particles
        if (particle && wordCore(nextGroup.substringBefore(' ')) in phrases &&
            nextGroup.contains(" with ") && previous.length + nextGroup.length < 68
        ) {
            compact[i - 1] = "$previous $nextGroup"
            compact.removeAt(i)
            starts.removeAt(i)
        }
    }
    return compact
}
