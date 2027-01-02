package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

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

    @Test
    fun aFreshFontIdNeverCollidesWithAnExistingCopy() {
        val dir = folder.newFolder("subtitle-font")
        File(dir, "1766500000000").writeBytes(byteArrayOf(1))
        val next = nextSubtitleFontId(dir, nowMs = 1766500000000L)
        assertEquals("1766500000001", next)
        assertEquals(StoredSubtitleFont(next, "Font"), storedSubtitleFont("$next/Font"))
        assertEquals("1", nextSubtitleFontId(dir, nowMs = 0L))
    }

    @Test
    fun thePreviousFontCopyStaysUntilTheNewPreferenceIsSaved() {
        val dir = folder.newFolder("subtitle-font")
        val oldCopy = File(dir, "100").apply { writeBytes(byteArrayOf(1)) }
        val newCopy = File(dir, "200").apply { writeBytes(byteArrayOf(2)) }

        var oldExistedDuringSave = false
        assertFalse(
            commitSubtitleFontCopy(dir, newCopy) {
                oldExistedDuringSave = oldCopy.exists()
                false
            },
        )
        assertTrue(oldExistedDuringSave)
        assertTrue(oldCopy.exists())
        assertFalse(newCopy.exists())

        newCopy.writeBytes(byteArrayOf(2))
        oldExistedDuringSave = false
        assertTrue(
            commitSubtitleFontCopy(dir, newCopy) {
                oldExistedDuringSave = oldCopy.exists()
                true
            },
        )
        assertTrue(oldExistedDuringSave)
        assertFalse(oldCopy.exists())
        assertTrue(newCopy.exists())
    }

    @Test
    fun leftoverFontFilesAreRemovedWhenNoFontIsSetAndWhenAnotherIsActive() {
        val dir = folder.newFolder("subtitle-font")
        val active = File(dir, "200").apply { writeBytes(byteArrayOf(2)) }
        val stray = File(dir, "100").apply { writeBytes(byteArrayOf(1)) }
        val strayDir = File(dir, "temp").apply { mkdirs() }
        File(strayDir, "partial").writeBytes(byteArrayOf(3))

        cleanSubtitleFontFolder(dir, keepId = "200")
        assertTrue(active.exists())
        assertFalse(stray.exists())
        assertFalse(strayDir.exists())

        cleanSubtitleFontFolder(dir, keepId = null)
        assertFalse(dir.exists())
    }

    @Test
    fun copySubtitleFontReturnsFalseWhenTheProviderThrowsIllegalArgumentException() {
        val copy = folder.newFile("picked-font")
        assertFalse(copySubtitleFont(copy) { throw IllegalArgumentException("bad provider uri") })
        assertFalse(copySubtitleFont(copy) { throw SecurityException("permission revoked") })
        assertFalse(copySubtitleFont(copy) { throw IOException("unreadable") })
        assertTrue(copySubtitleFont(copy) { byteArrayOf(1, 2, 3).inputStream() })
        assertEquals(3L, copy.length())
    }
}
