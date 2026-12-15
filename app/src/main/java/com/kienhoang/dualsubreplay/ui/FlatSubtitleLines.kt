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
 * screenshots). On, the lines sit flat on the panel and only the playing line has a soft background. Off, every
 * line in the transcript is an outlined box and the playing line has the glowing outline.
 *
 * On by default for new installs (owner pick 2026-12-15, "our app could be too bright", "just soft fill"). An
 * install set up before that keeps its boxes ([keepBoxedLinesForEarlierInstall]).
 */
internal const val FLAT_SUBTITLE_LINES_PREFERENCE = "flat_subtitle_lines"

/** New installs get flat lines. */
internal const val FLAT_SUBTITLE_LINES_DEFAULT = true

/** Set once the install has been checked by [keepBoxedLinesForEarlierInstall]. */
internal const val FLAT_LINES_DEFAULT_CHECKED_PREFERENCE = "flat_lines_default_checked"

internal fun readFlatSubtitleLines(preferences: SharedPreferences): Boolean =
    preferences.getBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, FLAT_SUBTITLE_LINES_DEFAULT)

internal fun readFlatSubtitleLines(context: Context): Boolean =
    readFlatSubtitleLines(context.getSharedPreferences("dual_sub_preferences", 0))

/**
 * Runs once per install, before any screen: an install set up before flat lines became the default keeps the
 * boxed lines it had, unless the person already picked. New installs store nothing and get the new default.
 */
internal fun keepBoxedLinesForEarlierInstall(preferences: SharedPreferences) {
    if (preferences.getBoolean(FLAT_LINES_DEFAULT_CHECKED_PREFERENCE, false)) return
    val editor = preferences.edit().putBoolean(FLAT_LINES_DEFAULT_CHECKED_PREFERENCE, true)
    if (preferences.getBoolean("onboarding_completed", false) && !preferences.contains(FLAT_SUBTITLE_LINES_PREFERENCE)) {
        editor.putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false)
    }
    editor.commit()
}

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
