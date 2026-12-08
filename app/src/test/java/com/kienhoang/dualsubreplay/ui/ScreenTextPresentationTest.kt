package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ScreenTextLine
import com.kienhoang.dualsubreplay.data.ScreenTextScript
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading burned-in subtitles on screen (owner OK 2026-12-08, docs/specs/2026-12-08-read-text-on-the-video.md). */
class ScreenTextPresentationTest {
    private val noCaptions =
        DualSubUiState(
            activeVideoId = VIDEO_ID,
            liveFallback = true,
            noCaptions = true,
            statusMessage = TestUiStrings.get(R.string.status_waiting_for_captions),
        )
    private val reading = noCaptions.copy(screenText = ScreenTextStatus(VIDEO_ID, ScreenTextPhase.READING))

    @After fun stopReading() = ScreenTextBridge.stop()

    @Test fun aVideoWithoutCaptionsOffersToReadItsText() {
        assertTrue(canReadScreenText(noCaptions))
        assertFalse("Bilibili's picture comes from another site", canReadScreenText(noCaptions.copy(activeVideoId = "bili-BV1kYsW6NE6E")))
        assertFalse(canReadScreenText(noCaptions.copy(noCaptions = false)))
    }

    @Test fun whileReadingTheBoxWaitsForTextInsteadOfSayingThereAreNoCaptions() {
        assertFalse(reading.showsNoCaptions())
        val content = learningOverlayContent(reading, TestUiStrings)!!
        assertEquals(TestUiStrings.get(R.string.screen_text_reading), content.statusText)
        assertNull(content.originalText)
        assertFalse("No transcript to retry", showsOverlayRetry(reading))
        assertFalse(canReadScreenText(reading))
        val preparing = reading.copy(screenText = ScreenTextStatus(VIDEO_ID, ScreenTextPhase.PREPARING))
        assertEquals(TestUiStrings.get(R.string.screen_text_preparing), learningOverlayContent(preparing, TestUiStrings)!!.statusText)
    }

    @Test fun aReadLineShowsWithItsTranslationAndNoStatus() {
        val content = learningOverlayContent(reading.copy(liveOriginal = "我们走吧", liveTranslated = "Let's go"), TestUiStrings)!!
        assertEquals("我们走吧", content.originalText)
        assertEquals("Let's go", content.translatedText)
        assertNull(content.statusText)
    }

    @Test fun whenThePhoneCantReadTheCardComesBackAndSaysSo() {
        val unavailable = noCaptions.copy(screenText = ScreenTextStatus(VIDEO_ID, ScreenTextPhase.UNAVAILABLE))
        assertTrue(unavailable.showsNoCaptions())
        assertTrue(unavailable.screenTextUnavailable())
        assertEquals(TestUiStrings.get(R.string.screen_text_unavailable), learningOverlayContent(unavailable, TestUiStrings)!!.statusText)
    }

    @Test fun anotherVideosReadingDoesNotCount() {
        val other = noCaptions.copy(screenText = ScreenTextStatus("zzzzzzzzzzz", ScreenTextPhase.READING))
        assertFalse(other.readsScreenText())
        assertTrue(other.showsNoCaptions())
    }

    @Test fun theBridgeHandsTheReadLineToTheLivePathOnlyForItsVideo() {
        ScreenTextBridge.start(ScreenTextRequest(VIDEO_ID, ScreenTextScript.CHINESE, "en"))
        assertNull(ScreenTextBridge.liveSample(VIDEO_ID))
        ScreenTextBridge.read(VIDEO_ID, ScreenTextLine("我们走吧", "zh"), 12_000L)
        val sample = ScreenTextBridge.liveSample(VIDEO_ID)!!
        assertEquals("我们走吧", sample.text)
        assertEquals("zh", sample.languageCode)
        assertTrue(sample.present)
        assertTrue(sample.screenText)
        assertNull(ScreenTextBridge.liveSample("zzzzzzzzzzz"))
        // Reading noise keeps the revision, so the live path doesn't translate again.
        ScreenTextBridge.read(VIDEO_ID, ScreenTextLine("我们走吗", "zh"), 12_600L)
        assertEquals(sample.revision, ScreenTextBridge.liveSample(VIDEO_ID)!!.revision)
        // Another video's reads are ignored, and stopping clears everything.
        ScreenTextBridge.read("zzzzzzzzzzz", ScreenTextLine("other", "en"), 0L)
        assertEquals("我们走吧", ScreenTextBridge.liveSample(VIDEO_ID)!!.text)
        ScreenTextBridge.stop()
        assertNull(ScreenTextBridge.liveSample(VIDEO_ID))
        assertNull(ScreenTextBridge.status.value)
    }

    @Test fun aFailedReaderStopsAndSaysSo() {
        ScreenTextBridge.start(ScreenTextRequest(VIDEO_ID, ScreenTextScript.LATIN, "en"))
        ScreenTextBridge.phase(VIDEO_ID, ScreenTextPhase.UNAVAILABLE)
        assertNull(ScreenTextBridge.request.value)
        assertEquals(ScreenTextPhase.UNAVAILABLE, ScreenTextBridge.status.value?.phase)
    }

    @Test fun theFrameScriptOnlyDrawsTheOpenYouTubeVideo() {
        val script = webScreenTextFrameScript(VIDEO_ID)
        assertTrue(
            "if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;" in
                script,
        )
        assertTrue("pageId !== '$VIDEO_ID'" in script)
        assertTrue(".ad-showing" in script)
        assertTrue("toDataURL('image/jpeg'" in script)
        for (forbidden in listOf(
            "fetch(",
            "XMLHttpRequest",
            ".muted =",
            ".volume =",
            "playbackRate =",
            "currentTime =",
            ".play(",
            ".pause(",
        )) {
            assertFalse(forbidden, forbidden in script)
        }
        val odd = webScreenTextFrameScript("'); alert(1); ('")
        assertFalse("alert" in odd)
        assertTrue("if ('' === ''" in odd)
    }

    private companion object {
        const val VIDEO_ID = "abcdefghijk"
    }
}
