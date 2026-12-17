package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.*
import org.junit.Test

class CaptionPlaybackClockTest {
    private fun sample(
        second: Float = 10f,
        epoch: Long = 1000,
        session: String = "a",
    ) = WebPlaybackSnapshot("https://m.youtube.com/watch?v=dQw4w9WgXcQ", second, sampledAtEpochMs = epoch, sessionId = session)

    @Test fun projectsSamplingTimeInsteadOfCallbackArrivalAtEverySpeed() {
        listOf(0.5, 1.0, 1.5, 2.0).forEach { rate ->
            val clock = CaptionPlaybackClock()
            assertTrue(clock.accept(sample().copy(playbackRate = rate), 100, 180, 1080))
            assertEquals(10000 + (100 * rate).toLong(), clock.position(200))
        }
    }

    @Test fun bufferingAndPauseDoNotAdvanceAndStaleDataExpires() {
        listOf(sample().copy(paused = true), sample().copy(buffering = true)).forEach { stopped ->
            val clock = CaptionPlaybackClock()
            assertTrue(clock.accept(stopped, 100, 100, 1000))
            assertEquals(10000L, clock.position(220))
            assertNull(clock.position(351))
        }
    }

    @Test fun rejectsDelayedOutOfOrderAndRetiredElementCallbacks() {
        val clock = CaptionPlaybackClock()
        assertFalse(clock.accept(sample(), 100, 800, 1700))
        assertTrue(clock.accept(sample(), 100, 110, 1010))
        assertTrue(clock.accept(sample(2f, 1100, "b"), 200, 210, 1110))
        assertFalse(clock.accept(sample(11f, 1050), 200, 220, 1120))
        assertFalse(clock.accept(sample(12f, 1200), 300, 310, 1210))
        assertEquals(2040L, clock.position(240))
    }

    @Test fun pausedScrubShowsAStableTargetWhileVideoBuffersButRejectsMovingAndInternalSeeks() {
        val clock = CaptionPlaybackClock()

        fun at(
            t: Long,
            sec: Float,
            session: String = "a:scrub",
        ): Long? {
            val data = sample(sec, t, session).copy(paused = true, buffering = true, seeking = true)
            assertTrue(clock.accept(data, t, t, t))
            return clock.position(t)
        }
        assertNull(at(1000, 40f))
        assertNull(at(1300, 42f))
        assertNull(at(1400, 42f))
        assertEquals(42000L, at(1500, 42f))
        assertEquals(42000L, at(1600, 42f))
        assertNull(at(1700, 16f, "b:scrub"))
        assertEquals(16000L, at(2000, 16f, "b:scrub"))
        assertNull(at(2300, 12f, "internal"))
        assertNull(at(2600, 12f, "internal"))
    }

    @Test fun seeksReanchorWithoutSmoothingAcrossDiscontinuity() {
        val clock = CaptionPlaybackClock()
        assertTrue(clock.accept(sample(), 100, 100, 1000))
        assertTrue(clock.accept(sample(2f, 1100, "seek").copy(seeking = true), 200, 200, 1100))
        assertNull(clock.position(220))
        assertTrue(clock.accept(sample(2f, 1200, "seek"), 300, 300, 1200))
        assertEquals(2033L, clock.position(333))
    }

    @Test fun smallClockCorrectionsCannotMoveHighlightTimeBackwardWithinSession() {
        val clock = CaptionPlaybackClock()
        assertTrue(clock.accept(sample(10f, 1000, "playing"), 100, 100, 1000))
        assertEquals(10099L, clock.position(199))

        assertTrue(clock.accept(sample(10.04f, 1100, "playing"), 200, 200, 1100))
        assertEquals(10099L, clock.position(200))
        assertEquals(10100L, clock.position(260))

        assertTrue(clock.accept(sample(2f, 1200, "seek"), 300, 300, 1200))
        assertEquals(2000L, clock.position(300))
    }

    @Test fun controlledSteadyPlaybackAddsLessThan150msAcrossPresentationRestarts() {
        repeat(3) {
            val clock = CaptionPlaybackClock()
            for (elapsed in 0L..3000L step 33) {
                val sampleTime = elapsed / 100 * 100
                clock.accept(sample(sampleTime / 1000f, 1000 + sampleTime), sampleTime, sampleTime + 25, 1025 + sampleTime)
                val projected = clock.position(elapsed + 25)!!
                assertTrue(kotlin.math.abs(projected - (elapsed + 25)) < 150)
            }
        }
    }
}
