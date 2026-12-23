package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyLineTranslationTest {
    private val segment = SubtitleSegment(7, 0, 1_000, "I want to go home.", "Tôi muốn về nhà.")
    private val playing =
        DualSubUiState(
            segments = listOf(segment),
            currentIndex = 0,
            originalVisibility = CaptionVisibility.ALWAYS,
            translatedVisibility = CaptionVisibility.ALWAYS,
            playbackPaused = false,
        )

    @Test
    fun offUntilTurnedOnAndForUnknownValues() {
        assertEquals(EasyLineLevel.OFF, storedEasyLineLevel(null))
        assertEquals(EasyLineLevel.OFF, storedEasyLineLevel("c2"))
        assertEquals(EasyLineLevel.B1, storedEasyLineLevel("b1"))
        assertEquals(EasyLineLevel.OFF, StudySettings().easyLines)
        assertFalse(playing.hidesEasyTranslations(EasyLineLevel.OFF))
    }

    @Test
    fun onlyWhilePlayingWithBothTracksShown() {
        assertTrue(playing.hidesEasyTranslations(EasyLineLevel.B1))
        assertFalse("A pause shows every translation", playing.copy(playbackPaused = true).hidesEasyTranslations(EasyLineLevel.B1))
        // With the original hidden, the translation is the only text there is.
        assertFalse(playing.copy(originalVisibility = CaptionVisibility.NEVER).hidesEasyTranslations(EasyLineLevel.B1))
        assertFalse(playing.copy(translatedVisibility = CaptionVisibility.PAUSED).hidesEasyTranslations(EasyLineLevel.B1))
    }

    @Test
    fun theBoxKeepsTheOriginalAndOnlyItsOwnLineCounts() {
        val content = LearningOverlayContent(segment.originalText, segment.translatedText, null, segment = segment, thirdText = "third")
        val easy = content.withoutEasyTranslation(setOf(7L))
        assertEquals(segment.originalText, easy.originalText)
        assertNull(easy.translatedText)
        assertNull(easy.thirdText)
        assertEquals(content, content.withoutEasyTranslation(setOf(8L)))
        assertEquals(content, content.withoutEasyTranslation(emptySet()))
    }
}
