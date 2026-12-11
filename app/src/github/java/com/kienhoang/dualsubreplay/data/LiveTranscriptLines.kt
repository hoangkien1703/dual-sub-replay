package com.kienhoang.dualsubreplay.data

/** The live line shows at most about this many characters: the newest sentences of a long turn. */
internal const val LIVE_TRANSCRIPT_LINE_CHARS = 120

/** A speaker who goes on this many words without a full stop gets a sentence cut there, so it is translated in time. */
internal const val LIVE_SENTENCE_MAX_WORDS = 20

private val SENTENCE_ENDS = setOf('.', '!', '?', '。', '！', '？', '…')

/**
 * Turns the live transcription's interim and finished text into the line to show (GitHub build only,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). Finished text may come as the whole turn
 * so far (Smart mode) or as the next piece; interim text may or may not repeat the finished part. Both
 * are handled, so no words show twice. A finished turn's line stays until the next turn's words come.
 * Finished text is also handed out once, a sentence at a time ([takeSentences], [takeRest]), so each
 * sentence is translated once rather than again with every new word (owner pick 2026-12-12).
 */
internal class LiveTranscriptAssembler(
    private val maxChars: Int = LIVE_TRANSCRIPT_LINE_CHARS,
    private val maxWords: Int = LIVE_SENTENCE_MAX_WORDS,
) {
    private var finished = ""
    private var interim = ""
    private var turnDone = false

    /** How much of this turn's [finished] text was already handed out as sentences. */
    private var handedOut = 0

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
        handedOut = 0
    }

    /**
     * The finished sentences not handed out yet: each ends with a full stop (or ?, !), or is cut after
     * [maxWords] words. The words after the last one wait for more.
     */
    fun takeSentences(): List<String> {
        val sentences = mutableListOf<String>()
        while (true) {
            val rest = finished.substring(handedOut.coerceAtMost(finished.length))
            if (rest.isBlank()) break
            val cut = sentenceEnd(rest) ?: wordLimit(rest, maxWords) ?: break
            val sentence = rest.substring(0, cut).trim()
            if (sentence.isNotEmpty()) sentences += sentence
            handedOut += cut
        }
        return sentences
    }

    /**
     * Whatever was said and not handed out yet, interim words included, at the end of a turn or a
     * session: cut into sentences like [takeSentences], since a turn often comes finished all at once.
     */
    fun takeRest(): List<String> {
        var rest = joinSpoken(finished.substring(handedOut.coerceAtMost(finished.length)).trim(), interim.trim())
        handedOut = finished.length
        interim = ""
        val sentences = mutableListOf<String>()
        while (rest.isNotBlank()) {
            val cut = sentenceEnd(rest)?.takeIf { it < rest.trimEnd().length } ?: wordLimit(rest, maxWords) ?: rest.length
            val sentence = rest.substring(0, cut).trim()
            if (sentence.isNotEmpty()) sentences += sentence
            rest = rest.substring(cut)
        }
        return sentences
    }

    private fun startTurnIfDone() {
        if (!turnDone) return
        finished = ""
        interim = ""
        turnDone = false
        handedOut = 0
    }
}

/** Where the first sentence of [text] ends (after its full stop and any closing quote), or null when none does yet. */
internal fun sentenceEnd(text: String): Int? {
    for (index in text.indices) {
        if (text[index] !in SENTENCE_ENDS) continue
        var end = index + 1
        while (end < text.length && text[end] in SENTENCE_CLOSERS) end++
        val next = text.getOrNull(end)
        if (next == null || next.isWhitespace() || noSpaces(text[index]) || noSpaces(next)) return end
    }
    return null
}

/** Where [text]'s first [maxWords] words end, when it has more than that; else null. */
internal fun wordLimit(
    text: String,
    maxWords: Int,
): Int? {
    var words = 0
    var inWord = false
    for (index in text.indices) {
        val space = text[index].isWhitespace()
        if (!space && !inWord) {
            if (words == maxWords) return index
            words++
        }
        inWord = !space
    }
    return null
}

private val SENTENCE_CLOSERS = setOf('"', '\'', '”', '’', ')', '」', '』')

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

/**
 * Pairs Gemini Live Translate's two running texts, what was heard and its translation, into finished
 * sentences (GitHub build only, owner pick 2026-12-12): both come as pieces that only grow, so a sentence
 * is handed out once it has ended on both sides and more words follow it. The two sides are paired one
 * sentence each, in order; what is left at the end of a turn goes out as one last pair.
 */
internal class LiveTranslationPairer {
    private var heard = ""
    private var said = ""

    /** The words heard and translated since the last pair. */
    val original: String get() = heard.trim()
    val translation: String get() = said.trim()

    fun heard(piece: String) {
        heard = growText(heard, piece)
    }

    fun translated(piece: String) {
        said = growText(said, piece)
    }

    /** The sentences finished on both sides, original to translation, oldest first. */
    fun takePairs(): List<Pair<String, String>> {
        val pairs = mutableListOf<Pair<String, String>>()
        while (true) {
            heard = heard.trimStart()
            said = said.trimStart()
            val heardEnd = sentenceEnd(heard)?.takeIf { it < heard.length } ?: break
            val saidEnd = sentenceEnd(said)?.takeIf { it < said.length } ?: break
            pairs += heard.substring(0, heardEnd).trim() to said.substring(0, saidEnd).trim()
            heard = heard.substring(heardEnd)
            said = said.substring(saidEnd)
        }
        return pairs
    }

    /** Everything not paired yet, as one pair; null when nothing is left. */
    fun takeRest(): Pair<String, String>? {
        val pair = original to translation
        heard = ""
        said = ""
        return pair.takeIf { it.first.isNotEmpty() || it.second.isNotEmpty() }
    }
}

/** [text] grown by [piece]: a piece is usually the next words (spaces kept), but may repeat all so far. */
internal fun growText(
    text: String,
    piece: String,
): String = if (text.isNotEmpty() && piece.startsWith(text)) piece else text + piece
