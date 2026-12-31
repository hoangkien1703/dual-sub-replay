package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTimelineTest {
    private val rows = listOf(SubtitleSegment(0, 500L, 2_000L, "Bonjour", "Hello"))
    private val page =
        DualSubUiState(
            activeVideoId = "page",
            liveFallback = true,
            pausedSeek = PausedSeek("page", 45_000L),
            playbackPaused = true,
            currentIndex = 22,
            activeWordIndex = 5,
            sourcePreference = "ja",
            targetLanguage = "vi",
            translatedVisibility = CaptionVisibility.PAUSED,
            transcriptFollow = TranscriptFollow.CENTER,
            thirdLineEnabled = true,
            thirdLanguage = "es",
            thirdLines = ThirdLines("page", "es", mapOf(0L to "Wrong line")),
        )

    @Test
    fun usesFileCursorAndLanguagesWithSharedReadingPreferences() {
        val third = ThirdLines("local-1", "es", mapOf(0L to "Hola"))
        val local = page.localTimelineState("local-1", rows, 0, "fr", "en", true, ExploreStudy(), third)
        assertEquals("local-1", local.activeVideoId)
        assertEquals(0, local.playbackCursor().currentIndex)
        assertEquals(-1, local.activeWordIndex)
        assertNull(local.pausedSeek)
        assertFalse(local.liveFallback)
        assertEquals("fr", local.resolvedSourceLanguage)
        assertEquals("en", local.targetLanguage)
        assertEquals("Hola", local.thirdLineFor(rows.first()))
        assertEquals(TranscriptFollow.CENTER, local.transcriptFollow)
        assertFalse(local.showTranslation())
        assertTrue(local.copy(playbackPaused = true).showTranslation())
        assertEquals("vi", page.targetLanguage)
    }

    @Test
    fun doesNotUsePageLanguageForUnknownFilesOrRevealHiddenTranslations() {
        val study = ExploreStudy().apply { hidden = true }
        val local = page.localTimelineState("local-2", rows, 0, null, "en", false, study, ThirdLines())
        assertFalse(local.wordLearningEnabled)
        assertFalse(local.tapToLearnEnabled)
        assertFalse(local.showTranslation())
        assertNull(local.thirdLineFor(rows.first()))
    }
}
