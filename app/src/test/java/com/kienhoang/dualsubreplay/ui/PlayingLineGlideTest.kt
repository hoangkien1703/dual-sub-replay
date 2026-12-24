package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlayingLineGlideTest {
    private val rows = listOf(4L, 5L, 6L, 7L)

    /** Rows 4, 5 and 6 with a gap of 5 between them; row 5 is taller. */
    private val spans = mapOf(4L to LineSpan(0, 40), 5L to LineSpan(45, 60), 6L to LineSpan(110, 40))

    @Test
    fun onlyTheNextLineOnTheSamePageGlides() {
        assertTrue(glidesToNextLine(4L, 5L, rows))
        assertTrue(glidesToNextLine(5L, 6L, rows))
        // The last row on screen turns the page; the first line has nowhere to come from.
        assertFalse(glidesToNextLine(6L, 7L, rows))
        assertFalse(glidesToNextLine(null, 5L, rows))
        // A replay, a line back, a jump, and a line above the screen.
        assertFalse(glidesToNextLine(5L, 5L, rows))
        assertFalse(glidesToNextLine(6L, 5L, rows))
        assertFalse(glidesToNextLine(4L, 6L, rows))
        assertFalse(glidesToNextLine(3L, 4L, rows))
        assertFalse(glidesToNextLine(20L, 21L, rows))
    }

    @Test
    fun theBoxStartsAndEndsExactlyOnTheRows() {
        assertEquals(GlideSlice(0f, 40f, 45f), glideSlice(4f, 4L, spans::get))
        assertEquals(GlideSlice(0f, 60f, 65f), glideSlice(5f, 5L, spans::get))
    }

    @Test
    fun halfwayBothRowsDrawTheSameBoxAndTheUpperRowFillsTheGap() {
        // In the list the box runs from 22.5 to 72.5: half the way down and halfway between the two heights.
        assertEquals(GlideSlice(22.5f, 72.5f, 45f), glideSlice(4.5f, 4L, spans::get))
        assertEquals(GlideSlice(22.5f - 45f, 72.5f - 45f, 65f), glideSlice(4.5f, 5L, spans::get))
    }

    @Test
    fun aRowOffScreenLeavesTheUsualFade() {
        assertNull(glideSlice(6.5f, 6L, spans::get))
        assertNull(glideSlice(4.5f, 9L, spans::get))
        // The last row laid out has no gap under it to draw.
        assertEquals(GlideSlice(0f, 40f, 40f), glideSlice(6f, 6L, spans::get))
    }

    @Test
    fun thePanelTitleNamesOnlyTheLanguage() {
        assertEquals("English", panelSourceName("en", "English (auto-generated)", Locale.ENGLISH))
        assertEquals("English", panelSourceName("en-GB", "English (United Kingdom)", Locale.ENGLISH))
        assertEquals("Tiếng Anh", panelSourceName("en", "English (auto-generated)", Locale.forLanguageTag("vi")))
        assertEquals("Japanese", panelSourceName("ja", null, Locale.ENGLISH))
        // The two ways to write Chinese stay apart.
        assertEquals("Chinese (Traditional)", panelSourceName("zh-TW", "Chinese (Taiwan)", Locale.ENGLISH))
        // A language without a name in the app keeps YouTube's.
        assertEquals("Klingon", panelSourceName("tlh", "Klingon (auto-generated)", Locale.ENGLISH))
    }
}
