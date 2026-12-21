package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleBoxOpacityTest {
    @Test
    fun untouchedPresetsRetainTheirOriginalAlphaAcrossThemes() {
        for (theme in AppColorThemeOption.entries) {
            for (option in SubtitleBoxBackgroundOption.entries) {
                val preset = subtitleBoxBackgroundColor(option.key, theme)
                assertEquals(preset, OverlayContrast(-1, false).applyTo(preset))
            }
        }
    }

    @Test
    fun zeroIsTransparentAndOnlyTheAlphaChannelChanges() {
        val color = Color(SubtitleBoxBackgroundOption.NAVY.argb)
        for (percent in listOf(0, 25, 50, 75, 100, 130)) {
            val expected = color.copy(alpha = percent.coerceAtMost(100) / 100f)
            assertEquals(expected, OverlayContrast(percent, true).applyTo(color))
            assertEquals(expected, OverlayContrast(percent, false).applyTo(color))
        }
        assertTrue(BOX_OPACITY in RESETTABLE_COLOR_PREFERENCES)
        assertTrue(BOX_OPACITY in RESETTABLE_SETTING_KEYS)
        assertTrue(BOX_TEXT_SHADOW in RESETTABLE_SETTING_KEYS)
        assertEquals(SearchableSetting.BOX_BACKGROUND, SearchableSetting.forKey(BOX_OPACITY))
        assertEquals(SearchableSetting.BOX_BACKGROUND, SearchableSetting.forKey(BOX_TEXT_SHADOW))
    }

    @Test
    fun aModsBoxDarknessFillsInOnlyWhileTheLearnersOwnIsUnset() {
        assertEquals(OverlayContrast(80, true), withModOpacity(OverlayContrast(-1, true), 80))
        assertEquals(OverlayContrast(40, false), withModOpacity(OverlayContrast(40, false), 80))
        assertEquals(OverlayContrast(-1, false), withModOpacity(OverlayContrast(-1, false), null))
    }
}
