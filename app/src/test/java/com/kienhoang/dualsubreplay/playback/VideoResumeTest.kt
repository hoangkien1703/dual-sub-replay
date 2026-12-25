package com.kienhoang.dualsubreplay.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoResumeTest {
    private val id = "dQw4w9WgXcQ"
    private val watch = "https://m.youtube.com/watch?v=$id"
    private val hour = 3_600_000L

    private class FakeMemory : VideoPositionMemory {
        val positions = mutableMapOf<String, Long>()
        var writes = 0

        override fun positionOf(videoId: String): Long? = positions[videoId]

        override fun remember(
            videoId: String,
            positionMs: Long,
            nowMs: Long,
        ) {
            writes++
            positions[videoId] = positionMs
        }

        override fun forget(videoId: String) {
            writes++
            positions.remove(videoId)
        }
    }

    private fun playback(
        positionMs: Long,
        paused: Boolean = false,
        durationMs: Long? = hour,
        ad: Boolean = false,
        videoId: String = id,
        pageId: Long = 0L,
    ) = WebVideoPlayback(videoId, "Title", paused, positionMs, durationMs, 1f, ad = ad, pageId = pageId)

    @Test
    fun resumeTargetJumpsOnlyForwardToALaterSavedTime() {
        assertEquals(2_960_000L, resumeTargetMs(2_960_000L, startMs = 2_900_000L, durationMs = hour))
        // YouTube started later (watched further on another device): keep it.
        assertNull(resumeTargetMs(2_960_000L, startMs = 3_000_000L, durationMs = hour))
        // Close enough already.
        assertNull(resumeTargetMs(2_960_000L, startMs = 2_958_000L, durationMs = hour))
    }

    @Test
    fun resumeTargetSkipsShortVideosEarlyTimesAndWatchedEnds() {
        assertNull(resumeTargetMs(null, startMs = 0L, durationMs = hour))
        assertNull(resumeTargetMs(4_000L, startMs = 0L, durationMs = hour))
        assertNull(resumeTargetMs(30_000L, startMs = 0L, durationMs = 50_000L))
        assertNull(resumeTargetMs(hour - 10_000L, startMs = 0L, durationMs = hour))
    }

    @Test
    fun reopenedVideoJumpsToTheSavedTimeOnce() {
        val memory = FakeMemory().apply { positions[id] = 2_960_000L }
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        // Not loaded yet: no length.
        assertNull(keeper.onPlayback(playback(0L, durationMs = null), 0L))
        assertEquals(2_960_000L, keeper.onPlayback(playback(2_900_000L), 1_000L))
        // The page still reports the old time just after the jump: it is not saved over the right one.
        assertNull(keeper.onPlayback(playback(2_901_000L), 2_000L))
        assertEquals(2_960_000L, memory.positions[id])
        assertNull(keeper.onPlayback(playback(2_961_000L), 3_500L))
        assertNull(keeper.onPlayback(playback(2_900_000L), 4_500L))
    }

    @Test
    fun aLinkWithItsOwnStartTimeIsLeftWhereItStarts() {
        val memory = FakeMemory().apply { positions[id] = 2_960_000L }
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad("$watch&t=83s")
        assertNull(keeper.onPlayback(playback(83_000L), 0L))
        assertEquals(83_000L, memory.positions[id])
    }

    @Test
    fun aReloadByTheAppGoesOnWhereTheVideoWasEvenPastALinksStartTime() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad("$watch&t=83s")
        keeper.onPlayback(playback(83_000L), 0L)
        keeper.onPlayback(playback(87_000L), 4_000L)
        keeper.expectReload()
        assertEquals(87_000L, keeper.onPlayback(playback(83_000L), 6_000L))
    }

    @Test
    fun aReloadGoesOnWhereTheVideoWasWhenTheOldPageStillAnswers() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        keeper.onPlayback(playback(600_000L, pageId = 1L), 0L)
        keeper.expectReload()
        // The page's state is read once a second, and the old page stays until the new one arrives.
        assertNull(keeper.onPlayback(playback(601_000L, pageId = 1L), 1_000L))
        assertNull(keeper.onPlayback(null, 2_000L))
        assertEquals(601_000L, keeper.onPlayback(playback(0L, pageId = 2L), 3_000L))
        assertEquals(601_000L, memory.positions[id])
    }

    @Test
    fun aLinksStartTimeIsKeptWhenTheLastPageStillAnswers() {
        val memory = FakeMemory().apply { positions[id] = 2_960_000L }
        val keeper = VideoResumeKeeper(memory)
        keeper.onPlayback(playback(10_000L, videoId = "otherVideo1", pageId = 1L), 0L)
        keeper.expectLoad("$watch&t=83s")
        assertNull(keeper.onPlayback(playback(11_000L, videoId = "otherVideo1", pageId = 1L), 1_000L))
        assertNull(keeper.onPlayback(playback(83_000L, pageId = 2L), 2_000L))
        assertEquals(83_000L, memory.positions[id])
    }

    @Test
    fun anyOtherReloadGoesOnWhereTheVideoWasToo() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.onPlayback(playback(600_000L, pageId = 1L), 0L)
        assertEquals(600_000L, keeper.onPlayback(playback(0L, pageId = 2L), 3_000L))
        // Going back within the same page is the learner's choice.
        assertNull(keeper.onPlayback(playback(600_000L, pageId = 2L), 6_000L))
        assertNull(keeper.onPlayback(playback(20_000L, pageId = 2L), 7_000L))
        assertEquals(20_000L, memory.positions[id])
    }

    @Test
    fun anAdFirstWaitsForTheVideoItself() {
        val memory = FakeMemory().apply { positions[id] = 600_000L }
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        assertNull(keeper.onPlayback(playback(5_000L, durationMs = 15_000L, ad = true), 0L))
        assertNull(keeper.onPlayback(playback(10_000L, durationMs = 15_000L, ad = true), 30_000L))
        assertEquals(600_000L, keeper.onPlayback(playback(0L), 31_000L))
    }

    @Test
    fun playingSavesEveryFewSecondsAndAtOnceOnPause() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        keeper.onPlayback(playback(10_000L), 0L)
        assertEquals(10_000L, memory.positions[id])
        keeper.onPlayback(playback(12_000L), 2_000L)
        assertEquals(10_000L, memory.positions[id])
        keeper.onPlayback(playback(15_000L), 5_000L)
        assertEquals(15_000L, memory.positions[id])
        keeper.onPlayback(playback(16_000L, paused = true), 6_000L)
        assertEquals(16_000L, memory.positions[id])
        val writes = memory.writes
        keeper.onPlayback(playback(16_000L, paused = true), 7_000L)
        assertEquals(writes, memory.writes)
    }

    @Test
    fun leavingTheScreenSavesTheLastTimeSeen() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        keeper.onPlayback(playback(10_000L), 0L)
        keeper.onPlayback(playback(13_000L), 3_000L)
        keeper.flush()
        assertEquals(13_000L, memory.positions[id])
    }

    @Test
    fun movingToAnotherVideoSavesTheFirstOne() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        keeper.onPlayback(playback(100_000L), 0L)
        keeper.onPlayback(playback(103_000L), 3_000L)
        keeper.onPlayback(playback(0L, videoId = "otherVideo1", durationMs = null), 4_000L)
        assertEquals(103_000L, memory.positions[id])
    }

    @Test
    fun aWatchedVideoIsForgottenSoItStartsOver() {
        val memory = FakeMemory().apply { positions[id] = 100_000L }
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad("$watch&t=100s")
        keeper.onPlayback(playback(hour - 5_000L, paused = true), 0L)
        assertNull(memory.positions[id])
    }

    @Test
    fun shortsAndLiveStreamsAreNotSaved() {
        val memory = FakeMemory()
        val keeper = VideoResumeKeeper(memory)
        keeper.expectLoad(watch)
        keeper.onPlayback(playback(20_000L, durationMs = 40_000L), 0L)
        assertEquals(0, memory.writes)
        keeper.expectLoad(watch)
        repeat(30) { second -> keeper.onPlayback(playback(second * 1_000L, durationMs = null), second * 1_000L) }
        assertEquals(0, memory.writes)
    }

    @Test
    fun savedPositionsKeepTheNewestAndSurviveEncoding() {
        val many = (1..MAX_REMEMBERED_VIDEOS + 5).associate { "video$it" to SavedVideoPosition(it * 1_000L, it.toLong()) }
        val decoded = decodeVideoPositions(encodeVideoPositions(many))
        assertEquals(MAX_REMEMBERED_VIDEOS, decoded.size)
        assertNull(decoded["video1"])
        assertEquals(
            SavedVideoPosition((MAX_REMEMBERED_VIDEOS + 5) * 1_000L, (MAX_REMEMBERED_VIDEOS + 5).toLong()),
            decoded["video${MAX_REMEMBERED_VIDEOS + 5}"],
        )
        assertEquals(emptyMap<String, SavedVideoPosition>(), decodeVideoPositions("not json"))
        assertEquals(emptyMap<String, SavedVideoPosition>(), decodeVideoPositions(null))
    }
}
