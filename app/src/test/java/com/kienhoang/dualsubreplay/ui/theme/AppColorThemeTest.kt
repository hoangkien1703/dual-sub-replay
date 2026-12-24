package com.kienhoang.dualsubreplay.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.kienhoang.dualsubreplay.data.StudyDayLevel
import com.kienhoang.dualsubreplay.ui.APP_COLOR_THEME_PREFERENCE
import com.kienhoang.dualsubreplay.ui.AppColorThemeOption
import com.kienhoang.dualsubreplay.ui.AppThemeAccentOption
import com.kienhoang.dualsubreplay.ui.DEFAULT_APP_COLOR_THEME_KEY
import com.kienhoang.dualsubreplay.ui.DEFAULT_APP_THEME_ACCENT_KEY
import com.kienhoang.dualsubreplay.ui.RESETTABLE_SETTING_KEYS
import com.kienhoang.dualsubreplay.ui.storedAppColorTheme
import com.kienhoang.dualsubreplay.ui.studyDayColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AppColorThemeTest {
    private fun scheme(theme: AppColorThemeOption) = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, theme.key)

    @Test
    fun deepTealKeepsTheOldLookExactly() {
        val teal = scheme(AppColorThemeOption.DEEP_TEAL)
        assertEquals(Color(0xFF061416).toArgb(), teal.background.toArgb())
        assertEquals(Color(0xFF0E2427).toArgb(), teal.surfaceContainer.toArgb())
        assertEquals(Color(0xFF13C6D7).toArgb(), teal.primary.toArgb())
        assertTrue(APP_COLOR_THEME_PREFERENCE in RESETTABLE_SETTING_KEYS)
    }

    @Test
    fun oceanIsTheDefaultAndUsesTheLogosColours() {
        assertEquals(AppColorThemeOption.OCEAN, storedAppColorTheme(null))
        assertEquals(AppColorThemeOption.OCEAN, storedAppColorTheme("rainbow"))
        assertEquals(AppColorThemeOption.OCEAN.key, DEFAULT_APP_COLOR_THEME_KEY)
        val ocean = scheme(AppColorThemeOption.OCEAN)
        assertEquals(dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY).surface, ocean.surface)
        // The logo's cyan with the default accent; a colour picked in Settings stays that colour.
        assertEquals(LOGO_CYAN, ocean.primary)
        assertEquals(Color(0xFFFF7A8A), dualSubColorScheme("rose", AppColorThemeOption.OCEAN.key).primary)
        // Blue, and only a little brighter than the teal it was made from ("A Deep Ocean", owner pick 2026-12-15).
        val surface = ocean.surface
        assertTrue(surface.blue > surface.green && surface.green > surface.red)
        val teal = lightness(scheme(AppColorThemeOption.DEEP_TEAL).surface)
        assertTrue(lightness(surface) > teal * 1.05f && lightness(surface) < teal * 1.2f)
        // The settings preview swatch shows the theme's real surface.
        val swatch = Color(AppColorThemeOption.OCEAN.argb)
        assertEquals(ocean.surface.red, swatch.red, 0.02f)
        assertEquals(ocean.surface.green, swatch.green, 0.02f)
        assertEquals(ocean.surface.blue, swatch.blue, 0.02f)
        assertTrue(contrast(BRAND_SAPPHIRE_TEXT, ocean.surface) >= 4.5f)
    }

    @Test
    fun darkThemesStayDarkWithReadableText() {
        for (theme in AppColorThemeOption.entries.filter { !it.isLight }) {
            val colors = scheme(theme)
            assertTrue(theme.key, colors.background.luminance() < 0.05f)
            assertTrue(theme.key, contrast(colors.onSurface, colors.surface) >= 7f)
            assertTrue(theme.key, contrast(colors.onSurfaceVariant, colors.surfaceContainer) >= 4.5f)
        }
        assertEquals(Color.Black, scheme(AppColorThemeOption.BLACK).background)
    }

    @Test
    fun theLightThemeHasDarkTextAndADarkenedAccent() {
        val light = scheme(AppColorThemeOption.LIGHT)
        assertTrue(light.background.luminance() > 0.8f)
        assertTrue(contrast(light.onSurface, light.surface) >= 7f)
        assertTrue(contrast(light.onSurfaceVariant, light.surfaceContainer) >= 4.5f)
        assertTrue(contrast(light.primary, light.surface) >= 3f)
    }

    @Test
    fun calendarDaysAreReadableAndTellTheLevelsApartInEveryThemeAndAccent() {
        for (theme in AppColorThemeOption.entries) {
            for (accent in AppThemeAccentOption.entries) {
                val colors = dualSubColorScheme(accent.key, theme.key)
                val fills =
                    StudyDayLevel.entries.map { level ->
                        val (fill, text) = studyDayColors(level, colors)
                        val behind = if (level == StudyDayLevel.NONE) colors.background else fill
                        assertTrue("${theme.key} ${accent.key} $level", contrast(text, behind) >= 4.5f)
                        behind
                    }
                fills.zipWithNext().forEach { (less, more) ->
                    assertTrue("${theme.key} ${accent.key}", contrast(less, more) >= 1.25f)
                }
            }
        }
    }

    @Test
    fun retintKeepsLightnessAndTakesTheNewHue() {
        val teal = Color(0xFF173438)
        assertEquals(teal, retint(teal, null, 1f))
        val gray = retint(teal, null, 0f)
        assertEquals(gray.red, gray.green, 0.01f)
        assertEquals(gray.green, gray.blue, 0.01f)
        val navy = retint(teal, 220f, 1f)
        assertTrue(navy.blue > navy.green && navy.green > navy.red)
        assertEquals(lightness(teal), lightness(navy), 0.01f)
    }

    @Test
    fun liftBrightensDarkColoursButNotText() {
        val dark = Color(0xFF0C2023)
        assertEquals(lightness(dark) * 1.6f, lightness(retint(dark, null, 1f, lift = 1.6f)), 0.01f)
        assertEquals(0.5f, lightness(retint(Color(0xFF2A4649), null, 1f, lift = 5f)), 0.01f)
        val text = Color(0xFFE4F5F6)
        assertEquals(lightness(text), lightness(retint(text, null, 1f, lift = 1.6f)), 0.01f)
    }

    private fun lightness(color: Color) = (maxOf(color.red, color.green, color.blue) + minOf(color.red, color.green, color.blue)) / 2f

    private fun contrast(
        a: Color,
        b: Color,
    ): Float {
        val (high, low) = if (a.luminance() > b.luminance()) a.luminance() to b.luminance() else b.luminance() to a.luminance()
        return abs((high + 0.05f) / (low + 0.05f))
    }
}
