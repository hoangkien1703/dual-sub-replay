package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * A live stream's sound for Gemini (GitHub build only, owner OK 2026-12-12,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). The page's line recorder (LineAudioScripts.kt)
 * already keeps the last 90 s the page played, stamped with the video's time; these pure helpers pick
 * the next piece to send, cut it where the speaker pauses, and write it as Gemini takes it.
 */

/** A piece is sent once this much new sound is held: Flash-Lite answers in a few seconds, so lines show about 15 s late. */
internal const val LIVE_AUDIO_MIN_CHUNK_MS = 10_000L

/** At most this much goes in one piece. */
internal const val LIVE_AUDIO_MAX_CHUNK_MS = 20_000L

/** Further behind than this (Gemini was slow or the key rested), older sound is skipped so the lines stay near live. */
internal const val LIVE_AUDIO_MAX_BEHIND_MS = 40_000L

/** The newest block may still be arriving; a piece ends this far before it. */
internal const val LIVE_AUDIO_EDGE_MS = 50L

/** A piece is cut at the quietest moment of its last few seconds, so a word isn't split between two pieces. */
internal const val LIVE_AUDIO_QUIET_SEARCH_MS = 3_000L
private const val LIVE_AUDIO_QUIET_WINDOW_MS = 100L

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

/**
 * Where to end a piece of [samples] at [rate]: the middle of its quietest 100 ms in the last
 * [LIVE_AUDIO_QUIET_SEARCH_MS], never before [notBefore]; the whole piece when there's no room to look.
 */
internal fun quietCut(
    samples: ShortArray,
    rate: Int,
    notBefore: Int,
): Int {
    val window = (rate * LIVE_AUDIO_QUIET_WINDOW_MS / 1000).toInt().coerceAtLeast(1)
    val from = maxOf(notBefore, samples.size - (rate * LIVE_AUDIO_QUIET_SEARCH_MS / 1000).toInt(), 0)
    if (samples.size - from < window * 2) return samples.size
    var sum = 0L
    for (index in from until from + window) sum += abs(samples[index].toInt())
    var best = sum
    var bestStart = from
    for (start in from + 1..samples.size - window) {
        sum += abs(samples[start + window - 1].toInt()) - abs(samples[start - 1].toInt())
        if (sum < best) {
            best = sum
            bestStart = start
        }
    }
    return bestStart + window / 2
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
