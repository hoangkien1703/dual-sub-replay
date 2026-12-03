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
 * Settings → Colors & theme → Flat subtitle lines (owner pick 2026-12-03, after Reddit feedback on the Play
 * screenshots). Off by default: every line in the transcript is an outlined box. On, the lines sit flat on the
 * panel and only the playing line has a soft background.
 */
internal const val FLAT_SUBTITLE_LINES_PREFERENCE = "flat_subtitle_lines"

internal fun readFlatSubtitleLines(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false)

/** Whether the transcript's lines sit flat, without boxes; `DualSubTheme` provides it from the setting. */
internal val LocalFlatSubtitleLines = compositionLocalOf { false }

/** The setting's current value, following changes from the settings page, the AI assistant and "Reset all settings". */
@Composable
internal fun rememberFlatSubtitleLines(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var flat by remember { mutableStateOf(readFlatSubtitleLines(context)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == FLAT_SUBTITLE_LINES_PREFERENCE || key == null) flat = readFlatSubtitleLines(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return flat
}

/** Settings → Colors & theme → Flat subtitle lines. */
@Composable
internal fun FlatSubtitleLinesSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val flat = rememberFlatSubtitleLines()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_flat_subtitle_lines_title),
        description = stringResource(R.string.settings_flat_subtitle_lines_description),
        checked = flat,
        onCheckedChange = { preferences.edit().putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, it).apply() },
        testTag = "flat_subtitle_lines_switch",
    )
}
