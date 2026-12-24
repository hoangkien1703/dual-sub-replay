package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import kotlin.math.roundToInt

/** How bright the dark themes are, from [DARKEST_THEME] to [BRIGHTEST_THEME]; 0, the middle, is each theme's own look. */
const val THEME_BRIGHTNESS_PREFERENCE = "theme_brightness"

internal const val DARKEST_THEME = -100
internal const val DEFAULT_THEME_BRIGHTNESS = 0
internal const val BRIGHTEST_THEME = 100

/** Stops between the two ends: five steps each way, so the theme's own look is easy to find again. */
private const val THEME_BRIGHTNESS_STEPS = 9

/**
 * How far the two ends move the backgrounds' lightness (0 to 1). Chosen by contrast, not by eye: at the bright end
 * the smallest contrast of any text the app shows on any theme's cards is still 4.5:1, and at the dark end cards still
 * stand out from the page (ThemeBrightnessTest).
 */
private const val DARKEST_SHIFT = 0.045f
private const val BRIGHTEST_SHIFT = 0.035f

/** Black has nothing to darken and Light is not a dark theme, so neither has the slider. */
internal val AppColorThemeOption.hasBrightness: Boolean get() = !isLight && this != AppColorThemeOption.BLACK

internal fun storedThemeBrightness(preferences: SharedPreferences): Int =
    preferences.getInt(THEME_BRIGHTNESS_PREFERENCE, DEFAULT_THEME_BRIGHTNESS).coerceIn(DARKEST_THEME, BRIGHTEST_THEME)

/** What to add to the lightness of a theme's dark colors at [brightness]; exactly 0 in the middle. */
internal fun themeBrightnessShift(brightness: Int): Float =
    if (brightness < 0) {
        brightness * DARKEST_SHIFT / -DARKEST_THEME
    } else {
        brightness * BRIGHTEST_SHIFT / BRIGHTEST_THEME
    }

/** The slider under the theme cards. Its track fills from the middle, the theme's own look. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeBrightnessSetting(
    preferences: SharedPreferences,
    brightness: Int,
) {
    val title = stringResource(R.string.settings_theme_brightness_title)
    val slider =
        rememberSliderState(
            value = brightness.toFloat(),
            steps = THEME_BRIGHTNESS_STEPS,
            trackRange = DARKEST_THEME.toFloat()..BRIGHTEST_THEME.toFloat(),
        )
    // Reset and its Undo can change the value while this page is open.
    SideEffect { slider.value = brightness.toFloat() }
    Text(title, modifier = Modifier.padding(top = 4.dp))
    Slider(
        state = slider,
        onValueChange = { preferences.edit().putInt(THEME_BRIGHTNESS_PREFERENCE, it.roundToInt()).apply() },
        modifier =
            Modifier
                .semantics { contentDescription = title }
                .tvArrowsLeave()
                .testTag(THEME_BRIGHTNESS_PREFERENCE),
        track = { SliderDefaults.CenteredTrack(it) },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(R.string.settings_theme_brightness_darker, R.string.settings_theme_brightness_brighter).forEach { end ->
            Text(
                stringResource(end),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
