package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Settings → Subtitle text → Subtitle font: what is stored for the learner's own font file. */
class SubtitleFontTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theStoredFontReadsBackWithItsName() {
        val font = StoredSubtitleFont("1766500000000", "Be Vietnam Pro / Medium")
        assertEquals(font, storedSubtitleFont(font.asPreference()))
    }

    @Test
    fun anythingElseStoredMeansTheAppFont() {
        for (stored in listOf(null, "", "Roboto", "/Roboto", "12/", "12/ ", "../../databases/words", "1a/Roboto", "١٢/Roboto")) {
            assertNull(stored, storedSubtitleFont(stored))
        }
    }

    @Test
    fun theNameIsTheFileNameWithoutItsEnding() {
        assertEquals("Lexend-Regular", subtitleFontName("Lexend-Regular.ttf"))
        assertEquals("Noto Sans JP", subtitleFontName("Noto Sans JP.OTF"))
        assertEquals("Atkinson.v2", subtitleFontName("primary:Fonts/Atkinson.v2"))
        assertEquals(".ttf", subtitleFontName(".ttf"))
        assertEquals("Font", subtitleFontName(null))
        assertEquals(60, subtitleFontName("a".repeat(200)).length)
    }

    @Test
    fun aFileOverTheLimitIsNotCopiedWhole() {
        val copy = folder.newFile()
        assertTrue(ByteArray(20_000) { 7 }.inputStream().copyFontTo(copy, maxBytes = 20_000))
        assertEquals(20_000L, copy.length())
        assertFalse(ByteArray(20_001).inputStream().copyFontTo(copy, maxBytes = 20_000))
        assertTrue(copy.length() <= 20_000)
    }
}
