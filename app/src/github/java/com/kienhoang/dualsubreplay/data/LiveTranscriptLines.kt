package com.kienhoang.dualsubreplay.data

/** The live line shows at most about this many characters: the newest sentences of a long turn. */
internal const val LIVE_TRANSCRIPT_LINE_CHARS = 120

/** A speaker who goes on this many words without a full stop gets a sentence cut there, so it is translated in time. */
internal const val LIVE_SENTENCE_MAX_WORDS = 20

private val SENTENCE_ENDS = setOf('.', '!', '?', '。', '！', '？', '…')

/** What the live caption line shows: [text], plus [tentativeStart] where growing interim words begin. */
internal data class LiveLineSnapshot(
    val text: String,
    val tentativeStart: Int = text.length,
)

/**
 * Turns the live transcription's interim and finished text into the line to show (GitHub build only,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). Finished text may come as the whole turn
 * so far (Smart mode), a revised turn, or the next piece; interim text may repeat the finished part or
 * the tail of the previous turn. Both are handled so no words show twice. Completed sentences and long
 * stabilized clauses are also extracted during continuous speech so translations don't stall waiting for
 * a long pause, and deduplicated when the final turn arrives.
 */
internal class LiveTranscriptAssembler(
    private val maxChars: Int = LIVE_TRANSCRIPT_LINE_CHARS,
    private val maxWords: Int = LIVE_SENTENCE_MAX_WORDS,
) {
    /** This turn's finished words. */
    private var turnFinished = ""
    private var interim = ""
    private var turnDone = false

    /**
     * The unfinished end of the last turn, shown and handed out with this turn's first sentence: a short
     * pause ends Gemini's turn partway through a sentence, which used to make a row of half a sentence.
     */
    private var carried = ""

    /** What [endTurn] kept for the next turn's [carried]. */
    private var nextCarry = ""

    /** Whether [carried] already went out at the start of an early sentence from [interim]. */
    private var carriedHandedOut = false

    /** The words carried over and this turn's finished words. */
    private val finished: String
        get() = mergeSpoken(carried, turnFinished)

    /** How much of this turn's [finished] text was already handed out as sentences. */
    private var handedOut = 0

    /** How much of the current [interim] text was already handed out early during continuous speech. */
    private var interimHandedOut = 0

    /** Normalized token sets of sentences emitted early from [interim] in this turn, to skip duplicates on Final. */
    private val emittedInterim = mutableListOf<List<String>>()

    /** Trailing words from the previous finalized turn, to strip post-final overlap at the start of the next interim. */
    private var previousTail = emptyList<String>()

    /** The line to show now, or null before any words. */
    val line: String?
        get() = snapshot()?.text

    /** Current display text plus [LiveLineSnapshot.tentativeStart] where interim words start. */
    fun snapshot(): LiveLineSnapshot? {
        val full = mergeSpoken(finished, interim)
        val shown = lineTail(full, maxChars).takeIf(String::isNotBlank) ?: return null
        val pending = interim.trim()
        val tentativeStart =
            when {
                pending.isEmpty() -> shown.length
                shown.endsWith(pending) -> (shown.length - pending.length).coerceAtLeast(0)
                else -> 0
            }
        return LiveLineSnapshot(shown, tentativeStart)
    }

    fun interim(text: String): String? {
        startTurnIfDone()
        val raw = text.trim()
        val stripped =
            when {
                turnFinished.isNotEmpty() && raw.startsWith(turnFinished) -> raw.removePrefix(turnFinished).trim()
                carried.isNotEmpty() && turnFinished.isEmpty() && raw.startsWith(carried) -> raw.removePrefix(carried).trim()
                finished.isEmpty() && previousTail.isNotEmpty() -> stripTailOverlap(raw, previousTail)
                else -> raw
            }
        if (!stripped.startsWith(interim.take(interimHandedOut.coerceAtMost(interim.length)))) {
            interimHandedOut = 0
        }
        interim = stripped
        return line
    }

    fun final(text: String): String? {
        startTurnIfDone()
        val words = text.trim().let { if (carried.isNotEmpty() && it.startsWith(carried)) it.removePrefix(carried).trim() else it }
        turnFinished =
            when {
                turnFinished.isEmpty() || words.startsWith(turnFinished) || isRevisedTurn(turnFinished, words) -> words
                turnFinished.endsWith(words) -> turnFinished
                else -> mergeSpoken(turnFinished, words)
            }
        handedOut = handedOut.coerceAtMost(finished.length)
        interim = ""
        interimHandedOut = 0
        return line
    }

    fun turnDone() {
        previousTail = normalizedWords(finished).takeLast(PREVIOUS_TAIL_WORDS)
        turnDone = true
    }

    /**
     * Ends Gemini's turn: hands out its finished sentences like [takeRest], but keeps a short unfinished
     * end (no full stop, fewer than maxWords words) to begin the next turn's line, so a sentence cut by a
     * short pause becomes one row. [takeRest] at the end of a session hands the kept words out.
     */
    fun endTurn(): List<String> {
        val sentences = takeRest().toMutableList()
        val last = sentences.lastOrNull()
        if (last != null && sentenceEnd(last) == null && wordCount(last) < maxWords) {
            sentences.removeAt(sentences.lastIndex)
            nextCarry = last
        }
        turnDone()
        return sentences
    }

    fun reset() {
        turnFinished = ""
        carried = ""
        nextCarry = ""
        carriedHandedOut = false
        interim = ""
        turnDone = false
        handedOut = 0
        interimHandedOut = 0
        emittedInterim.clear()
        previousTail = emptyList()
    }

    /**
     * Completed sentences or stabilized clauses inside [interim] during continuous speech (before Final arrives):
     * a punctuated sentence followed by at least [INTERIM_FOLLOW_WORDS] words, or a long clause exceeding
     * `maxWords + INTERIM_EXTRA_WORDS`. Later [takeSentences]/[takeRest] skip matching sentences.
     */
    fun takeInterimSentences(): List<String> {
        val sentences = mutableListOf<String>()
        while (true) {
            val rest = interim.substring(interimHandedOut.coerceAtMost(interim.length))
            if (rest.isBlank()) break
            val cut = stableInterimCut(rest, maxWords) ?: break
            val sentence = withCarried(rest.substring(0, cut).trim())
            if (sentence.isNotEmpty()) {
                val tokens = normalizedWords(sentence)
                if (tokens.isNotEmpty() && !matchesEmitted(tokens)) {
                    emittedInterim += tokens
                    sentences += sentence
                }
            }
            interimHandedOut += cut
        }
        return sentences
    }

    /**
     * The finished sentences not handed out yet: each ends with a full stop (or ?, !), or is cut after
     * [maxWords] words. Sentences already emitted early from [interim] in this turn are skipped.
     */
    fun takeSentences(): List<String> {
        val sentences = mutableListOf<String>()
        while (true) {
            val rest = finished.substring(handedOut.coerceAtMost(finished.length))
            if (rest.isBlank()) break
            val cut = sentenceEnd(rest) ?: wordLimit(rest, maxWords) ?: break
            val sentence = rest.substring(0, cut).trim()
            if (sentence.isNotEmpty() && !consumeEmitted(sentence)) sentences += sentence
            handedOut += cut
        }
        return sentences
    }

    /**
     * Whatever was said and not handed out yet, interim words included, at the end of a turn or a
     * session: cut into sentences like [takeSentences], since a turn often comes finished all at once.
     */
    fun takeRest(): List<String> {
        if (turnDone && nextCarry.isNotEmpty()) return listOf(nextCarry).also { nextCarry = "" }
        val tailInterim = interim.substring(interimHandedOut.coerceAtMost(interim.length)).trim()
        var rest = mergeSpoken(finished.substring(handedOut.coerceAtMost(finished.length)).trim(), tailInterim)
        handedOut = finished.length
        interim = ""
        interimHandedOut = 0
        val sentences = mutableListOf<String>()
        while (rest.isNotBlank()) {
            val cut = sentenceEnd(rest)?.takeIf { it < rest.trimEnd().length } ?: wordLimit(rest, maxWords) ?: rest.length
            val sentence = rest.substring(0, cut).trim()
            if (sentence.isNotEmpty() && !consumeEmitted(sentence)) sentences += sentence
            rest = rest.substring(cut)
        }
        return sentences
    }

    private fun consumeEmitted(sentence: String): Boolean {
        if (emittedInterim.isEmpty()) return false
        val tokens = normalizedWords(sentence)
        if (tokens.isEmpty()) return false
        val match = emittedInterim.indexOfFirst { tokensOverlap(it, tokens) }
        if (match < 0) return emittedInterim.any { insideOf(tokens, it) }
        emittedInterim.removeAt(match)
        return true
    }

    private fun matchesEmitted(tokens: List<String>): Boolean = emittedInterim.any { tokensOverlap(it, tokens) }

    /**
     * [sentence] from [interim] with [carried] in front when it is this turn's first sentence: interim
     * words come after the carried ones, which belong to the same sentence.
     */
    private fun withCarried(sentence: String): String {
        if (carried.isEmpty() || carriedHandedOut || handedOut > 0 || turnFinished.isNotEmpty()) return sentence
        carriedHandedOut = true
        handedOut = carried.length
        return mergeSpoken(carried, sentence)
    }

    private fun startTurnIfDone() {
        if (!turnDone) return
        turnFinished = ""
        carried = nextCarry
        nextCarry = ""
        carriedHandedOut = false
        interim = ""
        turnDone = false
        handedOut = 0
        interimHandedOut = 0
        emittedInterim.clear()
    }
}

private const val PREVIOUS_TAIL_WORDS = 3
private const val INTERIM_FOLLOW_WORDS = 2
private const val INTERIM_EXTRA_WORDS = 4

/** Cut point for a stabilized sentence or long clause inside [rest] while speech is still interim. */
private fun stableInterimCut(
    rest: String,
    maxWords: Int,
): Int? {
    val punctuated = sentenceEnd(rest)
    if (punctuated != null && punctuated < rest.length) {
        val after = rest.substring(punctuated).trim()
        if (wordCount(after) >= INTERIM_FOLLOW_WORDS || noSpacesText(after)) return punctuated
    }
    if (wordCount(rest) >= maxWords + INTERIM_EXTRA_WORDS) return wordLimit(rest, maxWords)
    return null
}

private fun noSpacesText(text: String): Boolean = text.length >= 4 && text.none(Char::isWhitespace) && noSpaces(text.first())

private fun wordCount(text: String): Int {
    var count = 0
    var inWord = false
    for (ch in text) {
        val space = ch.isWhitespace()
        if (!space && !inWord) count++
        inWord = !space
    }
    return count
}

private fun normalizedWords(text: String): List<String> =
    text
        .lowercase()
        .split(Regex("\\s+"))
        .map { it.filter(Char::isLetterOrDigit) }
        .filter(String::isNotEmpty)

/** True when [candidate] looks like a revised version of [existing] rather than new words to append. */
private fun isRevisedTurn(
    existing: String,
    candidate: String,
): Boolean {
    val oldCompact = existing.lowercase().filter(Char::isLetterOrDigit)
    val newCompact = candidate.lowercase().filter(Char::isLetterOrDigit)
    if (oldCompact.isEmpty() || newCompact.isEmpty()) return false
    if (newCompact.startsWith(oldCompact)) return true
    val oldTokens = normalizedWords(existing)
    val newTokens = normalizedWords(candidate)
    if (oldTokens.isEmpty() || newTokens.size + 1 < oldTokens.size) return false
    val check = minOf(oldTokens.size, newTokens.size, 3)
    var matched = 0
    for (i in 0 until check) {
        if (oldTokens[i] == newTokens[i]) matched++
    }
    return matched == check || (oldTokens.size >= 3 && tokensOverlap(oldTokens, newTokens.take(oldTokens.size)))
}

/** True when [first] and [second] share at least 60% of their words (same sentence with minor ASR edits). */
private fun tokensOverlap(
    first: List<String>,
    second: List<String>,
): Boolean {
    if (first.isEmpty() || second.isEmpty()) return false
    val setA = first.toSet()
    val setB = second.toSet()
    val common = setA.count { it in setB }
    val denom = maxOf(setA.size, setB.size)
    return common * 5 >= denom * 3
}

/** True when most of [part] (4 words or more) is inside [whole] side by side: a piece of a sentence handed out already. */
private fun insideOf(
    part: List<String>,
    whole: List<String>,
): Boolean = part.size >= DUPLICATE_MIN_WORDS && longestCommonRun(part, whole) * 5 >= part.size * 4

/** Strips up to [tail].size trailing words from the previous turn if [text] echoes them at the start. */
private fun stripTailOverlap(
    text: String,
    tail: List<String>,
): String {
    val rawWords = text.split(Regex("\\s+")).filter(String::isNotEmpty)
    if (rawWords.size <= 1) return text
    val normWords = rawWords.map { it.lowercase().filter(Char::isLetterOrDigit) }
    for (size in minOf(tail.size, normWords.size - 1) downTo 1) {
        val suffix = tail.takeLast(size)
        if (normWords.take(size) == suffix) return rawWords.drop(size).joinToString(" ")
    }
    return text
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

/**
 * [first] then [second] with the words they share said once: Gemini's next words often start again a word
 * or two back ("look to my to" + "to my right" is "look to my right", "shareholders" + "shareholders are"
 * is "shareholders are"). Up to [MERGE_REVISED_WORDS] of [first]'s last words may be a guess that [second]
 * revises. Text written without spaces joins on the characters both share.
 */
internal fun mergeSpoken(
    first: String,
    second: String,
): String {
    val a = first.trim()
    val b = second.trim()
    if (a.isEmpty() || b.isEmpty()) return joinSpoken(a, b)
    if (b.startsWith(a)) return b
    if (noSpaces(a.last()) || noSpaces(b.first())) return mergeUnspaced(a, b)
    val aWords = a.split(SPACES)
    val bWords = b.split(SPACES)
    val aKeys = aWords.map(::wordKey)
    val bKeys = bWords.map(::wordKey)
    for (revised in 0..minOf(MERGE_REVISED_WORDS, aWords.size - 1)) {
        val shared = sharedRun(aKeys.dropLast(revised), bKeys)
        val enough = shared >= 2 || (revised == 0 && shared == 1 && aKeys.last().length >= MERGE_ONE_WORD_CHARS)
        if (shared > 0 && enough) {
            return joinSpoken(aWords.dropLast(revised).joinToString(" "), bWords.drop(shared).joinToString(" "))
        }
    }
    return joinSpoken(a, b)
}

/** The most words that end [first] and begin [second] alike. */
private fun sharedRun(
    first: List<String>,
    second: List<String>,
): Int {
    for (size in minOf(first.size, second.size) downTo 1) {
        val run = first.takeLast(size)
        if (run.all(String::isNotEmpty) && run == second.take(size)) return size
    }
    return 0
}

private fun mergeUnspaced(
    first: String,
    second: String,
): String {
    for (size in minOf(first.length, second.length) downTo MERGE_UNSPACED_CHARS) {
        if (first.endsWith(second.take(size))) return first + second.drop(size)
    }
    return joinSpoken(first, second)
}

private fun wordKey(word: String): String = word.lowercase().filter(Char::isLetterOrDigit)

private val SPACES = Regex("\\s+")
private const val MERGE_REVISED_WORDS = 2
private const val MERGE_ONE_WORD_CHARS = 4
private const val MERGE_UNSPACED_CHARS = 2

/** A sentence this many words long or more is dropped as a repeat when most of it went out already. */
private const val DUPLICATE_MIN_WORDS = 4

/**
 * Keeps one listening run's transcript rows from saying the same words twice (owner report 2026-12-12):
 * Gemini can send a sentence's end again as its own turn after the whole sentence went out, or start a
 * turn with the words that ended the last row. Remembers the last [keep] words handed out.
 */
internal class LiveSentenceDeduper(
    private val keep: Int = DEDUPE_KEPT_WORDS,
) {
    private val recent = ArrayDeque<String>()

    /** [sentence] to hand out, without words that just went out; null when all of it did. */
    fun accept(
        sentence: String,
        trimStart: Boolean = true,
    ): String? {
        val text = sentence.trim()
        val tokens = spokenTokens(text)
        if (tokens.isEmpty()) return text.ifEmpty { null }
        val seen = recent.toList()
        val repeat =
            if (tokens.size >= DUPLICATE_MIN_WORDS) {
                longestCommonRun(tokens, seen) * 5 >= tokens.size * 4
            } else {
                seen.takeLast(tokens.size) == tokens
            }
        if (repeat) return null
        val shared = if (trimStart && text.none(::noSpaces)) sharedRun(seen, tokens).takeIf { it >= 2 } ?: 0 else 0
        val kept = if (shared == 0) text else dropWords(text, shared) ?: return null
        remember(spokenTokens(kept))
        return kept
    }

    fun reset() = recent.clear()

    private fun remember(tokens: List<String>) {
        tokens.forEach(recent::addLast)
        while (recent.size > keep) recent.removeFirst()
    }
}

private const val DEDUPE_KEPT_WORDS = 80

/** [text] without its first [count] words that have letters or digits, or null when nothing is left. */
private fun dropWords(
    text: String,
    count: Int,
): String? {
    var left = count
    val words = text.split(SPACES)
    var index = 0
    while (index < words.size && left > 0) {
        if (wordKey(words[index]).isNotEmpty()) left--
        index++
    }
    val rest = words.drop(index).joinToString(" ")
    return rest.trim().ifEmpty { null }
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
 * is handed out once it has ended on both sides and more words follow it (or after [maxWords] if neither
 * side has punctuation). Display getters cap the overlay line with [lineTail].
 */
internal class LiveTranslationPairer(
    private val maxChars: Int = LIVE_TRANSCRIPT_LINE_CHARS,
    private val maxWords: Int = LIVE_TRANSLATE_MAX_WORDS,
) {
    private var heard = ""
    private var said = ""

    /** The words heard and translated since the last pair (full buffer). */
    val original: String get() = heard.trim()
    val translation: String get() = said.trim()

    /** Capped display lines so an unpunctuated stretch never grows unboundedly over the video. */
    val displayOriginal: String get() = lineTail(heard, maxChars)
    val displayTranslation: String get() = lineTail(said, maxChars)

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
            val heardEnd = pairCut(heard, maxWords) ?: break
            val saidEnd = pairCut(said, maxWords) ?: break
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

private const val LIVE_TRANSLATE_MAX_WORDS = 28

private fun pairCut(
    text: String,
    maxWords: Int,
): Int? = sentenceEnd(text)?.takeIf { it < text.length } ?: wordLimit(text, maxWords)

/** [text] grown by [piece]: a piece is usually the next words (spaces kept), but may repeat all so far. */
internal fun growText(
    text: String,
    piece: String,
): String = if (text.isNotEmpty() && piece.startsWith(text)) piece else text + piece
