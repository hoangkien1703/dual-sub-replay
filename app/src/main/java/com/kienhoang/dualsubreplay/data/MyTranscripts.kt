package com.kienhoang.dualsubreplay.data

import java.io.File
import java.io.IOException

/**
 * The `trackId` of a transcript the learner added to one video themselves (owner request 2026-12-18,
 * docs/specs/2026-12-18-my-transcripts.md): lyrics or a transcript pasted or picked from a file.
 */
internal const val MY_TRANSCRIPT_TRACK_ID = "mine"

/** A pasted or picked transcript longer than this is cut here (about 250 pages of lyrics). */
internal const val MAX_MY_TRANSCRIPT_CHARS = 512 * 1024

/** At most this many lines are kept, so one video's transcript stays small on disk and in memory. */
internal const val MAX_MY_TRANSCRIPT_LINES = 5_000

/** A plain line with no times lasts at least this long when the lines are spread over the video. */
private const val PLAIN_LINE_MIN_MS = 1_200L

/** A plain line with no times lasts this long when the video's length is not known. */
private const val PLAIN_LINE_UNKNOWN_LENGTH_MS = 4_000L

/** A subtitle file's line with no sensible end lasts this long. */
private const val SUBTITLE_LINE_FALLBACK_MS = 3_000L

/** How the learner's text was read. */
internal enum class MyTranscriptFormat {
    /** `[01:02.50] a line`, as lyrics apps and LRCLIB write them. */
    LRC,

    /** SRT or WebVTT subtitles: `00:01:02,500 --> 00:01:05,000`. */
    SUBTITLES,

    /** Lines with no times, spread over the video by their length. */
    PLAIN,
}

/** What the learner's text gave: its lines with times, and how they were read. */
internal data class MyTranscriptText(
    val format: MyTranscriptFormat,
    val cues: List<RawCaptionCue>,
)

private val SUBTITLE_TIME_LINE =
    Regex("""^\s*((?:\d{1,2}:)?\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)\s*-->\s*((?:\d{1,2}:)?\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)""")
private val LRC_LINE_TIME = Regex("""\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]""")

/** Style and position codes many SRT files carry in the text, such as `{\an8}` for "show at the top". */
internal val SUBTITLE_STYLE_CODE = Regex("""\{\\[^}\n]{1,200}\}""")
private val MARKUP_TAG = Regex("""<[^>\n]{1,80}>""")
private val SPACES = Regex("""\s+""")

/**
 * Reads what the learner pasted or picked for one video. Subtitle files (SRT or WebVTT) and LRC
 * lyrics keep their own times. Plain lines get times by spreading them over [durationMs] in
 * proportion to their length, so a long line stays up longer; without a known length each line lasts
 * 4 s. Null when nothing readable is left.
 */
internal fun parseMyTranscript(
    text: String,
    durationMs: Long?,
): MyTranscriptText? {
    val clean =
        text
            .take(MAX_MY_TRANSCRIPT_CHARS)
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
    val lines = clean.lines()
    val parsed =
        when {
            lines.any { SUBTITLE_TIME_LINE.containsMatchIn(it) } -> MyTranscriptText(MyTranscriptFormat.SUBTITLES, parseSubtitleFile(lines))
            lines.any { LRC_LINE_TIME.containsMatchIn(it) } -> MyTranscriptText(MyTranscriptFormat.LRC, parseLrc(clean))
            else -> MyTranscriptText(MyTranscriptFormat.PLAIN, spreadPlainLines(lines, durationMs))
        }
    val cues = parsed.cues.filter { it.text.isNotBlank() }.take(MAX_MY_TRANSCRIPT_LINES)
    return if (cues.isEmpty()) null else parsed.copy(cues = cues)
}

/** SRT and WebVTT alike: a time line, then the text lines until a blank line. Numbers, notes and styles are skipped. */
private fun parseSubtitleFile(lines: List<String>): List<RawCaptionCue> {
    val cues = ArrayList<RawCaptionCue>()
    var index = 0
    while (index < lines.size) {
        val match = SUBTITLE_TIME_LINE.find(lines[index])
        index++
        if (match == null) continue
        val start = subtitleTimeMs(match.groupValues[1]) ?: continue
        val end = subtitleTimeMs(match.groupValues[2])
        val words = StringBuilder()
        while (index < lines.size && lines[index].isNotBlank() && !SUBTITLE_TIME_LINE.containsMatchIn(lines[index])) {
            if (words.isNotEmpty()) words.append(' ')
            words.append(lines[index])
            index++
        }
        val text =
            words
                .toString()
                .replace(SUBTITLE_STYLE_CODE, "")
                .replace(MARKUP_TAG, "")
                .replace(SPACES, " ")
                .trim()
        if (text.isEmpty()) continue
        val safeEnd = end?.takeIf { it > start } ?: (start + SUBTITLE_LINE_FALLBACK_MS)
        cues += RawCaptionCue(start, safeEnd, text)
    }
    return cues.sortedBy { it.startMs }
}

/** `01:02:03,500`, `02:03.5` or `1:02:03`, in milliseconds. */
internal fun subtitleTimeMs(time: String): Long? {
    val separator = time.indexOfFirst { it == ',' || it == '.' }
    val main = if (separator < 0) time else time.substring(0, separator)
    val fraction = if (separator < 0) "" else time.substring(separator + 1)
    val parts = main.split(':').map { it.toLongOrNull() ?: return null }
    val seconds =
        when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3_600 + parts[1] * 60 + parts[2]
            else -> return null
        }
    val millis = if (fraction.isEmpty()) 0L else (fraction + "00").take(3).toLongOrNull() ?: 0L
    return seconds * 1_000 + millis
}

/**
 * Lines with no times, one after another over the whole video: each gets a share of [durationMs] by
 * its length (plus a small part for every line, so a short "Oh" still shows), at least 1.2 s.
 */
private fun spreadPlainLines(
    lines: List<String>,
    durationMs: Long?,
): List<RawCaptionCue> {
    val texts = lines.map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }.take(MAX_MY_TRANSCRIPT_LINES)
    if (texts.isEmpty()) return emptyList()
    if (durationMs == null || durationMs <= 0) {
        return texts.mapIndexed { index, text ->
            val start = index * PLAIN_LINE_UNKNOWN_LENGTH_MS
            RawCaptionCue(start, start + PLAIN_LINE_UNKNOWN_LENGTH_MS, text)
        }
    }
    val weights = texts.map { it.length + 8 }
    val total = weights.sum().toDouble()
    var start = 0L
    return texts.mapIndexed { index, text ->
        val share = (durationMs * weights[index] / total).toLong().coerceAtLeast(PLAIN_LINE_MIN_MS)
        val end = if (index == texts.lastIndex) maxOf(durationMs, start + PLAIN_LINE_MIN_MS) else start + share
        RawCaptionCue(start, end, text).also { start = end }
    }
}

/**
 * The learner's own transcripts, one per video, in the app's files folder (not the cache, which
 * Android's Clear cache empties): the lines as a saved track, and the text as they wrote it, so
 * editing shows their own words again. Disk errors only mean the transcript is not kept.
 */
internal class MyTranscriptStore(
    private val directory: File,
) {
    private val tracks = AiSubtitleStore(directory, maxEntries = MAX_MY_TRANSCRIPT_VIDEOS)

    /** The saved lines, moved by the learner's timing shift ([shiftMs]). */
    fun read(videoId: String): AiSubtitleTrack? {
        val track = tracks.read(videoId)?.takeIf { it.cues().isNotEmpty() } ?: return null
        return shiftedTrack(track, shiftMs(videoId))
    }

    /** How much later (or, below zero, earlier) the lines show than their saved times. */
    @Synchronized
    fun shiftMs(videoId: String): Long {
        if (!isYouTubeVideoId(videoId)) return 0
        return try {
            val file = File(directory, "$videoId.shift")
            if (!file.isFile) return 0
            clampMyTranscriptShift(file.readText().trim().toLongOrNull() ?: 0)
        } catch (_: IOException) {
            0
        }
    }

    @Synchronized
    fun setShift(
        videoId: String,
        shiftMs: Long,
    ) {
        if (!isYouTubeVideoId(videoId)) return
        val file = File(directory, "$videoId.shift")
        try {
            val clamped = clampMyTranscriptShift(shiftMs)
            if (clamped == 0L) file.delete() else file.writeText(clamped.toString())
        } catch (_: IOException) {
            // Not kept: the lines show at their saved times.
        }
    }

    fun has(videoId: String): Boolean = isYouTubeVideoId(videoId) && File(directory, "$videoId.json").isFile

    /** The text the learner saved for [videoId], or null. */
    @Synchronized
    fun text(videoId: String): String? {
        if (!isYouTubeVideoId(videoId)) return null
        return try {
            File(directory, "$videoId.txt").takeIf { it.isFile }?.readText(Charsets.UTF_8)
        } catch (_: IOException) {
            null
        }
    }

    @Synchronized
    fun write(
        track: AiSubtitleTrack,
        text: String,
    ) {
        if (!isYouTubeVideoId(track.videoId)) return
        try {
            directory.mkdirs()
            File(directory, "${track.videoId}.txt").writeText(text.take(MAX_MY_TRANSCRIPT_CHARS), Charsets.UTF_8)
        } catch (_: IOException) {
            // The lines are still saved below; editing shows them empty.
        }
        tracks.write(track)
        // New lines start from their own times; a shift was for the lines it was set on.
        File(directory, "${track.videoId}.shift").delete()
    }

    @Synchronized
    fun remove(videoId: String) {
        if (!isYouTubeVideoId(videoId)) return
        File(directory, "$videoId.json").delete()
        File(directory, "$videoId.txt").delete()
        File(directory, "$videoId.shift").delete()
    }
}

/** Transcripts kept before the least recently used ones go (each is a few KB). */
internal const val MAX_MY_TRANSCRIPT_VIDEOS = 5_000

private val YOUTUBE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** A YouTube video's id, which My transcript is for (Bilibili videos have none of these). */
internal fun isYouTubeVideoId(videoId: String?): Boolean = videoId != null && YOUTUBE_VIDEO_ID.matches(videoId)

/** The timing shift goes no further than this either way, as in video players' subtitle delay. */
internal const val MAX_MY_TRANSCRIPT_SHIFT_MS = 60_000L

internal fun clampMyTranscriptShift(shiftMs: Long): Long = shiftMs.coerceIn(-MAX_MY_TRANSCRIPT_SHIFT_MS, MAX_MY_TRANSCRIPT_SHIFT_MS)

/** [track]'s lines [shiftMs] later (earlier below zero); a line moved before the start begins at 0. */
internal fun shiftedTrack(
    track: AiSubtitleTrack,
    shiftMs: Long,
): AiSubtitleTrack {
    if (shiftMs == 0L) return track
    val parts =
        track.parts.mapValues { (_, cues) ->
            cues.mapNotNull { cue ->
                val end = cue.endMs + shiftMs
                if (end <= 0) null else cue.copy(startMs = (cue.startMs + shiftMs).coerceAtLeast(0), endMs = end, words = emptyList())
            }
        }
    return track.copy(parts = parts, endMs = track.endMs?.let { (it + shiftMs).coerceAtLeast(0) })
}

/** The lines the learner taps through in Sync by tapping: every line of their text, in order. */
internal fun myTranscriptLines(text: String): List<String> = parseMyTranscript(text, null)?.cues?.map { it.text }.orEmpty()

/**
 * Sync by tapping's result as LRC: each tapped line at the time it was tapped. Lines left untapped
 * share the rest of the video after the last tap ([durationMs]), so stopping early still keeps them.
 */
internal fun tappedTranscriptLrc(
    lines: List<String>,
    tapsMs: List<Long>,
    durationMs: Long?,
): String {
    val taps = tapsMs.take(lines.size)
    val untapped = lines.drop(taps.size)
    val afterLast = taps.lastOrNull()?.let { it + PLAIN_LINE_MIN_MS } ?: 0L
    val rest =
        if (untapped.isEmpty()) {
            emptyList()
        } else {
            val remaining = durationMs?.let { it - afterLast }?.takeIf { it > 0 }
            spreadPlainLines(untapped, remaining).map { it.startMs + afterLast }
        }
    return (lines.zip(taps + rest)).joinToString("\n") { (line, time) -> "${lrcTime(time)} $line" }
}

/** `[01:02.50]` for 62.5 s, as LRC writes a line's time. */
internal fun lrcTime(timeMs: Long): String {
    val safe = timeMs.coerceAtLeast(0)
    val minutes = safe / 60_000
    val seconds = (safe / 1_000) % 60
    val hundredths = (safe % 1_000) / 10
    return "[%02d:%02d.%02d]".format(java.util.Locale.ROOT, minutes, seconds, hundredths)
}

/**
 * Where the video is now: the page reports its time about once a second, so a tap between two
 * reports adds the time since the last one (at the playing speed) unless the video is paused.
 */
internal fun estimatedPositionMs(
    positionMs: Long,
    paused: Boolean,
    playbackRate: Float,
    reportedAtMs: Long,
    nowMs: Long,
): Long {
    if (paused) return positionMs
    val elapsed = (nowMs - reportedAtMs).coerceIn(0, 2_000)
    return positionMs + (elapsed * playbackRate.coerceIn(0.25f, 4f)).toLong()
}
