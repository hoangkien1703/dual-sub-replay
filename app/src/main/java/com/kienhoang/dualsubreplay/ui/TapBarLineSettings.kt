package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

/**
 * Settings → Word learning → Other meanings in the tap bar (owner, 2026-12-28: off by default, so the
 * bar stays short). While it is off, Google is not asked. The Play build has no Google translation.
 */
internal const val OTHER_MEANINGS_PREFERENCE = "other_meanings"

/**
 * Settings → Word learning → Word form in the tap bar (owner, 2026-12-28: on by default, because it
 * explains why "felt" is translated as "feel"). The word card shows the form either way.
 */
internal const val TAP_BAR_WORD_FORM_PREFERENCE = "tap_bar_word_form"

internal const val DEFAULT_TAP_BAR_WORD_FORM = true

internal fun readOtherMeanings(context: Context): Boolean =
    !IS_PLAY_BUILD && context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(OTHER_MEANINGS_PREFERENCE, false)

internal fun readTapBarWordForm(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(TAP_BAR_WORD_FORM_PREFERENCE, DEFAULT_TAP_BAR_WORD_FORM)

/** The switches for the small lines under the tap bar's meaning, after Pronunciation in the tap bar. */
@Composable
internal fun TapBarLineSettings() {
    TapBarLineSwitch(
        TAP_BAR_WORD_FORM_PREFERENCE,
        ::readTapBarWordForm,
        R.string.settings_tap_bar_word_form_title,
        R.string.settings_tap_bar_word_form_description,
        "tap_bar_word_form_switch",
    )
    if (IS_PLAY_BUILD) return
    TapBarLineSwitch(
        OTHER_MEANINGS_PREFERENCE,
        ::readOtherMeanings,
        R.string.settings_other_meanings_title,
        R.string.settings_other_meanings_description,
        "other_meanings_switch",
    )
}

@Composable
private fun TapBarLineSwitch(
    key: String,
    read: (Context) -> Boolean,
    @StringRes title: Int,
    @StringRes description: Int,
    testTag: String,
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var enabled by remember { mutableStateOf(read(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" and the AI assistant change the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                if (changed == key || changed == null) enabled = read(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsSwitchRow(
        title = stringResource(title),
        description = stringResource(description),
        checked = enabled,
        onCheckedChange = {
            enabled = it
            preferences.edit().putBoolean(key, it).apply()
        },
        testTag = testTag,
    )
}
