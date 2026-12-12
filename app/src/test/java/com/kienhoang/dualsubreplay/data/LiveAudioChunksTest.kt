package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class LiveAudioChunksTest {
    @Test
    fun runsComeFromThePagesJsonText() {
        val runs = parseLiveAudioRuns("\"[[12.5,20.25],[30,41.5]]\"")
        assertEquals(listOf(LiveAudioRun(12_500, 20_250), LiveAudioRun(30_000, 41_500)), runs)
        assertEquals(emptyList<LiveAudioRun>(), parseLiveAudioRuns("null"))
        assertEquals(emptyList<LiveAudioRun>(), parseLiveAudioRuns("\"not json\""))
    }

    @Test
    fun aPieceWaitsForTenSecondsOfNewSound() {
        val runs = listOf(LiveAudioRun(100_000, 108_000))
        assertNull(nextLiveAudioWindow(runs, null))
        val window = nextLiveAudioWindow(listOf(LiveAudioRun(100_000, 115_000)), null)!!
        assertEquals(114_950L - 10_000L, window.startMs)
        assertEquals(114_950L, window.endMs)
    }

    @Test
    fun aPieceContinuesWhereTheLastOneEnded() {
        val runs = listOf(LiveAudioRun(100_000, 130_000))
        val window = nextLiveAudioWindow(runs, heardUntilMs = 115_000)!!
        assertEquals(115_000L, window.startMs)
        assertEquals(129_950L, window.endMs)
        assertNull(nextLiveAudioWindow(runs, heardUntilMs = 125_000))
    }

    @Test
    fun soundFarBehindIsSkipped() {
        val runs = listOf(LiveAudioRun(0, 100_000))
        val window = nextLiveAudioWindow(runs, heardUntilMs = 10_000)!!
        assertEquals(99_950L - 10_000L, window.startMs)
    }

    @Test
    fun theLiveModeSendsEverythingNewAndRestartsNearTheEdge() {
        val runs = listOf(LiveAudioRun(50_000, 60_000))
        assertEquals(LiveAudioWindow(58_950, 59_950), nextStreamWindow(runs, null))
        assertEquals(LiveAudioWindow(59_000, 59_950), nextStreamWindow(runs, 59_000))
        assertNull(nextStreamWindow(runs, 59_950))
        // A seek: the old position is outside the newest run, so it starts again near its end.
        assertEquals(LiveAudioWindow(58_950, 59_950), nextStreamWindow(runs, 20_000))
    }

    @Test
    fun soundIsResampledToSixteenKilohertz() {
        val samples = ShortArray(24_000) { (it % 100).toShort() }
        val resampled = resamplePcm(samples, 24_000, 16_000)
        assertEquals(16_000, resampled.size)
        assertEquals(0.toShort(), resampled[0])
        assertEquals(samples[3], resampled[2])
    }

    @Test
    fun aWavFileHasItsHeaderAndSamples() {
        val wav = wavBytes(shortArrayOf(1, -1), 16_000)
        assertEquals(48, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16_000, header.getInt(24))
        assertEquals(4, header.getInt(40))
        assertArrayEquals(byteArrayOf(1, 0, -1, -1), wav.copyOfRange(44, 48))
    }

    @Test
    fun silenceIsNotSent() {
        assertFalse(audiblePcm(ShortArray(100) { 10 }))
        assertTrue(audiblePcm(ShortArray(100) { if (it == 50) 2_000 else 0 }))
    }

    @Test
    fun theRequestSendsTheSoundAndThePrompt() {
        val body = liveAudioRequestBody(byteArrayOf(1, 2, 3))
        assertTrue(body.contains("\"mime_type\":\"audio/wav\""))
        assertTrue(body.contains("AQID"))
        assertTrue(body.contains("a few seconds of a live stream's sound"))
    }

    @Test
    fun liveAudioDrainParsesSamplesAndState() {
        val encoded = Base64.getEncoder().encodeToString(pcmBytes(shortArrayOf(100, -200, 300)))
        val raw = "\"{\\\"state\\\":\\\"running\\\",\\\"rate\\\":16000,\\\"track\\\":true,\\\"pcm\\\":\\\"$encoded\\\"}\""
        val drained = parseLiveAudioDrain(raw)!!
        assertEquals(16_000, drained.sampleRate)
        assertEquals("running", drained.state)
        assertTrue(drained.track)
        assertArrayEquals(shortArrayOf(100, -200, 300), drained.samples)
        assertNull(parseLiveAudioDrain("null"))
        assertNull(parseLiveAudioDrain("\"bad\""))
    }

    @Test
    fun hybridVadSignalsOnceAfterSpeechAndShortPause() {
        val vad = HybridVadDetector()
        val speech = ShortArray(1_600) { 2_000 } // 100 ms of speech at 16 kHz
        val silence = ShortArray(1_600) { 10 } // 100 ms of silence at 16 kHz
        // Pure silence never triggers.
        repeat(10) { assertFalse(vad.observe(silence, 16_000)) }
        // 800 ms of speech does not trigger while speaking.
        repeat(8) { assertFalse(vad.observe(speech, 16_000)) }
        // 400 ms pause is not enough; 500 ms triggers once.
        repeat(4) { assertFalse(vad.observe(silence, 16_000)) }
        assertTrue(vad.observe(silence, 16_000))
        // Continued silence does not re-trigger.
        repeat(10) { assertFalse(vad.observe(silence, 16_000)) }
    }
}
