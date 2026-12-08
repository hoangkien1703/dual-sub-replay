package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShadowingTurnTest {
    private val quiet = 0.002
    private val voice = 0.1

    /** Feeds [levels] (one per frame) until the turn ends, and returns the step that ended it and when. */
    private fun run(
        detector: ShadowingTurnDetector,
        levels: List<Double>,
    ): Pair<ShadowingStep, Long> {
        levels.forEachIndexed { index, level ->
            val step = detector.feed(level)
            if (step != ShadowingStep.LISTEN) return step to (index + 1L) * SHADOWING_FRAME_MS
        }
        return ShadowingStep.LISTEN to levels.size.toLong() * SHADOWING_FRAME_MS
    }

    private fun frames(
        ms: Long,
        level: Double,
    ) = List((ms / SHADOWING_FRAME_MS).toInt()) { level }

    @Test
    fun theTurnEndsAfterASilenceOnceTheLearnerSpoke() {
        val detector = ShadowingTurnDetector(lineMs = 2_000)
        val (step, endedAt) = run(detector, frames(600, quiet) + frames(1_500, voice) + frames(3_000, quiet))
        assertEquals(ShadowingStep.SPOKE, step)
        assertEquals((600 + 1_500 + SHADOWING_END_SILENCE_MS).toDouble(), endedAt.toDouble(), SHADOWING_FRAME_MS.toDouble())
        val take = detector.take!!
        assertEquals(600L, take.startMs)
        assertEquals(2_100L, take.endMs)
    }

    @Test
    fun aShortPauseInsideTheSentenceDoesNotEndTheTurn() {
        val detector = ShadowingTurnDetector(lineMs = 3_000)
        val (step, endedAt) =
            run(
                detector,
                frames(600, quiet) + frames(900, voice) + frames(600, quiet) + frames(900, voice) + frames(3_000, quiet),
            )
        assertEquals(ShadowingStep.SPOKE, step)
        assertEquals((3_000 + SHADOWING_END_SILENCE_MS).toDouble(), endedAt.toDouble(), SHADOWING_FRAME_MS.toDouble())
    }

    @Test
    fun aClickIsNotSpeechAndSilenceEndsTheTurnWithoutPlayback() {
        val detector = ShadowingTurnDetector(lineMs = 1_000)
        val (step, endedAt) = run(detector, frames(600, quiet) + frames(60, voice) + frames(10_000, quiet))
        assertEquals(ShadowingStep.SILENT, step)
        assertEquals(
            (minOf(SHADOWING_WAIT_FOR_SPEECH_MS, shadowingMaxMs(1_000))).toDouble(),
            endedAt.toDouble(),
            SHADOWING_FRAME_MS.toDouble(),
        )
        assertNull(detector.take)
    }

    @Test
    fun speechIsMeasuredAgainstTheRoomsNoise() {
        val noisy = 0.05
        val detector = ShadowingTurnDetector(lineMs = 2_000)
        // As loud as the room: not speech.
        assertEquals(ShadowingStep.SILENT, run(detector, frames(10_000, noisy)).first)
        val louder = ShadowingTurnDetector(lineMs = 2_000)
        assertEquals(ShadowingStep.SPOKE, run(louder, frames(300, noisy) + frames(1_000, 0.3) + frames(3_000, noisy)).first)
    }

    @Test
    fun theLongestTurnGrowsWithTheLineWithinBounds() {
        assertEquals(SHADOWING_MIN_TURN_MS, shadowingMaxMs(200))
        assertEquals(8_500L, shadowingMaxMs(3_000))
        assertEquals(SHADOWING_MAX_TURN_MS, shadowingMaxMs(60_000))
        val detector = ShadowingTurnDetector(lineMs = 3_000)
        // Speaking on and on ends at the limit, with a playback.
        val (step, endedAt) = run(detector, frames(300, quiet) + frames(30_000, voice))
        assertEquals(ShadowingStep.SPOKE, step)
        assertEquals((8_500L).toDouble(), endedAt.toDouble(), SHADOWING_FRAME_MS.toDouble())
    }

    @Test
    fun playbackKeepsALittleRoomAroundTheVoiceAndQuietVoicesGetLouder() {
        assertEquals(1_600 until 38_400, shadowingPlaybackRange(ShadowingTake(300, 2_150), 100_000))
        assertEquals(0 until 10_000, shadowingPlaybackRange(ShadowingTake(100, 5_000), 10_000))
        assertEquals(4f, shadowingGain(1_000))
        assertEquals(1f, shadowingGain(32_000))
        assertEquals(1f, shadowingGain(0))
        assertEquals(0.5, shadowingLevel(shortArrayOf(16_384, -16_384), 0, 2), 0.001)
    }
}
