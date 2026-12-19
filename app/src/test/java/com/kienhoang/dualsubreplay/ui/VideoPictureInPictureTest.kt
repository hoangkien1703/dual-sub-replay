package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoPictureInPictureTest {
    private val state = DualSubUiState()
    private val content = LearningOverlayContent("Hello", "Hola", null)

    @Test
    fun keepsTheChosenLineOrder() {
        val above = state.copy(translationPosition = TranslationPosition.ABOVE)
        assertEquals(listOf("Hello", "Hola"), pictureInPictureLines(state, content))
        assertEquals(listOf("Hola", "Hello"), pictureInPictureLines(above, content))
    }

    @Test
    fun closedCaptionsAndHiddenLinesStayHidden() {
        assertEquals(emptyList<String>(), pictureInPictureLines(state.copy(subtitlesClosedByUser = true), content))
        assertEquals(listOf("Hola"), pictureInPictureLines(state, content.copy(originalText = null)))
        assertEquals(listOf("Hello"), pictureInPictureLines(state, content.copy(translatedText = " ")))
    }

    @Test
    fun noStatusOrPlaceholderBetweenLines() {
        assertEquals(emptyList<String>(), pictureInPictureLines(state, null))
        assertEquals(emptyList<String>(), pictureInPictureLines(state, LearningOverlayContent(null, null, "Waiting")))
    }

    @Test
    fun overridesApplyOnlyToAvailableLines() {
        val options = PipCaptions(above = true, third = true)
        val three = content.copy(thirdText = "Bonjour")
        assertEquals(listOf("Hola", "Bonjour", "Hello"), pictureInPictureLines(state, three, options))
        assertEquals(listOf("Hello"), pictureInPictureLines(state, content.copy(translatedText = null), options))
        assertEquals(emptyList<String>(), pictureInPictureLines(state, content, PipCaptions(original = false, translation = false)))
    }
}
