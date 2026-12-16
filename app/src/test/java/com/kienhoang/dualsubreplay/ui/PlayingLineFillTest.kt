package com.kienhoang.dualsubreplay.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner pick 2026-12-15: the playing line's soft background is dimmer on dark themes, still visible on the panel. */
class PlayingLineFillTest {
    private val dark = darkColorScheme(background = Color(0xFF061420), surfaceContainerHigh = Color(0xFF16324A))

    @Test
    fun theDarkFillIsDimmerThanBeforeButStillShows() {
        val fill = playingLineFill(dark, light = false)
        assertTrue(fill.luminance() < dark.surfaceContainerHigh.luminance())
        assertTrue(fill.luminance() > dark.background.luminance())
    }

    @Test
    fun theLightThemeKeepsItsFill() {
        val light = lightColorScheme(surfaceContainerHigh = Color(0xFFE9EFF0))
        assertEquals(light.surfaceContainerHigh, playingLineFill(light, light = true))
    }

    @Test
    fun brighterPlayingLineBringsBackTheOldFill() {
        assertEquals(dark.surfaceContainerHigh, playingLineFill(dark, light = false, bright = true))
        assertEquals(playingLineFill(dark, light = false), playingLineFill(dark, light = false, bright = false))
    }

    @Test
    fun brighterPlayingLineIsOnByDefault() {
        // Owner pick 2026-12-16: with Deep Ocean the brighter line is the default; the dim one is a switch away.
        assertTrue(BRIGHT_PLAYING_LINE_DEFAULT)
    }
}
