package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.translation.writtenWithoutSpaces

/**
 * Splits one whole-sentence translation across the sentence's short display rows.
 *
 * [cuts] are the source-character offsets where rows 2..n start inside a source sentence of
 * [sourceLength] characters. When [prefixTranslations] (the translation of the source text before
 * each cut) are available, a cut is placed after as many translated words as its prefix produced;
 * otherwise it is placed proportionally. Each cut then snaps to nearby punctuation, else to a word
 * edge (a character edge for scripts without spaces). Boundaries only move forward, so the slices
 * keep the translation's word order and joining them reproduces it.
 */
internal fun translationSlices(
    translated: String,
    sourceLength: Int,
    cuts: List<Int>,
    prefixTranslations: List<String>? = null,
): List<String> {
    val text = translated.trim()
    if (cuts.isEmpty() || sourceLength <= 0) return listOf(text)
    val weak = weakBreaks(text)
    val strong = strongBreaks(text).toSet()
    val hasSpaces = text.any(Char::isWhitespace)
    val window = maxOf(4, text.length / (cuts.size + 1) / 3)
    val boundaries = mutableListOf<Int>()
    cuts.forEachIndexed { index, cut ->
        val previous = boundaries.lastOrNull() ?: 0
        val remaining = cuts.size - index - 1
        // The prefix came out word for word as the start of the whole translation (the AI's rows): cut exactly there.
        val exact = exactBoundary(text, prefixTranslations?.getOrNull(index))
        if (exact != null && exact > previous && weak.count { it > exact } >= remaining) {
            boundaries += exact
            return@forEachIndexed
        }
        val ideal = idealBoundary(text, weak, sourceLength, cut, prefixTranslations?.getOrNull(index))
        // Prefer leaving one break for every later row, so later rows are not left empty.
        val roomy = weak.filter { it > previous && weak.count { later -> later > it } >= remaining }
        val open = roomy.ifEmpty { weak.filter { it > previous } }
        val previousCut = if (index == 0) 0 else cuts[index - 1]
        val context =
            SliceBreakContext(
                text = text,
                weak = weak,
                strong = strong,
                hasSpaces = hasSpaces,
                previous = previous,
                ideal = ideal,
                window = window,
                remaining = remaining,
                leftSourceShare = (cut - previousCut).coerceAtLeast(0).toFloat() / sourceLength,
                rightSourceShare = (sourceLength - cut).coerceAtLeast(0).toFloat() / sourceLength,
            )
        boundaries += open.minByOrNull { pos -> breakScore(context, pos) } ?: text.length
    }
    val starts = listOf(0) + boundaries
    val ends = boundaries + text.length
    return starts.indices.map { index -> text.substring(starts[index], maxOf(starts[index], ends[index])).trim() }
}

private data class SliceBreakContext(
    val text: String,
    val weak: List<Int>,
    val strong: Set<Int>,
    val hasSpaces: Boolean,
    val previous: Int,
    val ideal: Int,
    val window: Int,
    val remaining: Int,
    val leftSourceShare: Float,
    val rightSourceShare: Float,
)

private fun idealBoundary(
    text: String,
    weak: List<Int>,
    sourceLength: Int,
    cut: Int,
    prefixTranslation: String?,
): Int {
    val proportional = (cut.coerceIn(0, sourceLength).toLong() * text.length / sourceLength).toInt()
    val prefix = prefixTranslation?.trim()?.trimEnd { it in BREAK_PUNCTUATION }?.trim()
    if (prefix.isNullOrEmpty() || text.isEmpty()) return proportional
    val prefixPos =
        if (text.none(Char::isWhitespace)) {
            prefix.length.takeIf { it < text.length }
        } else {
            val words = prefix.split(WHITESPACE_RUN).size
            weak.getOrNull(words - 1)
        } ?: return proportional
    // A fragmented prefix (especially SOV→SVO) can translate into nearly the whole sentence; ignore runaway skew.
    val sourceShare = cut.coerceIn(0, sourceLength).toFloat() / sourceLength
    val prefixShare = prefixPos.toFloat() / text.length
    val maxDrift = if (prefixMatchesStart(text, prefix)) ALIGNED_PREFIX_MAX_DRIFT else UNALIGNED_PREFIX_MAX_DRIFT
    return if (kotlin.math.abs(prefixShare - sourceShare) <= maxDrift) prefixPos else proportional
}

/** True when at least half of [prefix]'s words match the opening words of [text] in order. */
private fun prefixMatchesStart(
    text: String,
    prefix: String,
): Boolean {
    if (text.none(Char::isWhitespace)) {
        val check = minOf(prefix.length, text.length)
        if (check == 0) return false
        val common = (0 until check).takeWhile { text[it] == prefix[it] }.size
        return common * 2 >= check
    }
    val prefixWords = prefix.split(WHITESPACE_RUN)
    val textWords = text.split(WHITESPACE_RUN)
    if (prefixWords.isEmpty()) return false
    val limit = minOf(prefixWords.size, textWords.size)
    val common =
        (0 until limit)
            .takeWhile { i ->
                cleanWord(prefixWords[i]).equals(cleanWord(textWords[i]), ignoreCase = true)
            }.size
    return common >= 2 && common * 2 >= prefixWords.size
}

private fun breakScore(
    ctx: SliceBreakContext,
    pos: Int,
): Int {
    val dist = kotlin.math.abs(pos - ctx.ideal)
    var score = dist
    if (pos in ctx.strong && dist <= ctx.window) score -= STRONG_PUNCTUATION_BONUS
    if (!ctx.hasSpaces) return score + cjkSlicePenalty(ctx.text, pos)
    val afterWord = wordAt(ctx.text, pos)
    val beforeWord = wordBefore(ctx.text, pos)
    if (cleanWord(afterWord).lowercase() in CLAUSE_STARTERS && dist <= ctx.window) score -= CLAUSE_STARTER_BONUS
    if (splitsProperName(beforeWord, afterWord)) score += PROPER_NAME_SPLIT_PENALTY
    if (isDanglingPrefixWord(beforeWord)) score += DANGLING_WORD_PENALTY
    val totalWords = ctx.weak.size + 1
    if (totalWords >= MIN_WORDS_FOR_ORPHAN_GUARD) {
        val wordsLeft = ctx.weak.count { it in (ctx.previous + 1)..pos }
        val wordsRight = ctx.weak.count { it > pos } + 1
        if (ctx.remaining == 0 && wordsRight == 1 && ctx.rightSourceShare >= ORPHAN_SOURCE_SHARE) {
            score += ORPHAN_WORD_PENALTY
        }
        if (wordsLeft == 1 && ctx.leftSourceShare >= ORPHAN_SOURCE_SHARE && pos !in ctx.strong) {
            score += ORPHAN_WORD_PENALTY
        }
    }
    return score
}

private fun cjkSlicePenalty(
    text: String,
    pos: Int,
): Int {
    if (pos <= 0 || pos >= text.length) return 0
    val before = text[pos - 1]
    val after = text[pos]
    if (after in CJK_SLICE_NO_START) return CJK_FORBIDDEN_PENALTY
    val beforeScript = Character.UnicodeScript.of(before.code)
    val afterScript = Character.UnicodeScript.of(after.code)
    val kanaToWord =
        beforeScript == Character.UnicodeScript.HIRAGANA &&
            (afterScript == Character.UnicodeScript.HAN || afterScript == Character.UnicodeScript.KATAKANA)
    if (kanaToWord) {
        return if (before in JAPANESE_SLICE_MODIFIERS) CJK_MODIFIER_PENALTY else -CJK_WORD_START_BONUS
    }
    if (before in CHINESE_SLICE_MODIFIERS) return CJK_MODIFIER_PENALTY
    if (before in CHINESE_SLICE_CLAUSE_ENDS || after in CHINESE_SLICE_CLAUSE_STARTS) return -CJK_CLAUSE_BONUS
    return 0
}

/** True when breaking between two mid-sentence capitalized words would split a proper name (Nhật | Bản, New | York). */
private fun splitsProperName(
    before: String,
    after: String,
): Boolean {
    if (before.isEmpty() || after.isEmpty()) return false
    if (before.last() in BREAK_PUNCTUATION) return false
    val firstBefore = before.firstOrNull(Char::isLetter) ?: return false
    val firstAfter = after.firstOrNull(Char::isLetter) ?: return false
    return firstBefore.isUpperCase() && firstAfter.isUpperCase()
}

private fun isDanglingPrefixWord(before: String): Boolean {
    if (before.isEmpty() || before.last() in BREAK_PUNCTUATION) return false
    return cleanWord(before).lowercase() in DANGLING_PREFIX_WORDS
}

private fun wordAt(
    text: String,
    pos: Int,
): String {
    var end = pos
    while (end < text.length && !text[end].isWhitespace()) end++
    return text.substring(pos, end)
}

private fun wordBefore(
    text: String,
    pos: Int,
): String {
    var end = pos
    while (end > 0 && text[end - 1].isWhitespace()) end--
    var start = end
    while (start > 0 && !text[start - 1].isWhitespace()) start--
    return text.substring(start, end)
}

private fun cleanWord(word: String): String = word.trim { !it.isLetterOrDigit() }

/** Where [prefix] ends when [text] starts with it and a new word follows, else null. */
private fun exactBoundary(
    text: String,
    prefix: String?,
): Int? {
    val trimmed = prefix?.trim()?.takeIf { it.isNotEmpty() && it.length < text.length } ?: return null
    if (!text.startsWith(trimmed)) return null
    val end = skipSpaces(text, trimmed.length)
    // Mirror joinRows even when a name or number introduces spaces elsewhere in the sentence.
    val joined = writtenWithoutSpaces(trimmed.last()) && writtenWithoutSpaces(text.getOrNull(end))
    val wordEdge = joined || end > trimmed.length || text.none(Char::isWhitespace)
    return end.takeIf { wordEdge && it < text.length }
}

/** Positions right after clause or sentence punctuation (skipping following spaces). */
private fun strongBreaks(text: String): List<Int> =
    text.indices
        .filter { index -> text[index] in BREAK_PUNCTUATION && index < text.lastIndex }
        .map { index -> skipSpaces(text, index + 1) }
        .filter { it in 1 until text.length }
        .distinct()

/** Word starts; without spaces (Japanese, Chinese, Thai) any character edge is a break. */
private fun weakBreaks(text: String): List<Int> {
    if (text.none(Char::isWhitespace)) {
        return (1 until text.length).filterNot { Character.isLowSurrogate(text[it]) }
    }
    return text.indices
        .filter { index -> index > 0 && !text[index].isWhitespace() && text[index - 1].isWhitespace() }
}

private fun skipSpaces(
    text: String,
    from: Int,
): Int {
    var index = from
    while (index < text.length && text[index].isWhitespace()) index++
    return index
}

private val WHITESPACE_RUN = Regex("\\s+")
private const val BREAK_PUNCTUATION = ",;:.!?，、。！？；：…"
private const val ALIGNED_PREFIX_MAX_DRIFT = 0.28f
private const val UNALIGNED_PREFIX_MAX_DRIFT = 0.20f
private const val ORPHAN_SOURCE_SHARE = 0.20f
private const val MIN_WORDS_FOR_ORPHAN_GUARD = 4
private const val STRONG_PUNCTUATION_BONUS = 24
private const val CLAUSE_STARTER_BONUS = 10
private const val PROPER_NAME_SPLIT_PENALTY = 40
private const val DANGLING_WORD_PENALTY = 14
private const val ORPHAN_WORD_PENALTY = 45
private const val CJK_WORD_START_BONUS = 5
private const val CJK_CLAUSE_BONUS = 3
private const val CJK_MODIFIER_PENALTY = 4
private const val CJK_FORBIDDEN_PENALTY = 30
private const val CJK_SLICE_NO_START = "ーァィゥェォッャュョヮヵヶぁぃぅぇぉっゃゅょゎ」』）)】》、，。！？!?…・"
private const val JAPANESE_SLICE_MODIFIERS = "のないただっんる"
private const val CHINESE_SLICE_MODIFIERS = "的地得"
private const val CHINESE_SLICE_CLAUSE_ENDS = "了着过吗呢吧"
private const val CHINESE_SLICE_CLAUSE_STARTS = "但而并却就才都也还在把被给和与"

private val CLAUSE_STARTERS =
    (
        "and but so or because when while where which that who if although though until before after since " +
            "mà khi để vì nhưng và nếu hoặc bởi rằng thì nên còn " +
            "pero porque cuando aunque que donde " +
            "mais parce quand " +
            "aber weil wenn dass und oder"
    ).split(' ').toSet()

private val DANGLING_PREFIX_WORDS =
    (
        "the a an of to in on at for with by from into onto " +
            "as my your his her its our their this that these those " +
            "ở của đến trong với cho từ về tại trên dưới theo " +
            "các những một mọi cái chiếc mà và hoặc"
    ).split(' ').toSet()
