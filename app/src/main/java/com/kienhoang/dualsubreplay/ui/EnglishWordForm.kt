package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.EnglishInflection
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection

/**
 * How a tapped English word is inflected in its sentence (Past tense, Past participle, Plural…),
 * shown under its dictionary form on the word card (25kiuo, #81, 2026-12-16). Nothing for base
 * forms, contractions, other languages, or while the English data loads.
 */
@Composable
internal fun EnglishWordForm(selection: LearningWordSelection) {
    if (!LanguageAwareTokenizer.isEnglishCode(selection.wordLanguage)) return
    val segment = selection.segment
    val line = (if (selection.translated) segment?.translatedText else segment?.originalText) ?: selection.token.text
    val revision = tokenizerRevision()
    val details =
        remember(line, selection.token, revision) {
            selectionRangeIn(line, selection.token.text, selection.token.startIndex, selection.token.endIndex)
                ?.let { EnglishMorphology.wordDetails(line, it.first, it.last + 1) }
        } ?: return
    Text(
        stringResource(R.string.english_word_form, stringResource(englishInflectionLabel(details.inflection))),
        modifier = Modifier.testTag("english_word_form"),
    )
}

/**
 * The compact base-form note shown in the tap bar for a single inflected word: e.g.
 * `feel · Past tense` for English, or `Dictionary form: hablar` for other languages that supply
 * [AnalyzedToken.baseForm]. Null for phrases and base forms.
 */
@Composable
internal fun rememberTapBarBaseForm(
    text: String,
    tokens: List<AnalyzedToken>,
    words: IntRange,
    languageCode: String?,
): String? {
    if (words.first != words.last) return null
    val token = tokens[words.first]
    val revision = tokenizerRevision()
    if (LanguageAwareTokenizer.isEnglishCode(languageCode)) {
        val details =
            remember(text, token, revision) {
                EnglishMorphology.wordDetails(text, token.startIndex, token.endIndex)
            }
        if (details != null) {
            return stringResource(
                R.string.tap_bar_word_form,
                details.baseForm,
                stringResource(englishInflectionLabel(details.inflection)),
            )
        }
    }
    return token.baseForm?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.practice_dictionary_form, it) }
}

@StringRes
internal fun englishInflectionLabel(inflection: EnglishInflection): Int =
    when (inflection) {
        EnglishInflection.PAST -> R.string.english_form_past
        EnglishInflection.PAST_PARTICIPLE -> R.string.english_form_past_participle
        EnglishInflection.PRESENT_PARTICIPLE -> R.string.english_form_present_participle
        EnglishInflection.THIRD_PERSON -> R.string.english_form_third_person
        EnglishInflection.PLURAL -> R.string.english_form_plural
        EnglishInflection.COMPARATIVE -> R.string.english_form_comparative
        EnglishInflection.SUPERLATIVE -> R.string.english_form_superlative
    }
