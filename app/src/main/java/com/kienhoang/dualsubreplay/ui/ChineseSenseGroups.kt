package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.ChineseMorphology
import com.kienhoang.dualsubreplay.data.SentenceSlice
import kotlin.math.abs

private const val PUNCTUATION = "，、。！？；：…,.!?;:"
private const val INCOMPLETE = "的把被与和或而并但只在从对着将为让给向跟"
private val transitions =
    mapOf(
        "and" to listOf("并", "而且", "然后", "和", "还", "以及", "又", "把"),
        "but" to listOf("但", "不过", "然而", "可是"),
        "because" to listOf("因为", "由于"),
        "with" to listOf("只带", "只有", "用", "带着", "和"),
        "through" to listOf("穿过", "通过", "从", "到"),
        "so" to listOf("所以", "因此"),
        "if" to listOf("如果", "假如"),
        "when" to listOf("当", "在"),
        "or" to listOf("或", "还是"),
    )

internal fun String.hasHan(): Boolean = any { it in '\u3400'..'\u9fff' }

internal fun SentenceSlice.sourceRows(): List<String> = (listOf(0) + cuts + text.length).zipWithNext { a, b -> text.substring(a, b).trim() }

/** Never cut inside a known word. Spaces in a Chinese sentence often surround just one Latin name. */
private fun wordEdges(text: String): List<Int> {
    val words = ChineseMorphology.morphemes(text)
    val edges = words?.map { it.start } ?: text.indices.filterNot { Character.isLowSurrogate(text[it]) }
    return edges.filter { p ->
        p > 0 && text[p] !in PUNCTUATION && !text[p].isWhitespace() &&
            !(text[p - 1].isAsciiWord() && text[p].isAsciiWord()) &&
            !Character.isLowSurrogate(text[p])
    }
}

private fun Char.isAsciiWord() = code < 128 && isLetterOrDigit()

internal fun senseSlices(
    sentence: SentenceSlice,
    translation: String,
    hints: List<String>?,
): List<String> {
    val text = translation.trim()
    val edges = wordEdges(text)
    if (edges.size < sentence.cuts.size) return translationSlices(text, sentence.text.length, sentence.cuts)
    val source = sentence.sourceRows()
    val cuts = mutableListOf(0)
    for ((n, cut) in sentence.cuts.withIndex()) {
        val next = source[n + 1].substringBefore(' ').lowercase()
        val starts = transitions[next].orEmpty()
        val hint =
            hints
                ?.getOrNull(n)
                ?.trim()
                ?.takeIf { it.isNotBlank() && text.startsWith(it) }
                ?.length
        val ideal = hint ?: (cut.toLong() * text.length / sentence.text.length).toInt()
        val available = edges.dropLast(sentence.cuts.lastIndex - n).filter { it > cuts.last() }
        val window = (text.length / source.size / 2).coerceIn(3, 10)
        val edge =
            available.minBy { offset ->
                val distance = abs(offset - ideal)
                val prior = text[offset - 1]
                val benefit =
                    when {
                        distance > window -> 0
                        starts.any { text.startsWith(it, offset) } -> 34
                        prior in INCOMPLETE -> -22
                        offset == hint -> 28
                        prior in PUNCTUATION -> 20
                        else -> 0
                    }
                distance * 4 - benefit
            }
        cuts += edge
    }
    return (cuts + text.length).zipWithNext { a, b -> text.substring(a, b).trim() }
}

private val bareClassifier = Regex("[一两兩三四五六七八九十这這那每某几幾][个個片处處座条條块塊种種只隻件把张張本辆輛]$")
private val locationHead = Regex("(?:a|an|the|this|that) (?:area|place|spot|region|location|zone)$", RegexOption.IGNORE_CASE)
private val locationClause = Regex("^(.+?[一这這那][个個片处處])([^，。！？；、,!?]{4,})的(地方|地区|地區|区域|區域|地点|地點)([。！？.!?]?)$")

/** Chinese often puts the place noun after a whole relative clause. Keep the noun on
 * the English side of "where" only when the source and the Chinese head both agree. */
internal fun locationRows(
    sentence: SentenceSlice,
    translation: String,
    forDisplay: Boolean = true,
): List<String>? {
    if (sentence.cuts.size != 1) return null
    val (first, last) = sentence.sourceRows()
    if (!locationHead.containsMatchIn(first) || !last.startsWith("where ", ignoreCase = true)) return null
    val (start, clause, place, end) = locationClause.matchEntire(translation.trim())?.destructured ?: return null
    if (clause.last() in INCOMPLETE || clause.any { it in "个個片处處" }) return null
    return listOf("$start$place，", clause + end).takeUnless { forDisplay && unsafeSenseRows(listOf(first, last), it) }
}

private val number = Regex("""[0-9]+(?:[.,:][0-9]+)*""")
private val pairedMarkers =
    listOf(
        Regex("""\bif\b""", RegexOption.IGNORE_CASE) to Regex("如果|假如|倘若"),
        Regex("""\bunless\b""", RegexOption.IGNORE_CASE) to Regex("除非"),
        Regex("""\b(?:although|though)\b""", RegexOption.IGNORE_CASE) to Regex("虽然|雖然|尽管|儘管"),
        Regex("""\bbecause\b""", RegexOption.IGNORE_CASE) to Regex("因为|因為|由于|由於"),
        Regex("""\bnever\b""", RegexOption.IGNORE_CASE) to Regex("从未|從未|从来没|從來沒|从来不|從來不"),
    )

/** Only compare an anchor if it identifies a single row on each side. Silence is not a mismatch. */
private fun shiftedAnchor(
    groups: List<String>,
    rows: List<String>,
): Boolean {
    for ((english, chinese) in pairedMarkers) {
        val source = groups.indices.singleOrNull { english.containsMatchIn(groups[it]) } ?: continue
        val target = rows.indices.singleOrNull { chinese.containsMatchIn(rows[it]) } ?: continue
        if (source != target) return true
    }
    if (groups.none { group -> group.any(Char::isDigit) }) return false

    fun numbers(lines: List<String>) = lines.map { line -> number.findAll(line).map { it.value }.toSet() }

    val left = numbers(groups)
    val right = numbers(rows)
    return left.indices.any { i ->
        left[i].any { value ->
            value !in right[i] && left.count { value in it } == 1 && right.count { value in it } == 1
        }
    }
}

/** Run the same checks on local, provider, repaired and cached cuts before granting row-level trust. */
internal fun unsafeSenseRows(
    groups: List<String>,
    rows: List<String>,
): Boolean {
    if (rows.size != groups.size || rows.any { it.isBlank() }) return true
    val spoken = groups.map { it.trimEnd { c -> c in PUNCTUATION }.lowercase() }
    val parts = rows.map { it.trimEnd { c -> c in PUNCTUATION } }
    if (parts.indices.any { i -> (0 until i).any { j -> parts[i] == parts[j] && spoken[i] != spoken[j] } }) return true
    if (rows.indices.any { i -> onlyFiller(rows[i], groups[i]) }) return true
    return shiftedAnchor(groups, rows) || confirmedSenseShift(groups, rows)
}

/** Reject a cut based only on character counts, especially if an instrument has moved to the front. */
internal fun reliableLocalSlices(
    sentence: SentenceSlice,
    rows: List<String>,
    forDisplay: Boolean = true,
): Boolean {
    if (rows.size != sentence.cuts.size + 1 || rows.any { it.isBlank() } || uncertainCuts(sentence, rows) != 0) return false
    val groups = sentence.sourceRows()
    return !misplacedConnective(groups, rows) && (!forDisplay || !unsafeSenseRows(groups, rows))
}

/** A moved phrase must have a matching anchor on the source side. */
internal fun hasMovedPhrase(
    groups: List<String>,
    rows: List<String>,
): Boolean =
    (1 until groups.size).any { i ->
        transitions[groups[i].substringBefore(' ').lowercase()].orEmpty().any { rows[i].startsWith(it) }
    }

private val subjects = setOf("我", "你", "您", "他", "她", "它", "我们", "你们", "他们", "她们", "它们", "大家")

private val fillerWords = setOf("um", "uh", "ah", "oh", "well", "and", "er")

private fun onlyFiller(
    text: String,
    source: String,
): Boolean =
    text.isNotEmpty() && text.all { it in "嗯呃额啊唔哦噢" || it in PUNCTUATION || it.isWhitespace() } &&
        source.split(' ').any { it.trimEnd { c -> c in PUNCTUATION }.lowercase() !in fillerWords }

internal fun misplacedConnective(
    groups: List<String>,
    rows: List<String>,
): Boolean =
    (1 until groups.size).any { i ->
        val next = groups[i].substringBefore(' ').lowercase()
        val markers = transitions[next].orEmpty()
        val prior = rows[i - 1].trimEnd { it in PUNCTUATION }
        when {
            rows[i - 1].endsWith("、") -> true
            onlyFiller(prior, groups[i - 1]) -> true
            prior.endsWith("看") && groups[i].startsWith("and look ", ignoreCase = true) &&
                !groups[i - 1].contains("look", ignoreCase = true) -> true
            prior in subjects && ' ' in groups[i - 1].trim() -> true
            bareClassifier.containsMatchIn(prior) -> true
            markers.any { rows[i].startsWith(it) } -> false
            next == "with" -> prior.startsWith("用") || subjects.any { prior.startsWith("${it}用") }
            else -> markers.any { prior.endsWith(it) }
        }
    }

private val thoughtVerbs = setOf("remember", "know", "think", "wonder", "recall", "understand", "ask", "decide")

private fun startsEmbeddedQuestion(
    previous: String,
    next: String,
    translation: String,
): Boolean =
    next.startsWith("what ", ignoreCase = true) && previous.substringAfterLast(' ').lowercase() in thoughtVerbs &&
        (translation.contains("什么") || translation.contains("什麼")) && translation.first() !in "了的着过"

/** Punctuation, a valid prefix, or the next clause's connective is stronger evidence than a ratio. */
internal fun uncertainCuts(
    sentence: SentenceSlice,
    rows: List<String>,
): Int {
    val source = sentence.sourceRows()
    return rows.dropLast(1).indices.count { i ->
        val end = rows[i].lastOrNull()
        val next = transitions[source[i + 1].substringBefore(' ').lowercase()].orEmpty()
        val matched = next.any { rows[i + 1].startsWith(it) } || startsEmbeddedQuestion(source[i], source[i + 1], rows[i + 1])
        end == null || end in INCOMPLETE || (end !in PUNCTUATION && !matched)
    }
}
