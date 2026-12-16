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
 * Settings → Colors & theme → Brighter playing line (owner request 2026-12-15, "can we create setting for it with
 * the old one"). On by default (owner pick 2026-12-16, "i want "Brighter playing line" turn on by default, since now
 * this new theme don't make the Brighter playing line annoy"): the playing line has the `surfaceContainerHigh` fill
 * it always had. Off, dark themes use the dim fill from [playingLineFill].
 */
internal const val BRIGHT_PLAYING_LINE_PREFERENCE = "bright_playing_line"

/** "Brighter playing line" is on unless the user turned it off. */
internal const val BRIGHT_PLAYING_LINE_DEFAULT = true

internal fun readBrightPlayingLine(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(BRIGHT_PLAYING_LINE_PREFERENCE, BRIGHT_PLAYING_LINE_DEFAULT)

/** Whether the playing line keeps its earlier, brighter fill; `DualSubTheme` provides it from the setting. */
internal val LocalBrightPlayingLine = compositionLocalOf { BRIGHT_PLAYING_LINE_DEFAULT }

/** The setting's current value, following changes from the settings page and "Reset all settings". */
@Composable
internal fun rememberBrightPlayingLine(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var bright by remember { mutableStateOf(readBrightPlayingLine(context)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == BRIGHT_PLAYING_LINE_PREFERENCE || key == null) bright = readBrightPlayingLine(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return bright
}

/** Settings → Colors & theme → Brighter playing line. */
@Composable
internal fun BrightPlayingLineSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val bright = rememberBrightPlayingLine()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_bright_playing_line_title),
        description = stringResource(R.string.settings_bright_playing_line_description),
        checked = bright,
        onCheckedChange = { preferences.edit().putBoolean(BRIGHT_PLAYING_LINE_PREFERENCE, it).apply() },
        testTag = "bright_playing_line_switch",
    )
}
