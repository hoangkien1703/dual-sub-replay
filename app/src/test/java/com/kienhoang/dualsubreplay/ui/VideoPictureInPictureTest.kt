package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPictureInPictureTest {
    private val state = DualSubUiState()
    private val content = LearningOverlayContent("Hello", "Hola", null)

    private val both = PipCaptions(translation = true)

    @Test
    fun onlyOriginalIsSelectedByDefault() {
        assertEquals(listOf("Hello"), pictureInPictureLines(state, content.copy(thirdText = "Bonjour")))
        assertEquals(emptyList<String>(), pictureInPictureLines(state, content.copy(originalText = null)))
    }

    @Test
    fun autoEntryNeedsAnOptedInPlayingYouTubePage() {
        val url = "https://m.youtube.com/watch?v=testvideo01"
        val pip = PipPlayback()
        val sample = WebPlaybackSnapshot(url, 8f)
        pip.observe(sample)
        assertEquals(true, canAutoPip(true, false, pip.playing, pip.url))
        assertEquals(false, canAutoPip(false, false, true, url))
        assertEquals(false, canAutoPip(true, true, true, url))
        assertEquals(false, canAutoPip(true, false, true, "https://m.youtube.com/"))
        assertEquals(false, canAutoPip(true, false, true, "https://youtube.com.evil.test/watch?v=testvideo01"))
        listOf(sample.copy(paused = true), sample.copy(currentSecond = null), sample.copy(adShowing = true)).forEach {
            pip.observe(it)
            assertEquals(false, canAutoPip(true, false, pip.playing, pip.url))
        }
        pip.observe(sample)
        pip.reset()
        assertEquals(false, pip.playing)
    }

    @Test
    fun controlsRespectTheBuildAndSystemLimit() {
        assertEquals(listOf(PipAction.AUDIO, PipAction.PAUSE, PipAction.NEXT), pipActions(true, true, 3))
        assertEquals(listOf(PipAction.AUDIO, PipAction.PLAY, PipAction.NEXT), pipActions(false, true, 3))
        assertEquals(listOf(PipAction.AUDIO, PipAction.PLAY), pipActions(false, true, 2))
        assertEquals(listOf(PipAction.AUDIO, PipAction.PAUSE), pipActions(true, true, 2))
        assertEquals(listOf(PipAction.PLAY, PipAction.NEXT), pipActions(false, false, 3))
        assertEquals(listOf(PipAction.PAUSE, PipAction.NEXT), pipActions(true, false, 3))
        assertEquals(listOf(PipAction.PAUSE), pipActions(true, true, 1))
    }

    @Test
    fun aResumeCannotFollowAnotherVideoOrSession() {
        val pip = PipPlayback()
        val sample = WebPlaybackSnapshot("https://m.youtube.com/watch?v=testvideo01", 8f, sessionId = "one")
        pip.observe(sample)
        val request = PipResume(audioOnly = true)
        pip.resume = request
        pip.observe(sample.copy(paused = true))
        assertEquals(request, pip.resume)
        pip.observe(sample.copy(sessionId = "two"))
        assertEquals(null, pip.resume)
        pip.resume = request
        pip.reset()
        assertEquals(null, pip.resume)
    }

    @Test
    fun keepsTheChosenLineOrder() {
        val above = state.copy(translationPosition = TranslationPosition.ABOVE)
        assertEquals(listOf("Hello", "Hola"), pictureInPictureLines(state, content, both))
        assertEquals(listOf("Hola", "Hello"), pictureInPictureLines(above, content, both))
    }

    @Test
    fun closedCaptionsAndHiddenLinesStayHidden() {
        assertEquals(emptyList<String>(), pictureInPictureLines(state.copy(subtitlesClosedByUser = true), content))
        assertEquals(listOf("Hola"), pictureInPictureLines(state, content.copy(originalText = null), both))
        assertEquals(listOf("Hello"), pictureInPictureLines(state, content.copy(translatedText = " ")))
    }

    @Test
    fun noStatusOrPlaceholderBetweenLines() {
        assertEquals(emptyList<String>(), pictureInPictureLines(state, null))
        assertEquals(emptyList<String>(), pictureInPictureLines(state, LearningOverlayContent(null, null, "Waiting")))
    }

    @Test
    fun overridesApplyOnlyToAvailableLines() {
        val options = both.copy(above = true, third = true)
        val three = content.copy(thirdText = "Bonjour")
        assertEquals(listOf("Hola", "Bonjour", "Hello"), pictureInPictureLines(state, three, options))
        assertEquals(listOf("Hello"), pictureInPictureLines(state, content.copy(translatedText = null), options))
        assertEquals(emptyList<String>(), pictureInPictureLines(state, content, PipCaptions(original = false, translation = false)))
    }

    @Test
    fun pipResumeConfirmsSustainedPlayWithoutWaitingForSlowMediaPoll() {
        val paused = WebVideoPlayback("vid1", "Title", paused = true, positionMs = 1_000, durationMs = 60_000, playbackRate = 1f)
        val playing = paused.copy(paused = false)
        assertFalse(shouldConfirmPipResume(pipPlaying = true, media = paused, videoId = "vid1", audioOnly = false, stablePipTicks = 1))
        assertTrue(shouldConfirmPipResume(pipPlaying = true, media = paused, videoId = "vid1", audioOnly = false, stablePipTicks = 2))
        assertFalse(shouldConfirmPipResume(pipPlaying = true, media = paused, videoId = "vid1", audioOnly = true, stablePipTicks = 5))
        assertTrue(shouldConfirmPipResume(pipPlaying = true, media = playing, videoId = "vid1", audioOnly = true, stablePipTicks = 1))
    }

    @Test
    fun pipDiagnosticSummaryFormatsPrivacySafeFields() {
        val summary = formatPipDiagnostic(false, false, true, false, "STARTED", "\"rs=4,p=true;play,pauseCall:ytp\"")
        assertTrue(summary.contains("pip=false"))
        assertTrue(summary.contains("fs=true"))
        assertTrue(summary.contains("lc=STARTED"))
        assertTrue(summary.contains("js=rs=4,p=true;play,pauseCall:ytp"))
    }
}
