package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPictureInPictureTest {
    private val state = DualSubUiState()
    private val both = PipCaptions(translation = true)

    @Test
    fun autoEntryExcludesYouTubeAndAllowsSupportedWebSources() {
        val supportedUrl = "https://example.com/watch/lesson-1"
        assertTrue(isSupportedWebPipUrl(supportedUrl))
        assertTrue(isSupportedWebPipUrl("http://localhost:8080/video.mp4"))
        assertFalse(isSupportedWebPipUrl("https://m.youtube.com/watch?v=testvideo01"))
        assertFalse(isSupportedWebPipUrl("https://www.youtube.com/watch?v=testvideo01"))
        assertFalse(isSupportedWebPipUrl("https://youtu.be/testvideo01"))
        assertFalse(isSupportedWebPipUrl("javascript:alert(1)"))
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
}
