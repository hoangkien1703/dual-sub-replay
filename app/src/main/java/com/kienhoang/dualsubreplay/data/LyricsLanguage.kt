package com.kienhoang.dualsubreplay.data

import java.lang.Character.UnicodeScript

/*
 * LRCLIB's lyrics carry no language. The app named them after the video's captions or the learning
 * language, so an English song showed "Japanese (song lyrics)" and went to the Japanese word tools
 * (Kien's screenshot, 2026-12-01). The lyrics' own letters and most common words decide instead.
 */

/** The language of [lines]: [guess] when the text fits it, otherwise the one its letters and common words point to. */
internal fun lyricsLanguage(
    lines: List<String>,
    guess: String,
    minShare: Double = 0.0,
): String {
    val counts = HashMap<UnicodeScript, Int>()
    lines.forEach { line ->
        line.codePoints().filter(Character::isLetter).forEach { counts.merge(UnicodeScript.of(it), 1, Int::plus) }
    }
    val letters = counts.values.sum()
    if (letters == 0) return guess
    val guessBase = guess.substringBefore('-').substringBefore('_').lowercase()
    val ownShare = writingSystems(guess).sumOf { counts[it] ?: 0 }.toDouble() / letters
    val latin = counts[UnicodeScript.LATIN] ?: 0
    if (latin * 2 > letters) {
        // Latin letters: the common words tell English from Spanish; the guess stays when they don't.
        val words = commonWordLanguage(lines, minShare)
        return when {
            words != null -> if (words == guessBase) guess else words
            ownShare >= HALF -> guess
            else -> "en"
        }
    }
    if (ownShare >= HALF) return guess
    val kana = (counts[UnicodeScript.HIRAGANA] ?: 0) + (counts[UnicodeScript.KATAKANA] ?: 0)
    val top = counts.maxBy { it.value }.key
    return when {
        kana > 0 && top in setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA) -> "ja"
        else -> SCRIPT_LANGUAGES[top] ?: guess
    }
}

private const val HALF = 0.5

/** Common words make up about a third of ordinary prose, and a few percent of a language that isn't theirs. */
private const val PROSE_SHARE = 0.15

/**
 * The language of [text] on a web page. Sites often name the language of their menus instead: an English
 * chapter under Indonesian buttons was read by an Indonesian voice (Kien, 2027-01-01). [nearby] is the
 * prose around it, since a word or a title is too short to tell. [guess] stays when the letters and words
 * don't clearly point elsewhere. Everything happens on the phone.
 */
internal fun pageTextLanguage(
    text: String,
    sentence: String,
    nearby: String,
    guess: String,
): String {
    val language = listOf(nearby, sentence, text).fold(guess) { known, part -> proseLanguage(part, known) }
    // Chinese characters alone could be either; kana close by means a Japanese page or lesson.
    val kana = nearby.any { UnicodeScript.of(it.code) == UnicodeScript.HIRAGANA }
    return if (language == "zh" && guess != "zh" && kana) "ja" else language
}

private fun proseLanguage(
    text: String,
    guess: String,
): String {
    val found = lyricsLanguage(listOf(text), guess, PROSE_SHARE)
    // Malay shares Indonesian's common words, and Afrikaans Dutch's. Without a list of its own, only English is clear enough.
    val close = guess !in COMMON_WORDS && found in COMMON_WORDS && writingSystems(guess) == setOf(UnicodeScript.LATIN)
    return if (close && found != "en") guess else found
}

/** The writing systems [language] is written in: its own letters, or Latin ones. */
internal fun writingSystems(language: String): Set<UnicodeScript> =
    OWN_SCRIPTS[language.substringBefore('-').substringBefore('_').lowercase()] ?: setOf(UnicodeScript.LATIN)

/** The writing systems of languages written in letters other than Latin, as [lyricsLanguage] checks a guess. */
private val OWN_SCRIPTS: Map<String, Set<UnicodeScript>> =
    mapOf(
        "ja" to setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA),
        "zh" to setOf(UnicodeScript.HAN),
        "yue" to setOf(UnicodeScript.HAN),
        "ko" to setOf(UnicodeScript.HANGUL, UnicodeScript.HAN),
        "th" to setOf(UnicodeScript.THAI),
        "ar" to setOf(UnicodeScript.ARABIC),
        "fa" to setOf(UnicodeScript.ARABIC),
        "ur" to setOf(UnicodeScript.ARABIC),
        "he" to setOf(UnicodeScript.HEBREW),
        "iw" to setOf(UnicodeScript.HEBREW),
        "hi" to setOf(UnicodeScript.DEVANAGARI),
        "mr" to setOf(UnicodeScript.DEVANAGARI),
        "ne" to setOf(UnicodeScript.DEVANAGARI),
        "ru" to setOf(UnicodeScript.CYRILLIC),
        "uk" to setOf(UnicodeScript.CYRILLIC),
        "bg" to setOf(UnicodeScript.CYRILLIC),
        "be" to setOf(UnicodeScript.CYRILLIC),
        "kk" to setOf(UnicodeScript.CYRILLIC),
        "sr" to setOf(UnicodeScript.CYRILLIC, UnicodeScript.LATIN),
        "mk" to setOf(UnicodeScript.CYRILLIC),
        "el" to setOf(UnicodeScript.GREEK),
    )

/** The usual language of lyrics in each writing system, when the guess is in another one. */
private val SCRIPT_LANGUAGES: Map<UnicodeScript, String> =
    mapOf(
        UnicodeScript.HAN to "zh",
        UnicodeScript.HIRAGANA to "ja",
        UnicodeScript.KATAKANA to "ja",
        UnicodeScript.HANGUL to "ko",
        UnicodeScript.THAI to "th",
        UnicodeScript.ARABIC to "ar",
        UnicodeScript.HEBREW to "he",
        UnicodeScript.DEVANAGARI to "hi",
        UnicodeScript.CYRILLIC to "ru",
        UnicodeScript.GREEK to "el",
    )

/** Short words that make up much of any song in these languages; a word in several lists counts for each. */
private val COMMON_WORDS: Map<String, Set<String>> =
    mapOf(
        "en" to words("the and you i to me my is it of in that your be we all what so don't i'm can this with for on") +
            words("are was know love like just"),
        "es" to words("el la que de y en los las un una no me mi tu te es por para con se yo lo como más pero quiero amor corazón"),
        "fr" to words("le la les et je tu de des un une est pas que qui dans mon ma moi toi pour avec ne c'est j'ai nous vous il elle au"),
        "de" to words("der die das und ich du nicht ist ein eine mit mich dich mir dir wir auf zu es sie auch wie noch dein mein"),
        "pt" to words("o a os as e que de do da um uma não eu você meu minha com para em é se mais te me coração"),
        "it" to words("il la le e che di un una non io tu mi ti sono è per con nel della ma come ancora amore"),
        "vi" to words("và của không tôi em anh là có những một người trong cho được yêu đã này với ta mình"),
        "id" to words("yang dan aku kau kamu tidak ini itu di ke dengan untuk cinta akan ada tak"),
        "nl" to words("de het een en ik je niet is van dat op met mijn jij wij maar"),
        "tr" to words("bir ve ben sen bu ne değil için çok gibi seni beni"),
        "pl" to words("i nie się że to jest w na ja ty mnie jak co"),
    )

private fun words(list: String): Set<String> = list.split(' ').toSet()

/** A song needs this many common words of one language before they decide. */
private const val MIN_COMMON_WORDS = 4

/** The common words' language, when one language has clearly the most of them; null when they don't say. */
internal fun commonWordLanguage(
    lines: List<String>,
    minShare: Double = 0.0,
): String? {
    val words =
        lines
            .flatMap { it.lowercase().split(Regex("[^\\p{L}']+")) }
            .map { it.trim('\'') }
            .filter { it.isNotEmpty() }
    val scores = COMMON_WORDS.mapValues { (_, list) -> words.count { it in list } }.entries.sortedByDescending { it.value }
    val (best, runnerUp) = scores[0] to scores[1]
    val clear = best.value >= MIN_COMMON_WORDS && best.value >= words.size * minShare && best.value * 2 >= runnerUp.value * 3
    return best.key.takeIf { clear }
}
