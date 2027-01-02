package com.kienhoang.dualsubreplay.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor

/** Gemini hears speech at 16 kHz, so a clip is sent at that rate, in one channel. */
internal const val GEMINI_AUDIO_RATE = 16_000

/**
 * One request's clip of a local video's sound: 3 minutes is about 5.8 MB of WAV (7.7 MB as base64),
 * well under Gemini's 20 MB request limit, and short enough to keep its times close.
 */
internal const val LOCAL_AUDIO_PART_MS = 3 * 60_000L

/** The start of each clip from [fromMs] to the end of a video [durationMs] long. */
internal fun localAudioParts(
    durationMs: Long,
    fromMs: Long = 0L,
    partMs: Long = LOCAL_AUDIO_PART_MS,
): List<LongRange> {
    if (durationMs <= 0 || partMs <= 0) return emptyList()
    val parts = mutableListOf<LongRange>()
    var start = (fromMs.coerceAtLeast(0) / partMs) * partMs
    while (start < durationMs) {
        val end = (start + partMs).coerceAtMost(durationMs)
        // A last clip of under 2 s goes with the one before it.
        if (end - start < MIN_LAST_PART_MS && parts.isNotEmpty()) {
            val last = parts.removeAt(parts.lastIndex)
            parts += last.first..end
        } else {
            parts += start..end
        }
        start = end
    }
    return parts
}

private const val MIN_LAST_PART_MS = 2_000L

/** Interleaved samples of [channels] channels, averaged into one. */
internal fun downmixToMono(
    samples: ShortArray,
    channels: Int,
): ShortArray {
    require(channels > 0) { "channels must be positive: $channels" }
    if (channels == 1) return samples
    val frames = samples.size / channels
    return ShortArray(frames) { frame ->
        var sum = 0
        for (channel in 0 until channels) sum += samples[frame * channels + channel]
        (sum / channels).toShort()
    }
}

/** Float samples (-1..1) as 16-bit ones. */
internal fun floatToPcm16(samples: FloatArray): ShortArray =
    ShortArray(samples.size) { index ->
        (samples[index].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
    }

/**
 * Changes one channel's rate from [fromRate] to [toRate] a piece at a time, with straight lines
 * between samples: good enough for speech, which Gemini hears at 16 kHz anyway.
 */
internal class MonoResampler(
    private val fromRate: Int,
    private val toRate: Int,
) {
    init {
        require(fromRate > 0) { "fromRate must be positive: $fromRate" }
        require(toRate > 0) { "toRate must be positive: $toRate" }
    }

    /** Where the next output sample falls, in input samples counted from the start of the next piece. */
    private var position = 0.0
    private var previous: Short = 0
    private var started = false

    fun push(input: ShortArray): ShortArray {
        if (input.isEmpty()) return input
        if (fromRate == toRate) return input
        val step = fromRate.toDouble() / toRate
        val output = ShortArray((input.size / step).toInt() + 2)
        var count = 0
        // Index -1 is the last sample of the previous piece.
        if (!started) {
            previous = input[0]
            started = true
        }
        while (position < input.size - 1) {
            val index = floor(position).toInt()
            val fraction = position - index
            val before = if (index < 0) previous else input[index]
            val after = input[index + 1]
            output[count++] = (before + (after - before) * fraction).toInt().toShort()
            position += step
        }
        position -= input.size
        previous = input.last()
        return output.copyOf(count)
    }
}

/** [samples] (16-bit, one channel, [rate] Hz) as a WAV file. */
internal fun wavFile(
    samples: ShortArray,
    rate: Int = GEMINI_AUDIO_RATE,
): ByteArray {
    val dataBytes = samples.size * 2
    val buffer = ByteBuffer.allocate(WAV_HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
    buffer.putInt(WAV_HEADER_BYTES - 8 + dataBytes)
    buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
    buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
    buffer.putInt(16)
    buffer.putShort(1)
    buffer.putShort(1)
    buffer.putInt(rate)
    buffer.putInt(rate * 2)
    buffer.putShort(2)
    buffer.putShort(16)
    buffer.put("data".toByteArray(Charsets.US_ASCII))
    buffer.putInt(dataBytes)
    samples.forEach(buffer::putShort)
    return buffer.array()
}

private const val WAV_HEADER_BYTES = 44

/**
 * True when no sample of [samples] is louder than about -46 dB: such a clip is not sent, so a
 * silent stretch costs no Gemini request.
 */
internal fun isNearlySilent(samples: ShortArray): Boolean = samples.none { abs(it.toInt()) > SILENCE_LEVEL }

private const val SILENCE_LEVEL = 160

/** [cues] Gemini wrote for a clip, moved to where the clip starts in the video. */
internal fun cuesInVideo(
    cues: List<RawCaptionCue>,
    clipStartMs: Long,
): List<RawCaptionCue> = cues.map { it.copy(startMs = it.startMs + clipStartMs, endMs = it.endMs + clipStartMs) }

/**
 * [existing] lines and the next clip's [added] ones (already in video time). A line Gemini heard
 * at the very end of one clip and again at the start of the next is kept once.
 */
internal fun joinClipCues(
    existing: List<RawCaptionCue>,
    added: List<RawCaptionCue>,
): List<RawCaptionCue> {
    val last = existing.lastOrNull() ?: return added
    val fresh = added.filterNot { cue -> cue.startMs < last.endMs && (cue.text == last.text || cue.startMs <= last.startMs) }
    return existing + fresh
}
