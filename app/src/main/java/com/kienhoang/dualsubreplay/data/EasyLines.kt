package com.kienhoang.dualsubreplay.data

import java.util.Locale

/** The learner's own words of one language, as [knownWordKey] keys. */
internal data class LearnerWords(
    val known: Set<String> = emptySet(),
    val ignored: Set<String> = emptySet(),
    /** Saved in Practice: still being learned, so never easy. */
    val learning: Set<String> = emptySet(),
)

/** Grammar words carry no meaning of their own to look up, so they never make a line hard. */
private val GRAMMAR_PARTS =
    setOf(PartOfSpeech.PARTICLE, PartOfSpeech.PREPOSITION, PartOfSpeech.CONJUNCTION, PartOfSpeech.PRONOUN)

/** Spoken English the level list leaves out, and the stems of can't, won't and shan't. */
private val EASY_SPOKEN_ENGLISH =
    "gonna wanna gotta kinda gimme lemme cannot ca wo sha oh ooh ah uh um hmm mm wow huh yep nope bye guys bro"
        .split(' ')
        .toSet()

private val ENGLISH_CONTRACTION = Regex("(n't|'(?:s|re|ve|ll|d|m))$")

/**
 * True when every word of a subtitle line is easy for the learner, so its translation can wait for a
 * pause. A word is easy when it is known or ignored, a grammar word, or at [level] or below; a saved
 * word never is. A word with no level counts as hard, so a wrong guess shows a translation too many,
 * not one too few. [level] is a [LearnerWordLevel.weight], or null to go by the learner's words only.
 */
internal fun isEasyLine(
    text: String,
    tokens: List<AnalyzedToken>,
    languageCode: String?,
    level: Int?,
    words: LearnerWords,
    levelOf: (AnalyzedToken, String?) -> LearnerWordLevel? = ::defaultLearnerWordLevel,
): Boolean {
    val english = level != null && knownWordLanguage(languageCode) == "en"
    var easyWords = 0
    for (token in tokens) {
        val key = knownWordKey(token) ?: continue
        val easy =
            when {
                key in words.learning -> false
                key in words.known || key in words.ignored -> true
                level == null -> false
                token.partOfSpeech in GRAMMAR_PARTS -> true
                english -> isEasyEnglish(text, token, level) { levelOf(it, languageCode)?.weight }
                else -> levelOf(token, languageCode)?.let { it.weight <= level } == true
            }
        if (!easy) return false
        easyWords++
    }
    return easyWords > 0
}

/** English words the level list has no entry for as they stand: contractions, hyphenated words and names. */
private fun isEasyEnglish(
    line: String,
    token: AnalyzedToken,
    level: Int,
    weightOf: (AnalyzedToken) -> Int?,
): Boolean {
    weightOf(token)?.let { return it <= level }
    val word = token.text.lowercase(Locale.ROOT).replace('\u2019', '\'')
    if (word in EASY_SPOKEN_ENGLISH || isNameInLine(line, token)) return true
    val stem = word.replace(ENGLISH_CONTRACTION, "")
    val parts = stem.split('-').filter { it.isNotEmpty() }
    if (parts.isEmpty() || stem == word && parts.size == 1) return false
    return parts.all { part ->
        part in EASY_SPOKEN_ENGLISH || weightOf(token.copy(text = part, baseForm = null))?.let { it <= level } == true
    }
}

/** A capital inside a sentence, as in "I met Priya": a name says the same in both languages. */
private fun isNameInLine(
    line: String,
    token: AnalyzedToken,
): Boolean {
    if (token.partOfSpeech != PartOfSpeech.NOUN) return false
    if (!token.text.first().isUpperCase() || token.text.none(Char::isLowerCase)) return false
    val before = line.take(token.startIndex).trimEnd()
    return before.isNotEmpty() && (before.last().isLetterOrDigit() || before.last() == ',')
}
