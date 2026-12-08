package com.kienhoang.dualsubreplay.data

import java.text.Normalizer
import java.util.Locale

/**
 * Dictation's Check (Settings → Study tools → Play mode → Dictation, owner pick 2026-11-09): which
 * parts of a subtitle line the learner typed. Capital letters, punctuation and spacing don't count;
 * accents do. Parts are matched in order, so one missed word doesn't make the rest wrong. In English,
 * a contraction and its full form count as the same ("don't" = "do not") and so do a number and its
 * words ("5" = "five"), an idea from the z2846852 fork (2026-12-08).
 */
object DictationCheck {
    /**
     * Checks [answer] against [line]. [tokens] are the line's tokens in [languageCode]; Japanese
     * uses them so a word typed in kana counts when it matches the word's reading.
     */
    fun check(
        line: String,
        answer: String,
        languageCode: String?,
        tokens: List<AnalyzedToken> = emptyList(),
    ): DictationResult {
        val mode = modeFor(line, languageCode)
        val english = mode == Mode.WORDS && isEnglish(languageCode)
        val units = units(line, mode, tokens, english)
        val atoms = atoms(answer, mode, english)
        val matched = align(units, atoms)
        return DictationResult(units.mapIndexed { index, unit -> DictationPart(unit.shown, index in matched) }, spaced = mode == Mode.WORDS)
    }

    /** One dot per word (per character for Chinese, Japanese and other languages written without spaces). */
    fun hiddenDots(
        line: String,
        languageCode: String?,
    ): String {
        val mode = modeFor(line, languageCode)
        val count = if (mode == Mode.WORDS) wordPieces(line).size else characterKey(line, mode == Mode.JAPANESE).length
        return List(count.coerceIn(1, MAX_DOTS)) { DOT }.joinToString(if (mode == Mode.WORDS) " " else "")
    }

    /**
     * Dictation's Hint: the first letter of each word and a dot for each letter after it ("W•••• d••
     * y•• g•"); for languages checked per character, the line's first character and a dot for each
     * character after it.
     */
    fun hintText(
        line: String,
        languageCode: String?,
    ): String {
        val mode = modeFor(line, languageCode)
        if (mode == Mode.WORDS) {
            val words = wordPieces(line).take(MAX_DOTS)
            if (words.isEmpty()) return DOT
            return words.joinToString(" ") { word ->
                val letters = characters(word.shown).filter { piece -> piece.any(Char::isLetterOrDigit) }
                if (letters.isEmpty()) DOT else letters.first() + DOT.repeat((letters.size - 1).coerceAtMost(MAX_DOTS))
            }
        }
        val shown = characters(characterKey(line, kana = false))
        val count = characterKey(line, mode == Mode.JAPANESE).length.coerceIn(1, MAX_DOTS)
        return (shown.firstOrNull() ?: DOT) + DOT.repeat(count - 1)
    }

    internal enum class Mode { WORDS, CHARACTERS, JAPANESE }

    internal fun modeFor(
        line: String,
        languageCode: String?,
    ): Mode {
        val code =
            languageCode
                ?.lowercase(Locale.ROOT)
                ?.substringBefore('-')
                ?.substringBefore('_')
                .orEmpty()
        return when {
            LanguageAwareTokenizer.isJapanese(line, languageCode) -> Mode.JAPANESE
            code in CHARACTER_LANGUAGES || LanguageAwareTokenizer.isCjk(line) -> Mode.CHARACTERS
            else -> Mode.WORDS
        }
    }

    /** A part of the line to hear: what is shown, and the typed atoms that count as it. */
    private class Target(
        val shown: String,
        val accepted: List<List<String>>,
    )

    private fun units(
        line: String,
        mode: Mode,
        tokens: List<AnalyzedToken>,
        english: Boolean,
    ): List<Target> =
        when (mode) {
            Mode.WORDS ->
                wordPieces(line).map { piece ->
                    Target(piece.shown, if (english) EnglishForms.accepted(piece.shown, piece.key) else listOf(listOf(piece.key)))
                }
            Mode.CHARACTERS -> characters(characterKey(line, kana = false)).map { Target(it, listOf(listOf(it))) }
            Mode.JAPANESE -> japaneseUnits(line, tokens)
        }

    private fun japaneseUnits(
        line: String,
        tokens: List<AnalyzedToken>,
    ): List<Target> {
        val covered = tokens.filter { it.startIndex >= 0 && it.endIndex <= line.length && it.startIndex < it.endIndex }
        if (covered.isEmpty()) return characters(characterKey(line, kana = true)).map { Target(it, listOf(listOf(it))) }
        return covered.mapNotNull { token ->
            val surface = characterKey(token.text, kana = true)
            if (surface.isEmpty()) return@mapNotNull null
            val reading = token.reading?.let { characterKey(it, kana = true) }?.takeIf { it.isNotEmpty() && it != surface }
            Target(token.text, listOfNotNull(characters(surface), reading?.let(::characters)))
        }
    }

    private fun atoms(
        answer: String,
        mode: Mode,
        english: Boolean,
    ): List<String> =
        when (mode) {
            Mode.WORDS -> wordPieces(answer).flatMap { if (english) EnglishForms.typed(it.shown, it.key) else listOf(it.key) }
            Mode.CHARACTERS -> characters(characterKey(answer, kana = false))
            Mode.JAPANESE -> characters(characterKey(answer, kana = true))
        }

    /**
     * The most units matched in order, each unit by one of its accepted atom runs (longest common
     * subsequence where a unit may cover several atoms). Returns the matched unit indices.
     */
    private fun align(
        units: List<Target>,
        atoms: List<String>,
    ): Set<Int> {
        val best = Array(units.size + 1) { IntArray(atoms.size + 1) }
        for (i in 1..units.size) {
            for (j in 0..atoms.size) {
                var value = best[i - 1][j]
                if (j > 0) value = maxOf(value, best[i][j - 1])
                matchLength(units[i - 1], atoms, j)?.let { value = maxOf(value, best[i - 1][j - it] + 1) }
                best[i][j] = value
            }
        }
        val matched = mutableSetOf<Int>()
        var i = units.size
        var j = atoms.size
        while (i > 0) {
            val length = matchLength(units[i - 1], atoms, j)
            when {
                length != null && best[i][j] == best[i - 1][j - length] + 1 -> {
                    matched += i - 1
                    j -= length
                    i--
                }
                best[i][j] == best[i - 1][j] -> i--
                else -> j--
            }
        }
        return matched
    }

    /** How many atoms ending at [end] one of [unit]'s accepted runs covers, or null. */
    private fun matchLength(
        unit: Target,
        atoms: List<String>,
        end: Int,
    ): Int? =
        unit.accepted
            .filter { run -> run.isNotEmpty() && run.size <= end && atoms.subList(end - run.size, end) == run }
            .maxOfOrNull { it.size }

    private fun isEnglish(languageCode: String?): Boolean =
        languageCode
            ?.lowercase(Locale.ROOT)
            ?.substringBefore('-')
            ?.substringBefore('_') == "en"

    private class Piece(
        val shown: String,
        val key: String,
    )

    /** The words of [text] as shown (punctuation off their ends) and as compared. */
    private fun wordPieces(text: String): List<Piece> =
        Normalizer
            .normalize(text, Normalizer.Form.NFC)
            .split(WORD_BREAK)
            .map { it.trim(*APOSTROPHES) }
            .mapNotNull { shown -> wordKey(shown).takeIf { it.isNotEmpty() }?.let { Piece(shown, it) } }

    private fun wordKey(word: String): String =
        Normalizer
            .normalize(word, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filterNot { it in APOSTROPHES || Character.getType(it) == Character.FORMAT.toInt() }

    /** [text] without spaces, punctuation and symbols, in lower case; with [kana], katakana as hiragana. */
    private fun characterKey(
        text: String,
        kana: Boolean,
    ): String {
        val plain =
            Normalizer
                .normalize(text, Normalizer.Form.NFKC)
                .lowercase(Locale.ROOT)
                .replace(NOT_COUNTED, "")
        return if (kana) plain.map(::hiragana).joinToString("") else plain
    }

    private fun hiragana(char: Char): Char = if (char in KATAKANA_WITH_HIRAGANA) char - KATAKANA_OFFSET else char

    private fun characters(text: String): List<String> {
        val result = mutableListOf<String>()
        var index = 0
        while (index < text.length) {
            val next = text.offsetByCodePoints(index, 1)
            result += text.substring(index, next)
            index = next
        }
        return result
    }

    private const val DOT = "•"
    private const val MAX_DOTS = 40
    private const val KATAKANA_OFFSET = 0x60
    private val KATAKANA_WITH_HIRAGANA = 'ァ'..'ヶ'
    private val APOSTROPHES = charArrayOf('\'', '’', 'ʼ', '`')

    /** Spaces, punctuation and symbols split words; apostrophes stay inside them (don't, l'eau). */
    private val WORD_BREAK = Regex("[[\\s\\p{P}\\p{S}]&&[^'’ʼ`]]+")
    private val NOT_COUNTED = Regex("[\\s\\p{P}\\p{S}\\p{Cf}]+")

    /** Written without spaces between words: checked per character. */
    private val CHARACTER_LANGUAGES = setOf("zh", "yue", "th", "lo", "km", "my")
}

/** One part of a checked line: shown as [text], [right] when the learner typed it. */
data class DictationPart(
    val text: String,
    val right: Boolean,
)

/** Dictation's Check for one line. */
data class DictationResult(
    val parts: List<DictationPart>,
    /** Words written with spaces between them; false for parts checked per character. */
    val spaced: Boolean = true,
) {
    val rightCount: Int get() = parts.count { it.right }
    val perfect: Boolean get() = parts.isNotEmpty() && parts.all { it.right }
}

/**
 * English forms Dictation counts as the same word: contractions and their full forms, numbers and
 * their words. A typed word becomes its canonical atoms ([typed]): a contraction is split ("don't" →
 * "do" "not"; "'s" and "'d", which can stand for two words, stay as their own marker), and a number
 * from 0 to 999 becomes its words ("25" → "twenty" "five"). A word of the line accepts ([accepted])
 * itself, as typed without its apostrophe, and every atom run that can stand for it.
 */
internal object EnglishForms {
    private const val S_MARK = "'s"
    private const val D_MARK = "'d"
    private const val MAX_NUMBER = 999

    /** Contractions that do not split at their apostrophe. */
    private val IRREGULAR =
        mapOf(
            "won't" to listOf(listOf("will", "not")),
            "can't" to listOf(listOf("can", "not"), listOf("cannot")),
            "shan't" to listOf(listOf("shall", "not")),
            "let's" to listOf(listOf("let", "us"), listOf("let", S_MARK)),
            "cannot" to listOf(listOf("can", "not")),
        )

    /**
     * Contractions often typed without their apostrophe. Only ones that are not also another word
     * ("were", "well", "its", "ill", "lets" and the like stay as typed).
     */
    private val WITHOUT_APOSTROPHE =
        (
            listOf("do", "does", "did", "is", "are", "was", "have", "has", "had", "could", "should", "would", "must", "need")
                .associate { "${it}nt" to "${it}n't" } +
                mapOf(
                    "werent" to "weren't",
                    "im" to "i'm",
                    "ive" to "i've",
                    "youre" to "you're",
                    "youve" to "you've",
                    "youll" to "you'll",
                    "theyre" to "they're",
                    "theyve" to "they've",
                    "theyll" to "they'll",
                    "weve" to "we've",
                    "shes" to "she's",
                    "hes" to "he's",
                    "thats" to "that's",
                    "whats" to "what's",
                    "theres" to "there's",
                )
        )

    /** The full word each ending stands for; "'s" and "'d" stand for two. */
    private val ENDINGS =
        listOf(
            "n't" to listOf("not"),
            "'re" to listOf("are"),
            "'ve" to listOf("have"),
            "'ll" to listOf("will"),
            "'m" to listOf("am"),
            "'d" to listOf("would", "had"),
            "'s" to listOf("is", "has"),
        )

    /** Full words that a typed "'s" or "'d" marker also counts as. */
    private val MARK_OF = mapOf("is" to S_MARK, "has" to S_MARK, "would" to D_MARK, "had" to D_MARK)

    /** The atoms a typed word stands for. */
    fun typed(
        shown: String,
        key: String,
    ): List<String> {
        val word = plain(shown).let { WITHOUT_APOSTROPHE[it] ?: it }
        IRREGULAR[word]?.let { return it.first() }
        split(word)?.let { (stem, ending) ->
            val full = ending.second
            return listOf(stem, if (full.size > 1) ending.first else full.first())
        }
        numberWords(key)?.let { return it }
        return listOf(key)
    }

    /** The atom runs a word of the line accepts. */
    fun accepted(
        shown: String,
        key: String,
    ): List<List<String>> {
        val word = plain(shown)
        val runs = mutableListOf(listOf(key))
        val irregular = IRREGULAR[word]
        irregular?.let { runs += it }
        split(word)?.takeIf { irregular == null }?.let { (stem, ending) ->
            runs += ending.second.map { listOf(stem, it) }
            if (ending.second.size > 1) runs += listOf(stem, ending.first)
        }
        MARK_OF[key]?.let { runs += listOf(it) }
        numberWords(key)?.let { runs += it }
        return runs.distinct()
    }

    /** [shown] in lower case with every apostrophe as `'`. */
    private fun plain(shown: String): String =
        shown
            .lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace('ʼ', '\'')
            .replace('`', '\'')

    /** The stem and ending of a regular contraction ("they're" → "they", "'re"), or null. */
    private fun split(word: String): Pair<String, Pair<String, List<String>>>? {
        val ending = ENDINGS.firstOrNull { word.endsWith(it.first) && word.length > it.first.length } ?: return null
        val stem = word.dropLast(ending.first.length).filterNot { it == '\'' }
        return if (stem.isEmpty() || !stem.all(Char::isLetter)) null else stem to ending
    }

    /** A number from 0 to [MAX_NUMBER] written in digits, in words ("105" → one hundred five), or null. */
    internal fun numberWords(key: String): List<String>? {
        if (key.isEmpty() || key.length > MAX_NUMBER.toString().length || !key.all(Char::isDigit)) return null
        val number = key.toInt()
        if (number > MAX_NUMBER) return null
        if (number == 0) return listOf("zero")
        val words = mutableListOf<String>()
        val hundreds = number / 100
        val rest = number % 100
        if (hundreds > 0) words += listOf(ONES[hundreds], "hundred")
        when {
            rest == 0 -> Unit
            rest < ONES.size -> words += ONES[rest]
            else -> {
                words += TENS[rest / 10]
                if (rest % 10 > 0) words += ONES[rest % 10]
            }
        }
        return words
    }

    private val ONES =
        listOf(
            "",
            "one",
            "two",
            "three",
            "four",
            "five",
            "six",
            "seven",
            "eight",
            "nine",
            "ten",
            "eleven",
            "twelve",
            "thirteen",
            "fourteen",
            "fifteen",
            "sixteen",
            "seventeen",
            "eighteen",
            "nineteen",
        )
    private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
}
