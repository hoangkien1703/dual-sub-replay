package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R

// Google's credit for the translations ML Kit makes on the phone. ML Kit's terms ask apps to follow
// https://docs.cloud.google.com/translate/attribution: say by the translations that Google made them,
// and show Google's disclaimer in the app. The words stay in English, as Google writes them.

/**
 * The translations on screen come from Google's translator on the phone (ML Kit): the only one in the
 * Google Play build, and "On this device only" or the stand-in for Google's site in the GitHub build.
 * Not when YouTube's own translated captions stand in.
 */
internal fun DualSubUiState.showsOnDeviceTranslations(): Boolean =
    !translatesWithGoogle() &&
        !(onDeviceFallback && youTubeTranslationFallback) &&
        translatedVisibility != CaptionVisibility.NEVER &&
        (liveTranslated != null || segments.any { it.translatedText != null })

/** True in a word card whose meaning the phone's translator made. */
internal val LocalOnDeviceMeaning = staticCompositionLocalOf { false }

/** "Translated by Google", small, right by the translations. */
@Composable
internal fun TranslationCredit(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        stringResource(R.string.translation_credit),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag("translation_credit"),
    )
}

/** The credit under a word's meaning, once there is one that the phone's translator made. */
@Composable
internal fun MeaningCredit(
    shown: Boolean,
    color: Color,
) {
    if (shown && LocalOnDeviceMeaning.current) TranslationCredit(Modifier.padding(top = 4.dp), color)
}

/**
 * The small line under the subtitle panel's title: what is happening (loading, a problem), else the
 * credit once translated lines are there. The header keeps its height, so the lines never move.
 */
@Composable
internal fun PanelTitleNote(state: DualSubUiState) {
    val status = state.statusMessage
    if (status != null) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val credited =
        remember(
            state.segments,
            state.liveTranslated,
            state.translatedVisibility,
            state.translationEngine,
            state.onDeviceFallback,
            state.youTubeTranslationFallback,
        ) { state.showsOnDeviceTranslations() }
    if (credited) TranslationCredit()
}

/** Settings → Translation → On this device only: who makes the translations, and Google's disclaimer. */
@Composable
internal fun TranslationCreditNote() {
    Column(
        Modifier.padding(top = 6.dp).testTag("translation_credit_note"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            stringResource(R.string.translation_credit_powered),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.translation_credit_disclaimer),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
