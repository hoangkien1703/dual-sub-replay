package com.kienhoang.dualsubreplay.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.kienhoang.dualsubreplay.ui.AppColorThemeOption
import com.kienhoang.dualsubreplay.ui.AppThemeAccentOption
import com.kienhoang.dualsubreplay.ui.BRIGHTEST_THEME
import com.kienhoang.dualsubreplay.ui.DARKEST_THEME
import com.kienhoang.dualsubreplay.ui.DEFAULT_APP_THEME_ACCENT_KEY
import com.kienhoang.dualsubreplay.ui.DEFAULT_THEME_BRIGHTNESS
import com.kienhoang.dualsubreplay.ui.RESETTABLE_COLOR_PREFERENCES
import com.kienhoang.dualsubreplay.ui.RESETTABLE_SETTING_KEYS
import com.kienhoang.dualsubreplay.ui.SearchableSetting
import com.kienhoang.dualsubreplay.ui.THEME_BRIGHTNESS_PREFERENCE
import com.kienhoang.dualsubreplay.ui.hasBrightness
import com.kienhoang.dualsubreplay.ui.themeBrightnessShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Theme brightness slider: nothing changes in the middle, and text stays readable all the way to both ends. */
class ThemeBrightnessTest {
    private val themes = AppColorThemeOption.entries.filter { it.hasBrightness }
    private val levels = DARKEST_THEME..BRIGHTEST_THEME step 20

    private fun scheme(
        theme: AppColorThemeOption,
        brightness: Int,
        accentKey: String = DEFAULT_APP_THEME_ACCENT_KEY,
    ) = dualSubColorScheme(accentKey, theme.key, brightness)

    /** Page and card of every theme before the slider existed (v1.13.1). */
    @Test
    fun theMiddleIsTheLookFromBeforeTheSlider() {
        val before =
            mapOf(
                AppColorThemeOption.OCEAN to Pair(0xFF061119, 0xFF0E202C),
                AppColorThemeOption.DEEP_TEAL to Pair(0xFF061416, 0xFF0E2427),
                AppColorThemeOption.NAVY to Pair(0xFF060B16, 0xFF0E1627),
                AppColorThemeOption.SLATE to Pair(0xFF0B0E11, 0xFF161A1F),
                AppColorThemeOption.PLUM to Pair(0xFF120616, 0xFF210E27),
                AppColorThemeOption.FOREST to Pair(0xFF06160F, 0xFF0E271B),
            )
        assertEquals(before.keys, themes.toSet())
        assertEquals(0f, themeBrightnessShift(DEFAULT_THEME_BRIGHTNESS), 0f)
        for ((theme, colors) in before) {
            val now = scheme(theme, DEFAULT_THEME_BRIGHTNESS)
            assertSame(theme.key, Color(colors.first), now.background)
            assertSame(theme.key, Color(colors.second), now.surfaceContainer)
        }
    }

    @Test
    fun blackAndLightHaveNoSliderAndIgnoreTheStoredValue() {
        for (theme in listOf(AppColorThemeOption.BLACK, AppColorThemeOption.LIGHT)) {
            assertTrue(theme.key, !theme.hasBrightness)
            for (level in levels) {
                assertEquals(scheme(theme, 0).background.toArgb(), scheme(theme, level).background.toArgb())
                assertEquals(scheme(theme, 0).surfaceContainer.toArgb(), scheme(theme, level).surfaceContainer.toArgb())
            }
        }
    }

    @Test
    fun everyStepIsBrighterThanTheOneBefore() {
        for (theme in themes) {
            levels.map { scheme(theme, it) }.zipWithNext().forEach { (darker, brighter) ->
                assertTrue(theme.key, darker.surface.luminance() < brighter.surface.luminance())
                assertTrue(theme.key, darker.surfaceContainer.luminance() < brighter.surfaceContainer.luminance())
            }
            assertNotEquals(scheme(theme, DARKEST_THEME).background, scheme(theme, BRIGHTEST_THEME).background)
        }
    }

    @Test
    fun textAndButtonsStayReadableAtEveryLevel() {
        for (theme in themes) {
            for (accent in AppThemeAccentOption.entries) {
                for (level in levels) checkContrast("${theme.key} ${accent.key} $level", scheme(theme, level, accent.key))
            }
        }
    }

    private fun checkContrast(
        name: String,
        colors: ColorScheme,
    ) {
        for (surface in surfaces(colors)) {
            assertContrast("$name body", 7f, colors.onSurface, surface)
            assertContrast("$name secondary", 4.5f, colors.onSurfaceVariant, surface)
        }
        for (surface in listOf(colors.background, colors.surface, colors.surfaceContainer, colors.surfaceContainerHigh)) {
            assertContrast("$name accent text", 4.5f, colors.primary, surface)
            assertContrast("$name small label", 4.5f, BRAND_SAPPHIRE_TEXT, surface)
        }
        assertContrast("$name button", 4.5f, colors.onPrimary, colors.primary)
        assertContrast("$name tonal button", 4.5f, colors.onSecondaryContainer, colors.secondaryContainer)
        assertContrast("$name tonal button hint", 4.5f, colors.onSurfaceVariant, colors.secondaryContainer)
        assertContrast("$name filled card", 4.5f, colors.onPrimaryContainer, colors.primaryContainer)
        // WCAG asks 3:1 of a control's outline.
        assertContrast("$name outline", 3f, colors.outline, colors.surface)
    }

    private fun surfaces(colors: ColorScheme) =
        listOf(
            colors.background,
            colors.surface,
            colors.surfaceVariant,
            colors.surfaceContainer,
            colors.surfaceContainerHigh,
            colors.surfaceContainerHighest,
        )

    @Test
    fun cardsStillStandOutFromThePageAtTheDarkEnd() {
        for (theme in themes) {
            val colors = scheme(theme, DARKEST_THEME)
            assertContrast("${theme.key} card", 1.05f, colors.surfaceContainer, colors.background)
            assertContrast("${theme.key} divider", 1.3f, colors.outlineVariant, colors.surfaceContainer)
        }
    }

    @Test
    fun theSliderIsResetWithTheColorsAndFoundBySearch() {
        assertTrue(THEME_BRIGHTNESS_PREFERENCE in RESETTABLE_COLOR_PREFERENCES)
        assertTrue(THEME_BRIGHTNESS_PREFERENCE in RESETTABLE_SETTING_KEYS)
        assertEquals(SearchableSetting.APP_COLORS, SearchableSetting.forKey(THEME_BRIGHTNESS_PREFERENCE))
    }

    private fun assertSame(
        name: String,
        expected: Color,
        actual: Color,
    ) {
        assertEquals(name, expected.red, actual.red, ONE_STEP)
        assertEquals(name, expected.green, actual.green, ONE_STEP)
        assertEquals(name, expected.blue, actual.blue, ONE_STEP)
    }

    private fun assertContrast(
        name: String,
        atLeast: Float,
        a: Color,
        b: Color,
    ) {
        val high = maxOf(a.luminance(), b.luminance())
        val low = minOf(a.luminance(), b.luminance())
        val contrast = (high + 0.05f) / (low + 0.05f)
        assertTrue("$name: $contrast is under $atLeast", contrast >= atLeast)
    }

    private companion object {
        /** One of a color channel's 255 steps, for rounding. */
        const val ONE_STEP = 1.01f / 255
    }
}
