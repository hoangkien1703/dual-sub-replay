package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * A video's sound for Gemini (GitHub build only, owner OK 2026-12-12,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). Low-latency streaming uses a small 16 kHz
 * page tap (`LiveAudioDrain`), plus Hybrid VAD silence detection so continuous speech finalizes promptly.
 */

/** The piece Flash-Lite hears to name the spoken language is at least this long. */
internal const val LIVE_AUDIO_MIN_CHUNK_MS = 10_000L

/** At most this much goes in one piece. */
internal const val LIVE_AUDIO_MAX_CHUNK_MS = 20_000L

/** Further behind than this (Gemini was slow or the key rested), older sound is skipped so the lines stay near live. */
internal const val LIVE_AUDIO_MAX_BEHIND_MS = 40_000L

/** The newest block may still be arriving; a piece ends this far before it. */
internal const val LIVE_AUDIO_EDGE_MS = 50L

/** Gemini's audio rate: 16 kHz, 16-bit, mono. */
internal const val LIVE_AUDIO_SEND_RATE = 16_000

/** One unbroken run of sound the page holds, in video milliseconds. */
internal data class LiveAudioRun(
    val startMs: Long,
    val endMs: Long,
)

/** The part of the video's sound to send next, in video milliseconds. */
internal data class LiveAudioWindow(
    val startMs: Long,
    val endMs: Long,
)

/** One drained batch from the low-latency live page tap (`window.__dualSubLiveAudio.drain(...)`). */
internal class LiveAudioDrain(
    val sampleRate: Int,
    val samples: ShortArray,
    val state: String,
    val track: Boolean,
)

/**
 * Parses the raw `evaluateJavascript` answer of `window.__dualSubLiveAudio.drain(...)`:
 * `{"state":"running","rate":16000,"track":true,"pcm":"..."}` (pcm may be empty when no new block arrived).
 */
internal fun parseLiveAudioDrain(rawValue: String?): LiveAudioDrain? {
    if (rawValue.isNullOrBlank()) return null
    return try {
        val text = JSONTokener(rawValue).nextValue() as? String ?: return null
        val json = JSONObject(text)
        val rate = json.optInt("rate", 0)
        val state = json.optString("state", "")
        val track = json.optBoolean("track", false)
        val encoded = json.optString("pcm", "")
        val samples =
            if (encoded.isEmpty()) {
                ShortArray(0)
            } else {
                val bytes = Base64.getDecoder().decode(encoded)
                if (bytes.size < 2 || bytes.size % 2 != 0) {
                    ShortArray(0)
                } else {
                    val out = ShortArray(bytes.size / 2)
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    buffer.asShortBuffer().get(out)
                    out
                }
            }
        LiveAudioDrain(rate.coerceAtLeast(0), samples, state, track)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: JSONException) {
        null
    }
}

/** Root-mean-square amplitude of 16-bit PCM [samples] (0..32768), used by [HybridVadDetector]. */
internal fun pcmRms(samples: ShortArray): Double {
    if (samples.isEmpty()) return 0.0
    var sum = 0.0
    for (sample in samples) {
        val value = sample.toDouble()
        sum += value * value
    }
    return sqrt(sum / samples.size)
}

/**
 * Client-side pause detector for Google's Hybrid VAD: after at least [minSpeechMs] of speech, a short
 * low-energy pause of [pauseMs] signals `audioStreamEnd` so `gemini-transcribe-live-1` finalizes the turn
 * right away instead of holding continuous livestreams open for minutes.
 */
internal class HybridVadDetector(
    private val speechRmsThreshold: Double = HYBRID_VAD_SPEECH_RMS,
    private val minSpeechMs: Long = HYBRID_VAD_MIN_SPEECH_MS,
    private val pauseMs: Long = HYBRID_VAD_PAUSE_MS,
) {
    private var speechMs = 0L
    private var silenceMs = 0L

    /** Feeds [samples] at [sampleRate]; returns true once when a short post-speech pause completes. */
    fun observe(
        samples: ShortArray,
        sampleRate: Int,
    ): Boolean {
        if (samples.isEmpty() || sampleRate <= 0) return false
        val durationMs = samples.size * 1_000L / sampleRate
        if (pcmRms(samples) >= speechRmsThreshold) {
            speechMs += durationMs
            silenceMs = 0L
            return false
        }
        if (speechMs < minSpeechMs) {
            silenceMs += durationMs
            if (silenceMs >= pauseMs) speechMs = 0L
            return false
        }
        silenceMs += durationMs
        if (silenceMs >= pauseMs) {
            reset()
            return true
        }
        return false
    }

    fun reset() {
        speechMs = 0L
        silenceMs = 0L
    }
}

private const val HYBRID_VAD_SPEECH_RMS = 320.0
private const val HYBRID_VAD_MIN_SPEECH_MS = 700L
private const val HYBRID_VAD_PAUSE_MS = 450L

/** The page recorder's `runs()` answer (the raw `evaluateJavascript` value): `[[start, end], …]` in seconds. */
internal fun parseLiveAudioRuns(rawValue: String?): List<LiveAudioRun> {
    if (rawValue.isNullOrBlank()) return emptyList()
    return try {
        val text = JSONTokener(rawValue).nextValue() as? String ?: return emptyList()
        val runs = JSONArray(text)
        (0 until runs.length()).mapNotNull { index ->
            val run = runs.optJSONArray(index) ?: return@mapNotNull null
            val start = (run.optDouble(0, Double.NaN) * 1000).takeIf { it.isFinite() }?.toLong() ?: return@mapNotNull null
            val end = (run.optDouble(1, Double.NaN) * 1000).takeIf { it.isFinite() }?.toLong() ?: return@mapNotNull null
            LiveAudioRun(start, end).takeIf { end > start }
        }
    } catch (_: JSONException) {
        emptyList()
    }
}

/**
 * The next piece for the every-few-seconds mode, or null when not enough new sound is held. It
 * continues from [heardUntilMs] inside the newest run; a new run (a seek, an ad, a pause) starts
 * again from the last [minMs] of it, and sound older than [LIVE_AUDIO_MAX_BEHIND_MS] is skipped.
 */
internal fun nextLiveAudioWindow(
    runs: List<LiveAudioRun>,
    heardUntilMs: Long?,
    minMs: Long = LIVE_AUDIO_MIN_CHUNK_MS,
    maxMs: Long = LIVE_AUDIO_MAX_CHUNK_MS,
): LiveAudioWindow? {
    val newest = runs.lastOrNull() ?: return null
    val edge = newest.endMs - LIVE_AUDIO_EDGE_MS
    if (edge <= newest.startMs) return null
    var start = heardUntilMs?.takeIf { it >= newest.startMs && it < edge } ?: maxOf(newest.startMs, edge - minMs)
    if (edge - start > LIVE_AUDIO_MAX_BEHIND_MS) start = edge - minMs
    if (edge - start < minMs) return null
    return LiveAudioWindow(start, minOf(edge, start + maxMs))
}

/**
 * The next piece for the live mode: everything new since [sentUntilMs] in the newest run, or null when
 * nothing is. A new run starts at its newest [restartMs], so the live line never starts far behind.
 */
internal fun nextStreamWindow(
    runs: List<LiveAudioRun>,
    sentUntilMs: Long?,
    restartMs: Long = 1_000L,
): LiveAudioWindow? {
    val newest = runs.lastOrNull() ?: return null
    val edge = newest.endMs - LIVE_AUDIO_EDGE_MS
    val start = sentUntilMs?.takeIf { it >= newest.startMs && it <= edge } ?: maxOf(newest.startMs, edge - restartMs)
    return LiveAudioWindow(start, edge).takeIf { edge > start }
}

/** [samples] at [fromRate] as [toRate], by straight lines between samples (enough for speech). */
internal fun resamplePcm(
    samples: ShortArray,
    fromRate: Int,
    toRate: Int,
): ShortArray {
    if (fromRate == toRate || samples.isEmpty()) return samples.copyOf()
    val size = (samples.size.toLong() * toRate / fromRate).toInt()
    val step = fromRate.toDouble() / toRate
    return ShortArray(size) { index ->
        val position = index * step
        val at = position.toInt().coerceAtMost(samples.size - 1)
        val next = samples[(at + 1).coerceAtMost(samples.size - 1)]
        val fraction = position - at
        (samples[at] + (next - samples[at]) * fraction).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

/** [samples] as little-endian 16-bit bytes, as the live transcription takes them. */
internal fun pcmBytes(samples: ShortArray): ByteArray {
    val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    buffer.asShortBuffer().put(samples)
    return buffer.array()
}

/** A WAV file of 16-bit mono [samples] at [rate]. */
internal fun wavBytes(
    samples: ShortArray,
    rate: Int,
): ByteArray {
    val data = pcmBytes(samples)
    val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray(Charsets.US_ASCII))
    header.putInt(WAV_HEADER_BYTES - 8 + data.size)
    header.put("WAVE".toByteArray(Charsets.US_ASCII))
    header.put("fmt ".toByteArray(Charsets.US_ASCII))
    header.putInt(16)
    header.putShort(1)
    header.putShort(1)
    header.putInt(rate)
    header.putInt(rate * 2)
    header.putShort(2)
    header.putShort(16)
    header.put("data".toByteArray(Charsets.US_ASCII))
    header.putInt(data.size)
    return ByteArrayOutputStream(WAV_HEADER_BYTES + data.size)
        .apply {
            write(header.array())
            write(data)
        }.toByteArray()
}

private const val WAV_HEADER_BYTES = 44

/** True when [samples] has any sound: a silent piece isn't sent. */
internal fun audiblePcm(samples: ShortArray): Boolean = samples.any { it > LINE_AUDIO_SILENT_PEAK || it < -LINE_AUDIO_SILENT_PEAK }

/** The `generateContent` body for one piece of a live stream's sound, a WAV file; the reply has the same shape as AI subtitles'. */
internal fun liveAudioRequestBody(wav: ByteArray): String {
    val line =
        JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("start", JSONObject().put("type", "STRING"))
                    .put("end", JSONObject().put("type", "STRING"))
                    .put("text", JSONObject().put("type", "STRING")),
            ).put("required", JSONArray(listOf("start", "end", "text")))
    val schema =
        JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("language", JSONObject().put("type", "STRING"))
                    .put("lines", JSONObject().put("type", "ARRAY").put("items", line)),
            ).put("required", JSONArray(listOf("language", "lines")))
    val audio =
        JSONObject().put(
            "inline_data",
            JSONObject().put("mime_type", "audio/wav").put("data", Base64.getEncoder().encodeToString(wav)),
        )
    return JSONObject()
        .put(
            "contents",
            JSONArray().put(JSONObject().put("parts", JSONArray().put(audio).put(JSONObject().put("text", LIVE_AUDIO_PROMPT)))),
        ).put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
        .toString()
}

/** Times are asked as text, as for AI subtitles (AiSubtitles.kt). */
internal const val LIVE_AUDIO_PROMPT =
    "This audio is a few seconds of a live stream's sound. Write subtitles for everything spoken or sung in it, " +
        "in the language that is spoken or sung. Do not translate. " +
        "Each line has at most about 12 words and its start and end time as MM:SS.mmm counted from the start of this audio. " +
        "Leave out music without words, sound descriptions and silence; with no speech, answer with no lines. " +
        "language is the spoken language as a BCP-47 code such as es, ja or zh-Hans."
