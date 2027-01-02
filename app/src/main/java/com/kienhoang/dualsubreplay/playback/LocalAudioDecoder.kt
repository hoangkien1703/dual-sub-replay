package com.kienhoang.dualsubreplay.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.kienhoang.dualsubreplay.data.GEMINI_AUDIO_RATE
import com.kienhoang.dualsubreplay.data.MonoResampler
import com.kienhoang.dualsubreplay.data.downmixToMono
import com.kienhoang.dualsubreplay.data.floatToPcm16
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteOrder

/** The video file has no sound track the phone can decode. */
internal class NoAudioTrackException : IOException("The video has no sound track this phone can read.")

/** Validated audio parameters required to downmix and resample decoded PCM samples. */
internal data class DecodedAudioFormat(
    val sampleRate: Int,
    val channelCount: Int,
)

/** Rejects missing, zero, or negative sample rate or channel count with [IOException]. */
internal fun validatedAudioFormat(
    sampleRate: Int?,
    channelCount: Int?,
): DecodedAudioFormat {
    if (sampleRate == null || sampleRate <= 0 || channelCount == null || channelCount <= 0) {
        throw IOException("The video's sound format is missing or invalid.")
    }
    return DecodedAudioFormat(sampleRate, channelCount)
}

internal fun MediaFormat.validatedAudioFormat(): DecodedAudioFormat =
    validatedAudioFormat(integerOrNull(MediaFormat.KEY_SAMPLE_RATE), integerOrNull(MediaFormat.KEY_CHANNEL_COUNT))

private fun MediaFormat.integerOrNull(key: String): Int? =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

/**
 * Reads the sound of a local video (a picked file's content address) as 16 kHz, one-channel
 * samples, a clip at a time, with the phone's own decoders. Nothing is played or recorded, so no
 * permission is asked (owner rule 2026-10-20: as few permission prompts as possible).
 */
internal class LocalAudioDecoder(
    private val context: Context,
    private val uri: Uri,
) {
    /** The video's length in milliseconds, or 0 when the file doesn't say. */
    suspend fun durationMs(): Long =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: RuntimeException) {
                0L
            } finally {
                retriever.release()
            }
        }

    /** The sound from [startMs] to [endMs]. */
    suspend fun clip(
        startMs: Long,
        endMs: Long,
    ): ShortArray =
        withContext(Dispatchers.Default) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                val track =
                    (0 until extractor.trackCount).firstOrNull { index ->
                        extractor.getTrackFormat(index).mime().startsWith("audio/")
                    } ?: throw NoAudioTrackException()
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val initial = format.validatedAudioFormat()
                val decoder = MediaCodec.createDecoderByType(format.mime())
                codec = decoder
                decoder.configure(format, null, null, 0)
                decoder.start()
                extractor.seekTo(startMs * MICROS_PER_MS, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                decode(extractor, decoder, initial, startMs * MICROS_PER_MS, endMs * MICROS_PER_MS)
            } catch (error: IllegalStateException) {
                throw IOException("The phone couldn't decode the video's sound.", error)
            } catch (error: IllegalArgumentException) {
                throw IOException("The phone couldn't open the video's sound.", error)
            } finally {
                try {
                    codec?.stop()
                } catch (_: IllegalStateException) {
                    // Already stopped by an error.
                }
                codec?.release()
                extractor.release()
            }
        }

    private suspend fun decode(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        initialFormat: DecodedAudioFormat,
        startUs: Long,
        endUs: Long,
    ): ShortArray {
        var audio = initialFormat
        var floats = false
        var resampler = MonoResampler(audio.sampleRate, GEMINI_AUDIO_RATE)
        val output = ShortChunks()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            currentCoroutineContext().ensureActive()
            if (!inputDone) {
                val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    val buffer = decoder.getInputBuffer(index) ?: error("No input buffer")
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0 || extractor.sampleTime > endUs) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val format = decoder.outputFormat
                    audio = format.validatedAudioFormat()
                    floats = format.integerOrNull(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    resampler = MonoResampler(audio.sampleRate, GEMINI_AUDIO_RATE)
                }
                index >= 0 -> {
                    val buffer = decoder.getOutputBuffer(index)
                    if (buffer != null && info.size > 0 && info.presentationTimeUs in startUs..endUs) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val ordered = buffer.order(ByteOrder.nativeOrder())
                        val samples =
                            if (floats) {
                                floatToPcm16(FloatArray(info.size / FLOAT_BYTES).also { ordered.asFloatBuffer().get(it) })
                            } else {
                                ShortArray(info.size / SHORT_BYTES).also { ordered.asShortBuffer().get(it) }
                            }
                        output.add(resampler.push(downmixToMono(samples, audio.channelCount)))
                    }
                    decoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        }
        return output.joined()
    }

    private fun MediaFormat.mime(): String = getString(MediaFormat.KEY_MIME).orEmpty()

    /** Decoded pieces kept apart until the clip is done, so no array is copied again and again. */
    private class ShortChunks {
        private val chunks = mutableListOf<ShortArray>()

        fun add(chunk: ShortArray) {
            if (chunk.isNotEmpty()) chunks += chunk
        }

        fun joined(): ShortArray {
            val all = ShortArray(chunks.sumOf { it.size })
            var at = 0
            chunks.forEach { chunk ->
                chunk.copyInto(all, at)
                at += chunk.size
            }
            return all
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MICROS_PER_MS = 1_000L
        const val SHORT_BYTES = 2
        const val FLOAT_BYTES = 4
    }
}
