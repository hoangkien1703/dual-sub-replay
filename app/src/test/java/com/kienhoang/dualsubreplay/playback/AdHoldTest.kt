package com.kienhoang.dualsubreplay.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner report 2026-12-22: "when the ad in YouTube is playing, the subtitles run with it too". */
class AdHoldTest {
    private val hold = AdHold()

    private fun ad(session: String = "ad") = AdPageState(adShowing = true, sessionId = session, ready = true)

    private fun video(
        session: String = "video",
        ready: Boolean = true,
    ) = AdPageState(adShowing = false, sessionId = session, ready = ready)

    private fun holds(
        page: AdPageState,
        nowMs: Long,
        videoId: String = "abcdefghijk",
    ) = hold.holds(videoId, page, nowMs)

    @Test
    fun aVideoWithoutAdsNeverWaits() {
        val pages = listOf(video(), video(ready = false), video("seek:scrub"), video("other", ready = false))
        assertEquals(List(4) { false }, pages.mapIndexed { index, page -> holds(page, index * 33L) })
    }

    @Test
    fun anAdBeforeTheVideoHoldsUntilTheVideoStarts() {
        assertTrue(holds(ad(), 0))
        assertTrue(holds(ad(), 15_000))
        assertTrue("The video's source still loads", holds(video(ready = false), 15_033))
        assertFalse(holds(video(), 15_300))
        assertFalse(holds(video(), 15_333))
    }

    @Test
    fun anAdInTheMiddleHoldsAndTheVideoGoesOn() {
        assertFalse(holds(video("part1"), 0))
        assertTrue(holds(ad(), 60_000))
        assertTrue(holds(ad(), 66_000))
        assertFalse(holds(video("part2"), 66_033))
    }

    @Test
    fun twoAdsInARowHoldAcrossTheChange() {
        assertTrue(holds(ad("ad1"), 0))
        assertTrue(holds(ad("ad1"), 5_967))
        assertTrue("Between the ads nothing plays yet", holds(video("ad2", ready = false), 6_000))
        assertTrue(holds(ad("ad2"), 6_200))
        assertTrue(holds(ad("ad2"), 12_000))
        assertFalse(holds(video(), 12_033))
    }

    @Test
    fun skippingTheAdWaitsForTheVideoNotForTheAdsLastMoment() {
        assertTrue(holds(ad(), 5_000))
        // YouTube takes the ad's class off first: the page still reports the ad's time.
        assertTrue(holds(video("ad"), 5_033))
        assertTrue(holds(video("ad"), 5_300))
        assertFalse(holds(video("video"), 5_333))
    }

    @Test
    fun aSourceThatChangedWhileTheAdStillShowedGoesOnAfterAMoment() {
        assertTrue(holds(ad("video"), 1_000))
        assertTrue(holds(video("video"), 1_000 + AD_SOURCE_WAIT_MS - 1))
        assertFalse(holds(video("video"), 1_000 + AD_SOURCE_WAIT_MS))
    }

    @Test
    fun aSlowVideoNeverKeepsTheSubtitlesWaitingForGood() {
        assertTrue(holds(ad(), 1_000))
        assertTrue(holds(video(ready = false), 1_000 + AD_SETTLE_MAX_MS - 1))
        assertFalse(holds(video(ready = false), 1_000 + AD_SETTLE_MAX_MS))
        assertFalse("Later loading is the video's own", holds(video(ready = false), 1_033 + AD_SETTLE_MAX_MS))
    }

    @Test
    fun seekingAfterTheAdDoesNotWaitAgain() {
        assertTrue(holds(ad(), 1_000))
        assertFalse(holds(video(), 1_100))
        assertFalse(holds(video("seek:scrub", ready = false), 1_200))
    }

    @Test
    fun anotherVideoStartsFresh() {
        assertTrue(holds(ad(), 1_000))
        assertFalse(holds(video("ad"), 1_033, videoId = "zzzzzzzzzzz"))
        assertTrue("Its own ad holds it", holds(ad("ad3"), 1_066, videoId = "zzzzzzzzzzz"))
    }

    @Test
    fun theLengthCheckOnlyEverClearsALongVideo() {
        assertTrue("item.videoDetails.videoId === pageVideo" in AD_PLAYS_FUNCTION)
        assertTrue("length >= 180 && Math.abs(video.duration - length) <= 1.5" in AD_PLAYS_FUNCTION)
        // The app only looks: nothing here touches the ad or its buttons.
        listOf("click(", ".currentTime =", ".playbackRate =", ".muted =", ".style", "remove(").forEach { touch ->
            assertFalse(touch, touch in AD_PLAYS_FUNCTION)
        }
    }
}
