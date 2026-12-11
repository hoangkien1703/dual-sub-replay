package com.kienhoang.dualsubreplay.data

/** The live line shows at most about this many characters: the newest sentences of a long turn. */
internal const val LIVE_TRANSCRIPT_LINE_CHARS = 120

private val SENTENCE_ENDS = setOf('.', '!', '?', '。', '！', '？', '…')

/**
 * Turns the live transcription's interim and finished text into the line to show (GitHub build only,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). Finished text may come as the whole turn
 * so far (Smart mode) or as the next piece; interim text may or may not repeat the finished part. Both
 * are handled, so no words show twice. A finished turn's line stays until the next turn's words come.
 */
internal class LiveTranscriptAssembler(
    private val maxChars: Int = LIVE_TRANSCRIPT_LINE_CHARS,
) {
    private var finished = ""
    private var interim = ""
    private var turnDone = false

    /** The line to show now, or null before any words. */
    val line: String?
        get() = lineTail(joinSpoken(finished, interim), maxChars).takeIf(String::isNotBlank)

    fun interim(text: String): String? {
        startTurnIfDone()
        val words = text.trim()
        interim = if (finished.isNotEmpty() && words.startsWith(finished)) words.removePrefix(finished).trim() else words
        return line
    }

    fun final(text: String): String? {
        startTurnIfDone()
        val words = text.trim()
        finished =
            when {
                finished.isEmpty() || words.startsWith(finished) -> words
                finished.endsWith(words) -> finished
                else -> joinSpoken(finished, words)
            }
        interim = ""
        return line
    }

    fun turnDone() {
        turnDone = true
    }

    fun reset() {
        finished = ""
        interim = ""
        turnDone = false
    }

    private fun startTurnIfDone() {
        if (!turnDone) return
        finished = ""
        interim = ""
        turnDone = false
    }
}

/** [first] then [second], with a space between them unless either side is written without spaces (Chinese, Japanese). */
internal fun joinSpoken(
    first: String,
    second: String,
): String {
    if (first.isEmpty()) return second
    if (second.isEmpty()) return first
    return if (noSpaces(first.last()) || noSpaces(second.first())) first + second else "$first $second"
}

private fun noSpaces(char: Char): Boolean =
    when (Character.UnicodeScript.of(char.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.THAI,
        -> true
        else -> char in "。、！？「」"
    }

/**
 * The end of [text] that fits [maxChars]: from the first sentence start that fits, else from the
 * first word that does. A long turn shows its newest sentences rather than its first.
 */
internal fun lineTail(
    text: String,
    maxChars: Int,
): String {
    val trimmed = text.trim()
    if (trimmed.length <= maxChars) return trimmed
    val earliest = trimmed.length - maxChars
    val sentence =
        (earliest until trimmed.length).firstOrNull { index ->
            index > 0 && trimmed[index - 1] in SENTENCE_ENDS && (trimmed[index].isWhitespace() || noSpaces(trimmed[index]))
        }
    if (sentence != null) return trimmed.substring(sentence).trim()
    val word = (earliest until trimmed.length).firstOrNull { index -> trimmed[index - 1].isWhitespace() }
    return trimmed.substring(word ?: earliest).trim()
}

/**
 * The language [text] is written in, when its letters say so: Korean, Japanese, Chinese, Thai, Russian,
 * Arabic, Hebrew, Hindi or Greek. Null for Latin letters, which many languages share.
 */
internal fun scriptLanguage(text: String): String? {
    val counts = HashMap<Character.UnicodeScript, Int>()
    text.codePoints().filter(Character::isLetter).forEach { point ->
        val script = Character.UnicodeScript.of(point)
        counts[script] = (counts[script] ?: 0) + 1
    }
    val kana = (counts[Character.UnicodeScript.HIRAGANA] ?: 0) + (counts[Character.UnicodeScript.KATAKANA] ?: 0)
    return when {
        (counts[Character.UnicodeScript.HANGUL] ?: 0) > 0 -> "ko"
        kana > 0 -> "ja"
        (counts[Character.UnicodeScript.HAN] ?: 0) > 0 -> "zh"
        else -> counts.maxByOrNull { it.value }?.key?.let(SCRIPT_LANGUAGES::get)
    }
}

private val SCRIPT_LANGUAGES =
    mapOf(
        Character.UnicodeScript.THAI to "th",
        Character.UnicodeScript.CYRILLIC to "ru",
        Character.UnicodeScript.ARABIC to "ar",
        Character.UnicodeScript.HEBREW to "he",
        Character.UnicodeScript.DEVANAGARI to "hi",
        Character.UnicodeScript.GREEK to "el",
    )
