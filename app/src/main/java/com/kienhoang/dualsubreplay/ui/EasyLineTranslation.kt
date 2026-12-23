package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearnerWords
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.isEasyLine
import com.kienhoang.dualsubreplay.data.knownWordLanguage
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings → Word learning → Hide translation on easy lines, off by default: an [EasyLineLevel] storage value. */
internal const val EASY_LINE_TRANSLATION_PREFERENCE = "easy_line_translation"

/** Which lines play without their translation: none, those of known words, or also words up to a level. */
internal enum class EasyLineLevel(
    val storageValue: String,
    @StringRes val labelRes: Int,
    /** The highest easy `LearnerWordLevel` weight (CEFR and HSK count alike), or null for known words only. */
    val weight: Int?,
) {
    OFF("off", R.string.study_known_words_off, null),
    KNOWN("known", R.string.study_known_words_title, null),
    A1("a1", R.string.study_easy_lines_a1, 1),
    A2("a2", R.string.study_easy_lines_a2, 2),
    B1("b1", R.string.study_easy_lines_b1, 3),
    B2("b2", R.string.study_easy_lines_b2, 4),
}

internal fun storedEasyLineLevel(value: String?): EasyLineLevel =
    EasyLineLevel.entries.firstOrNull { it.storageValue == value } ?: EasyLineLevel.OFF

/**
 * Easy lines hide only a translation that would show beside its original while the video plays: a
 * pause shows every translation, and the play modes and Listening practice keep their own rules.
 */
internal fun DualSubUiState.hidesEasyTranslations(level: EasyLineLevel): Boolean =
    level != EasyLineLevel.OFF && !playbackPaused && !liveFallback && !studyPlayMode.hidesWhilePlaying &&
        originalVisibility == CaptionVisibility.ALWAYS && translatedVisibility == CaptionVisibility.ALWAYS

/** The ids of the loaded lines that play without their translation; worked out off the screen thread. */
@Composable
internal fun rememberEasyLines(state: DualSubUiState): Set<Long> {
    val tools = LocalStudyTools.current ?: return emptySet()
    val level = tools.settings.easyLines
    val languageCode = state.resolvedSourceLanguage ?: state.sourcePreference
    val sameLanguage = tools.wordsLanguage != null && tools.wordsLanguage == knownWordLanguage(languageCode)
    val on = level != EasyLineLevel.OFF && sameLanguage && !state.liveFallback
    val words = LearnerWords(tools.known, tools.ignored, tools.learning)
    // The last answer stays while lines load or a word is marked, so translations don't blink.
    val easy by produceState(emptySet<Long>(), state.segments, languageCode, level, on, words, tokenizerRevision()) {
        value = if (on) withContext(Dispatchers.Default) { easyLineIds(state.segments, languageCode, level, words) } else emptySet()
    }
    return if (state.hidesEasyTranslations(level)) easy else emptySet()
}

internal fun easyLineIds(
    segments: List<SubtitleSegment>,
    languageCode: String?,
    level: EasyLineLevel,
    words: LearnerWords,
): Set<Long> =
    segments
        .filter { segment ->
            val tokens = LanguageAwareTokenizer.tokenize(segment.originalText, languageCode)
            isEasyLine(segment.originalText, tokens, languageCode, level.weight, words)
        }.mapTo(HashSet()) { it.id }

/** The box over the video without its translation while its line is in [easyLines]. */
internal fun LearningOverlayContent.withoutEasyTranslation(easyLines: Set<Long>): LearningOverlayContent =
    if (originalText != null && segment?.id in easyLines) copy(translatedText = null, thirdText = null) else this

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EasyLineSettings(
    level: EasyLineLevel,
    onChange: (EasyLineLevel) -> Unit,
) {
    Column(Modifier.fillMaxWidth().settingAnchor("easy_lines").padding(vertical = 6.dp)) {
        Text(stringResource(R.string.study_easy_lines_title))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EasyLineLevel.entries.forEach { option ->
                FilterChip(
                    selected = level == option,
                    onClick = { onChange(option) },
                    label = { Text(stringResource(option.labelRes)) },
                    modifier = Modifier.testTag("easy_lines_${option.storageValue}"),
                )
            }
        }
    }
}
