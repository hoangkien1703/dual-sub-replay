package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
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
    fun autoEntryExcludesYouTubeAndAllowsSupportedWebSources() {
        val supportedUrl = "https://example.com/watch/lesson-1"
        assertTrue(isSupportedWebPipUrl(supportedUrl))
        assertTrue(isSupportedWebPipUrl("http://localhost:8080/video.mp4"))
        assertFalse(isSupportedWebPipUrl("https://m.youtube.com/watch?v=testvideo01"))
        assertFalse(isSupportedWebPipUrl("https://www.youtube.com/watch?v=testvideo01"))
        assertFalse(isSupportedWebPipUrl("https://youtu.be/testvideo01"))
        assertFalse(isSupportedWebPipUrl("javascript:alert(1)"))

        assertTrue(canAutoPip(enabled = true, tv = false, playing = true, url = supportedUrl))
        assertFalse(canAutoPip(enabled = true, tv = false, playing = true, url = "https://m.youtube.com/watch?v=testvideo01"))
        assertFalse(canAutoPip(enabled = false, tv = false, playing = true, url = supportedUrl))
        assertFalse(canAutoPip(enabled = true, tv = true, playing = true, url = supportedUrl))
        assertFalse(canAutoPip(enabled = true, tv = false, playing = false, url = supportedUrl))
    }

    @Test
    fun localAndWebPipEligibilityRespectsSettingsAndPlaybackState() {
        assertTrue(canLocalVideoPip(enabled = true, tv = false, playing = true))
        assertFalse(canLocalVideoPip(enabled = false, tv = false, playing = true))
        assertFalse(canLocalVideoPip(enabled = true, tv = true, playing = true))
        assertFalse(canLocalVideoPip(enabled = true, tv = false, playing = false))

        val site = "https://vimeo.com/123456"
        assertTrue(canWebVideoPip(enabled = true, tv = false, hasVideo = true, paused = false, url = site))
        assertFalse(canWebVideoPip(enabled = true, tv = false, hasVideo = false, paused = false, url = site))
        assertFalse(canWebVideoPip(enabled = true, tv = false, hasVideo = true, paused = true, url = site))
        assertFalse(canWebVideoPip(enabled = true, tv = false, hasVideo = true, paused = false, url = "https://m.youtube.com/watch?v=abc"))
    }

    @Test
    fun aspectRatioClampsIntoAndroidPipBounds() {
        assertEquals(16 to 9, clampedPipAspectRatio(0, 0))

        val (tallNum, tallDen) = clampedPipAspectRatio(100, 1000)
        assertTrue(tallNum.toFloat() / tallDen.toFloat() >= 0.42f)

        val (wideNum, wideDen) = clampedPipAspectRatio(4000, 1000)
        assertTrue(wideNum.toFloat() / wideDen.toFloat() <= 2.39f)
    }

    @Test
    fun supportedControlsProvideCleanPlayPauseTransport() {
        assertEquals(listOf(PipAction.PAUSE), supportedPipActions(playing = true, limit = 3))
        assertEquals(listOf(PipAction.PLAY), supportedPipActions(playing = false, limit = 3))
        assertEquals(emptyList<PipAction>(), supportedPipActions(playing = true, limit = 0))
    }

    @Test
    fun localPipLinesRespectPreferencesAndOrder() {
        val segment = SubtitleSegment(1L, 0L, 2_000L, "Hello", "Hola")
        assertEquals(listOf("Hello"), localPipLines(state, segment))
        assertEquals(listOf("Hello", "Hola"), localPipLines(state, segment, both))
        assertEquals(listOf("Hola", "Hello"), localPipLines(state.copy(translationPosition = TranslationPosition.ABOVE), segment, both))
        assertEquals(emptyList<String>(), localPipLines(state.copy(subtitlesClosedByUser = true), segment, both))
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
