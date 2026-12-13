package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R

/**
 * Settings → Reading → Fullscreen text size (Discussion #81, jhonecard, owner pick 2026-12-09): the
 * fullscreen overlay's own text size, so subtitles can be made big enough to cover a video's
 * burned-in subtitles without making the normal-mode lines too big. Until it is moved it follows
 * Text size, so nothing changes for anyone who never touches it.
 */
internal const val FULLSCREEN_FONT_SCALE_PREFERENCE = "fullscreen_font_scale"

/** The stored fullscreen size, or null while it still follows Text size. */
internal fun storedFullscreenFontScale(preferences: SharedPreferences): Float? =
    if (preferences.contains(FULLSCREEN_FONT_SCALE_PREFERENCE)) {
        normalizeFontScale(preferences.getFloat(FULLSCREEN_FONT_SCALE_PREFERENCE, DEFAULT_FONT_SCALE))
    } else {
        null
    }

/** The text size the fullscreen overlay uses. */
internal fun DualSubUiState.fullscreenTextScale(): Float = fullscreenFontScale ?: fontScale

/**
 * The slider under Text size. It writes the preference itself; [AppViewModel] hears the change
 * and the fullscreen overlay follows.
 */
@Composable
internal fun FullscreenTextSizeSlider(
    fontScale: Float,
    peek: SettingsPeekState,
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var stored by remember { mutableStateOf(storedFullscreenFontScale(preferences)) }
    val value = stored ?: fontScale
    val label = stringResource(R.string.settings_fullscreen_text_size, (value * 100).toInt())
    val steps = fontScaleSteps(LocalTvLayout.current)
    val range = MIN_FONT_SCALE..MAX_FONT_SCALE
    Column(Modifier.fillMaxWidth().settingAnchor(FULLSCREEN_FONT_SCALE_PREFERENCE)) {
        Text(label)
        Slider(
            value = value,
            onValueChange = { scale ->
                val safe = normalizeFontScale(scale)
                stored = safe
                preferences.edit().putFloat(FULLSCREEN_FONT_SCALE_PREFERENCE, safe).apply()
            },
            modifier =
                Modifier
                    .tvArrowsLeave()
                    .peekWhileHeld(peek.fullscreenFontScaleSlider, label, value, range, steps)
                    .testTag("fullscreen_font_scale_slider"),
            interactionSource = peek.fullscreenFontScaleSlider.interaction,
            valueRange = range,
            steps = steps,
        )
    }
}
