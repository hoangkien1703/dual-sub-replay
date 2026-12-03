package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R

/**
 * Settings → Colors & theme → Boxes around subtitle lines (owner pick 2026-12-03, after Reddit feedback on the
 * Play screenshots). Off by default: the transcript's lines sit flat on the panel and only the playing line has
 * a soft background. On brings back the outlined boxes of earlier versions.
 */
internal const val BOXED_SUBTITLE_LINES_PREFERENCE = "boxed_subtitle_lines"

internal fun readBoxedSubtitleLines(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(BOXED_SUBTITLE_LINES_PREFERENCE, false)

/** Whether the transcript's lines are drawn as outlined boxes; `DualSubTheme` provides it from the setting. */
internal val LocalBoxedSubtitleLines = compositionLocalOf { false }

/** The setting's current value, following changes from the settings page, the AI assistant and "Reset all settings". */
@Composable
internal fun rememberBoxedSubtitleLines(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var boxed by remember { mutableStateOf(readBoxedSubtitleLines(context)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == BOXED_SUBTITLE_LINES_PREFERENCE || key == null) boxed = readBoxedSubtitleLines(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return boxed
}

/** Settings → Colors & theme → Boxes around subtitle lines. */
@Composable
internal fun BoxedSubtitleLinesSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val boxed = rememberBoxedSubtitleLines()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_boxed_subtitle_lines_title),
        description = stringResource(R.string.settings_boxed_subtitle_lines_description),
        checked = boxed,
        onCheckedChange = { preferences.edit().putBoolean(BOXED_SUBTITLE_LINES_PREFERENCE, it).apply() },
        testTag = "boxed_subtitle_lines_switch",
    )
}
