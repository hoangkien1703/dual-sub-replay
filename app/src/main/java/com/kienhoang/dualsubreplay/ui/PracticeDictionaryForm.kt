package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.GermanMorphology
import com.kienhoang.dualsubreplay.data.JapaneseMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SpanishMorphology
import com.kienhoang.dualsubreplay.data.cleanBaseForm

/**
 * Dictionary or infinitive form to show for a saved word in Practice (rim3l, Discussion #482, 2026-12-18).
 * Uses [SavedWord.baseForm] when saved with the word, and falls back to the bundled offline morphology
 * analyzers so words saved before this field existed also show their infinitive/dictionary form.
 */
internal fun resolvePracticeDictionaryForm(word: SavedWord): String? {
    cleanBaseForm(word.baseForm, word.word)?.let { return it }
    val trimmed = word.word.trim()
    if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return null
    val line = (if (word.translated) word.translatedSentence else word.sentence)?.takeIf { it.isNotBlank() } ?: trimmed
    if (LanguageAwareTokenizer.isGermanCode(word.wordLanguage)) {
        return germanDictionaryForm(line, trimmed)
    }
    if (!hasDictionaryFormAnalyzer(trimmed, word.wordLanguage)) return null
    return tokenizedBaseForm(line, trimmed, word.wordLanguage)
        ?: if (line == trimmed) null else tokenizedBaseForm(trimmed, trimmed, word.wordLanguage)
}

/** Starts loading the offline analyzer needed to resolve a legacy saved word's dictionary form. */
internal fun warmUpPracticeDictionaryForm(word: SavedWord) {
    if (cleanBaseForm(word.baseForm, word.word) != null) return
    val trimmed = word.word.trim()
    if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return
    when {
        LanguageAwareTokenizer.isSpanishCode(word.wordLanguage) -> SpanishMorphology.warmUp()
        LanguageAwareTokenizer.isEnglishCode(word.wordLanguage) -> EnglishMorphology.warmUp()
        LanguageAwareTokenizer.isGermanCode(word.wordLanguage) -> GermanMorphology.warmUp()
        LanguageAwareTokenizer.isJapanese(trimmed, word.wordLanguage) -> JapaneseMorphology.warmUp()
    }
}

private fun hasDictionaryFormAnalyzer(
    word: String,
    languageCode: String?,
): Boolean =
    LanguageAwareTokenizer.isSpanishCode(languageCode) ||
        LanguageAwareTokenizer.isEnglishCode(languageCode) ||
        LanguageAwareTokenizer.isJapanese(word, languageCode)

private fun tokenizedBaseForm(
    text: String,
    word: String,
    languageCode: String?,
): String? =
    LanguageAwareTokenizer
        .tokenize(text, languageCode)
        .firstOrNull { it.text.equals(word, ignoreCase = true) && cleanBaseForm(it.baseForm, word) != null }
        ?.let { cleanBaseForm(it.baseForm, word) }

private fun germanDictionaryForm(
    line: String,
    word: String,
): String? {
    val token = GermanMorphology.analyze(line)?.firstOrNull { it.text.equals(word, ignoreCase = true) }
    val details =
        token?.let { GermanMorphology.wordDetails(line, it.startIndex, it.endIndex) }
            ?: GermanMorphology.wordDetails(word, 0, word.length)
            ?: return null
    val lemma = details.verb?.infinitive ?: details.noun?.lemma ?: details.adjective?.lemma
    return cleanBaseForm(lemma, word)
}
