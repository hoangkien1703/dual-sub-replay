package com.kienhoang.dualsubreplay.playback

import android.media.MediaFormat
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Verifies damaged local audio formats fail cleanly with [IOException] rather than crashing or hanging. */
class LocalAudioDecoderAndroidTest {
    @Test
    fun mediaFormatValidationThrowsIoExceptionOnMissingZeroOrNegativeFields() {
        val valid = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_RAW, 44_100, 2)
        assertEquals(DecodedAudioFormat(44_100, 2), valid.validatedAudioFormat())

        val missingRate =
            MediaFormat().apply {
                setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_AUDIO_RAW)
                setInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            }
        val missingChannels =
            MediaFormat().apply {
                setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_AUDIO_RAW)
                setInteger(MediaFormat.KEY_SAMPLE_RATE, 16_000)
            }
        val zeroRate = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_RAW, 0, 1)
        val negativeChannels = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_RAW, 16_000, -1)

        for (format in listOf(missingRate, missingChannels, zeroRate, negativeChannels)) {
            val error = runCatching { format.validatedAudioFormat() }.exceptionOrNull()
            assertTrue("Expected IOException for $format, got $error", error is IOException)
        }
    }

    @Test
    fun damagedWavFileFailsWithIoExceptionWithoutHanging() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "damaged-audio-test.wav")
        try {
            file.writeBytes(syntheticWav(sampleRate = 0, channels = 0))
            val error =
                runCatching {
                    runBlocking { LocalAudioDecoder(context, Uri.fromFile(file)).clip(0, 1_000) }
                }.exceptionOrNull()
            assertTrue("Expected IOException for damaged WAV, got $error", error is IOException)
        } finally {
            file.delete()
        }
    }

    private fun syntheticWav(
        sampleRate: Int,
        channels: Int,
    ): ByteArray {
        val dataBytes = 64
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataBytes)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * channels * 2)
        buffer.putShort((channels * 2).toShort())
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes)
        return buffer.array()
    }
}
