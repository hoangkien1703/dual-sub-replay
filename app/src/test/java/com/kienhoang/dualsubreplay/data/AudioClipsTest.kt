package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** How Explore cuts a local video's sound into clips for Gemini (docs/specs/2026-12-19-explore-local-video.md). */
class AudioClipsTest {
    @Test
    fun aVideoIsCutIntoThreeMinuteClips() {
        val parts = localAudioParts(durationMs = 7 * 60_000L)
        assertEquals(listOf(0L..180_000L, 180_000L..360_000L, 360_000L..420_000L), parts)
    }

    @Test
    fun aTinyLastClipGoesWithTheOneBeforeIt() {
        val parts = localAudioParts(durationMs = 361_000L)
        assertEquals(listOf(0L..180_000L, 180_000L..361_000L), parts)
    }

    @Test
    fun continuingStartsAtTheClipGeminiHadNotFinished() {
        assertEquals(listOf(180_000L..360_000L, 360_000L..420_000L), localAudioParts(420_000L, fromMs = 200_000L))
        assertTrue(localAudioParts(0L).isEmpty())
    }

    @Test
    fun stereoBecomesOneChannel() {
        assertArrayEquals(shortArrayOf(150, -50), downmixToMono(shortArrayOf(100, 200, -100, 0), channels = 2))
        val mono = shortArrayOf(1, 2, 3)
        assertArrayEquals(mono, downmixToMono(mono, channels = 1))
    }

    @Test
    fun floatSamplesBecomeSixteenBit() {
        val expected = shortArrayOf(0, Short.MAX_VALUE, (-Short.MAX_VALUE).toShort(), Short.MAX_VALUE)
        assertArrayEquals(expected, floatToPcm16(floatArrayOf(0f, 1f, -1f, 2f)))
    }

    @Test
    fun resamplingGivesTheRightLengthAcrossPieces() {
        val resampler = MonoResampler(fromRate = 48_000, toRate = 16_000)
        var total = 0
        repeat(10) { total += resampler.push(ShortArray(4_800) { 1_000 }).size }
        // One second at 48 kHz is about one second at 16 kHz, and a steady sound stays steady.
        assertTrue(total in 15_990..16_010)
        assertTrue(resampler.push(ShortArray(4_800) { 1_000 }).all { it == 1_000.toShort() })
        val same = shortArrayOf(5, 6, 7)
        assertArrayEquals(same, MonoResampler(16_000, 16_000).push(same))
    }

    @Test
    fun resamplingDrawsAStraightLineBetweenSamples() {
        val out = MonoResampler(fromRate = 8_000, toRate = 16_000).push(shortArrayOf(0, 100, 200))
        assertArrayEquals(shortArrayOf(0, 50, 100, 150), out)
    }

    @Test
    fun aWavFileHasTheHeaderGeminiExpects() {
        val wav = wavFile(shortArrayOf(1, -1, 300))
        val buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 6, buffer.getInt(4))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals(1, buffer.getShort(22).toInt())
        assertEquals(GEMINI_AUDIO_RATE, buffer.getInt(24))
        assertEquals(16, buffer.getShort(34).toInt())
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        assertEquals(6, buffer.getInt(40))
        assertEquals(44 + 6, wav.size)
        assertEquals(300, buffer.getShort(48).toInt())
    }

    @Test
    fun aSilentClipIsNotSent() {
        assertTrue(isNearlySilent(ShortArray(16_000) { 20 }))
        assertFalse(isNearlySilent(ShortArray(16_000) { if (it == 900) 4_000 else 0 }))
    }

    @Test
    fun aClipsLinesMoveToWhereTheClipStarts() {
        val moved = cuesInVideo(listOf(RawCaptionCue(1_000L, 2_000L, "Hi")), clipStartMs = 180_000L)
        assertEquals(listOf(RawCaptionCue(181_000L, 182_000L, "Hi")), moved)
    }

    @Test
    fun aLineHeardAtTheEndOfOneClipAndTheStartOfTheNextIsKeptOnce() {
        val existing = listOf(RawCaptionCue(176_000L, 180_500L, "See you tomorrow"))
        val added =
            listOf(
                RawCaptionCue(179_800L, 180_400L, "See you tomorrow"),
                RawCaptionCue(181_000L, 183_000L, "Bye"),
            )
        assertEquals(existing + added.last(), joinClipCues(existing, added))
        assertEquals(added, joinClipCues(emptyList(), added))
    }

    @Test
    fun resamplerAndDownmixerRejectZeroOrNegativeAudioParameters() {
        for ((from, to) in listOf(0 to 16_000, -48_000 to 16_000, 48_000 to 0, 48_000 to -16_000)) {
            val error = runCatching { MonoResampler(from, to) }.exceptionOrNull()
            assertTrue("Expected IllegalArgumentException for $from -> $to, got $error", error is IllegalArgumentException)
        }
        for (channels in listOf(0, -1, -2)) {
            val error = runCatching { downmixToMono(shortArrayOf(1, 2), channels) }.exceptionOrNull()
            assertTrue("Expected IllegalArgumentException for channels=$channels, got $error", error is IllegalArgumentException)
        }
    }
}
