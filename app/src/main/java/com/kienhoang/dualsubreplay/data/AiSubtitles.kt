package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.util.Base64

/** The `trackId` of subtitles Gemini wrote, so the label can say "(AI subtitles)". */
internal const val AI_SUBTITLE_TRACK_ID = "ai"

/**
 * The `trackId` of a song's free synced lyrics from LRCLIB, with no AI in them, saved apart from
 * the AI transcript so the Original language list can switch between the two (owner pick 2026-11-25).
 */
internal const val SONG_LYRICS_TRACK_ID = "lyrics"

/**
 * How much of the video one request covers. Flash-Lite answered a 3-minute part in 6–9 s in the
 * 2026-11-08 test, so a 5-minute part shows its first lines quickly and long videos stay well under
 * the free per-minute token limit.
 */
internal const val AI_SUBTITLE_PART_MS = 5 * 60_000L

/** A line may start this much before its part, or a part-relative time is taken for one. */
private const val PART_EDGE_SLACK_MS = 2_000L

/** A line with no sensible end lasts this long, or until the next line. */
private const val DEFAULT_LINE_MS = 2_000L

/** Two lines overlapping by more than this are the same line, written at the end of one part and the start of the next. */
private const val DUPLICATE_OVERLAP_MS = 1_000L

/** Unknown lengths stop looking forward after this, even if Gemini never says the video ended. */
private const val MAX_UNKNOWN_LENGTH_MS = 12 * 60 * 60_000L

/** What Gemini wrote for one part of a video: the spoken language and the lines, with times in the whole video. */
internal data class AiSubtitlePart(
    val language: String,
    val cues: List<RawCaptionCue>,
)

/** Why Gemini's reply could not be used. */
internal class AiSubtitleReplyException(
    message: String,
    /** Gemini declined to write it (for example a song's lyrics), as opposed to a broken reply. */
    val refused: Boolean = false,
) : IOException(message)

/** The Gemini `generateContent` body for one part: the video's address, the part, and the reply's shape. */
internal fun aiSubtitleRequestBody(
    videoId: String,
    startMs: Long,
    endMs: Long,
): String {
    val video =
        JSONObject()
            .put("file_data", JSONObject().put("file_uri", "https://www.youtube.com/watch?v=$videoId"))
            .put(
                "video_metadata",
                JSONObject()
                    .put("start_offset", "${startMs / 1000}s")
                    .put("end_offset", "${endMs / 1000}s")
                    // Only the sound matters; few frames keep the request small (about 33 tokens a second).
                    .put("fps", 0.2),
            )
    return subtitleRequest(video, AI_SUBTITLE_PROMPT).toString()
}

/** Stands in for the clip's base64 text while the request is built, so org.json never copies megabytes. */
private const val AUDIO_DATA_MARK = "@@DUALSUB_AUDIO@@"

/**
 * The Gemini request for the subtitles of one clip of a local video's sound, sent inline as [wav]
 * (Explore, owner pick 2026-12-19). Times come back counted from the start of the clip.
 */
internal fun aiAudioSubtitleRequestBody(wav: ByteArray): String {
    val audio = JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/wav").put("data", AUDIO_DATA_MARK))
    val body = subtitleRequest(audio, AI_AUDIO_SUBTITLE_PROMPT).toString()
    return body.replace(AUDIO_DATA_MARK, Base64.getEncoder().encodeToString(wav))
}

/** A request for subtitles of [media] with [prompt], answered as JSON lines. */
private fun subtitleRequest(
    media: JSONObject,
    prompt: String,
): JSONObject {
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
    return JSONObject()
        .put(
            "contents",
            JSONArray().put(
                JSONObject().put("parts", JSONArray().put(media).put(JSONObject().put("text", prompt))),
            ),
        ).put(
            "generationConfig",
            JSONObject()
                .put("responseMimeType", "application/json")
                .put("responseSchema", schema)
                .put("mediaResolution", "MEDIA_RESOLUTION_LOW"),
        )
}

/**
 * Times are asked as text: asked for seconds as numbers, gemini-2.5-flash wrote minutes as decimals
 * (2.484 for 2:48.4) in the 2026-11-08 test.
 */
private const val AI_SUBTITLE_PROMPT =
    "Write subtitles for everything spoken or sung in this video, in the language that is spoken or sung. Do not translate. " +
        "Song lyrics count: write each sung line. " +
        "Each line has at most about 12 words and its start and end time as MM:SS.mmm (minutes:seconds.milliseconds) " +
        "counted from the start of the whole video. Leave out music without words, sound descriptions and silence. " +
        "Write the words you hear in that language's own writing system; never copy text shown on screen, " +
        "such as subtitles in another language. " +
        "language is the spoken language as a BCP-47 code such as es, ja or zh-Hans."

private const val AI_AUDIO_SUBTITLE_PROMPT =
    "Write subtitles for everything spoken or sung in this audio clip, in the language that is spoken or sung. " +
        "Do not translate. Song lyrics count: write each sung line. " +
        "Each line has at most about 12 words and its start and end time as MM:SS.mmm (minutes:seconds.milliseconds) " +
        "counted from the start of this clip. Leave out music without words, sound descriptions and silence. " +
        "Write the words you hear in that language's own writing system. " +
        "language is the spoken language as a BCP-47 code such as es, ja or zh-Hans."

/**
 * Reads Gemini's reply for the part from [partStartMs] to [partEndMs]. Times the model counted from
 * the start of the part are moved into the video; empty lines and lines outside the part are left out.
 */
internal fun parseAiSubtitleReply(
    body: String,
    partStartMs: Long,
    partEndMs: Long,
): AiSubtitlePart {
    val root =
        try {
            JSONObject(body)
        } catch (error: JSONException) {
            throw AiSubtitleReplyException("The reply was not JSON: ${error.message}")
        }
    root.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf(String::isNotBlank)?.let {
        throw AiSubtitleReplyException("Gemini blocked the request: $it", refused = true)
    }
    val candidate = root.optJSONArray("candidates")?.optJSONObject(0) ?: throw AiSubtitleReplyException("The reply had no answer.")
    val text = replyText(candidate)
    if (text.isBlank()) {
        val reason = candidate.optString("finishReason")
        throw AiSubtitleReplyException("The reply had no text ($reason).", refused = reason in REFUSAL_REASONS)
    }
    val answer =
        try {
            JSONTokener(stripCodeFence(text)).nextValue()
        } catch (error: JSONException) {
            throw AiSubtitleReplyException("The subtitles were not JSON: ${error.message}")
        }
    val language = (answer as? JSONObject)?.optString("language")?.trim().orEmpty()
    val lines =
        (answer as? JSONObject)?.optJSONArray("lines") ?: answer as? JSONArray ?: throw AiSubtitleReplyException("The reply had no lines.")
    val cues = aiSubtitleCues(lines, partStartMs, partEndMs)
    // Another model is asked, as when Gemini declines a song.
    if (!writtenInLanguage(language, cues)) throw AiSubtitleReplyException("The lines were not written in $language.", refused = true)
    return AiSubtitlePart(language, cues)
}

/** The writing systems of languages that have their own; languages written in Latin letters are left out (nothing to check). */
private fun languageScripts(language: String): Set<Character.UnicodeScript>? =
    when (language.substringBefore('-').substringBefore('_').lowercase()) {
        "zh", "yue" -> setOf(Character.UnicodeScript.HAN)
        "ja" -> setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)
        "ko" -> setOf(Character.UnicodeScript.HANGUL, Character.UnicodeScript.HAN)
        "th" -> setOf(Character.UnicodeScript.THAI)
        "ar", "fa", "ur" -> setOf(Character.UnicodeScript.ARABIC)
        "he", "iw" -> setOf(Character.UnicodeScript.HEBREW)
        "hi", "mr", "ne" -> setOf(Character.UnicodeScript.DEVANAGARI)
        "ru", "uk", "bg", "be", "kk" -> setOf(Character.UnicodeScript.CYRILLIC)
        "el" -> setOf(Character.UnicodeScript.GREEK)
        else -> null
    }

/** Less than this share of a part's letters in its language's own script means the lines are in another language. */
private const val MIN_OWN_SCRIPT_SHARE = 0.1

/**
 * False when Gemini named a language with its own writing system but wrote the lines in other
 * letters. For a Chinese song with Vietnamese subtitles on screen it named zh-Hans and copied the
 * Vietnamese, which then went to Google Translate as Chinese and came back unchanged (Kien,
 * 2026-11-17). English words in a K-pop song are fine; a part almost without its own letters is not.
 */
internal fun writtenInLanguage(
    language: String,
    cues: List<RawCaptionCue>,
): Boolean {
    val scripts = languageScripts(language) ?: return true
    var own = 0
    var letters = 0
    cues.forEach { cue ->
        cue.text.codePoints().filter(Character::isLetter).forEach { codePoint ->
            letters++
            if (Character.UnicodeScript.of(codePoint) in scripts) own++
        }
    }
    return letters == 0 || own >= letters * MIN_OWN_SCRIPT_SHARE
}

private val REFUSAL_REASONS = setOf("SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "OTHER")

/** The answer's text, without thinking parts. */
private fun replyText(candidate: JSONObject): String {
    val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: return ""
    return buildString {
        for (index in 0 until parts.length()) {
            val part = parts.optJSONObject(index) ?: continue
            if (!part.optBoolean("thought")) append(part.optString("text"))
        }
    }
}

private fun stripCodeFence(text: String): String =
    text
        .trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()

/** The lines in [lines] as cues in the video, in time order. */
internal fun aiSubtitleCues(
    lines: JSONArray,
    partStartMs: Long,
    partEndMs: Long,
): List<RawCaptionCue> {
    val raw =
        (0 until lines.length()).mapNotNull { index ->
            val line = lines.optJSONObject(index) ?: return@mapNotNull null
            val start = parseAiSubtitleTime(line.opt("start")) ?: return@mapNotNull null
            val text = line.optString("text").replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) return@mapNotNull null
            Triple(start, parseAiSubtitleTime(line.opt("end")), text)
        }
    if (raw.isEmpty()) return emptyList()
    // A model asked for a part sometimes counts from the part's start (seen 2026-11-08 with Flash-Lite).
    val shift = if (partStartMs > 0 && raw.minOf { it.first } < partStartMs - PART_EDGE_SLACK_MS) partStartMs else 0L
    val inPart =
        raw
            .map { (start, end, text) -> Triple(start + shift, end?.plus(shift), text) }
            .filter { it.first in (partStartMs - PART_EDGE_SLACK_MS)..(partEndMs + PART_EDGE_SLACK_MS) }
            .sortedBy { it.first }
    return inPart.mapIndexed { index, (start, end, text) ->
        val next = inPart.getOrNull(index + 1)?.first
        val fallbackEnd = next?.takeIf { it > start }?.coerceAtMost(start + DEFAULT_LINE_MS) ?: (start + DEFAULT_LINE_MS)
        RawCaptionCue(start.coerceAtLeast(0), end?.takeIf { it > start } ?: fallbackEnd, text)
    }
}

private val TIME_PATTERN = Regex("""^(\d{1,3}(?::\d{1,3}){0,2})(?:[.,](\d{1,6}))?$""")

/**
 * A time Gemini wrote, in milliseconds: `MM:SS.mmm`, `HH:MM:SS.mmm`, `MM:SS:mmm` (seen with
 * gemini-2.5-flash), or seconds as a number or text. Null when it is none of these.
 */
internal fun parseAiSubtitleTime(raw: Any?): Long? {
    if (raw is Number) return (raw.toDouble() * 1000).takeIf { it.isFinite() && it >= 0 }?.toLong()
    val text = (raw as? String)?.trim() ?: return null
    val match = TIME_PATTERN.matchEntire(text) ?: return null
    var groups = match.groupValues[1].split(':')
    var fraction = match.groupValues[2]
    if (groups.size == 3 && fraction.isEmpty() && groups[2].length == 3) {
        fraction = groups[2]
        groups = groups.take(2)
    }
    if (groups.drop(1).any { it.toInt() >= 60 }) return null
    val seconds = groups.fold(0L) { total, part -> total * 60 + part.toLong() }
    val millis = if (fraction.isEmpty()) 0L else (fraction + "00").take(3).toLong()
    return seconds * 1000 + millis
}

/** The part of the video [positionMs] falls in: requests start there, so the playing part comes first. */
internal fun aiSubtitlePartStart(positionMs: Long): Long = (positionMs.coerceAtLeast(0) / AI_SUBTITLE_PART_MS) * AI_SUBTITLE_PART_MS

/**
 * The next part to ask for: from [firstStartMs] forward to [endMs] (unknown while null), then from
 * the beginning up to [firstStartMs]; null when every part is [done].
 */
internal fun nextAiSubtitlePart(
    firstStartMs: Long,
    done: Set<Long>,
    endMs: Long?,
): Long? {
    var start = firstStartMs
    while (start < (endMs ?: (firstStartMs + MAX_UNKNOWN_LENGTH_MS))) {
        if (start !in done) return start
        start += AI_SUBTITLE_PART_MS
    }
    start = 0L
    while (start < firstStartMs && (endMs == null || start < endMs)) {
        if (start !in done) return start
        start += AI_SUBTITLE_PART_MS
    }
    return null
}

/**
 * Subtitles Gemini wrote for one video, part by part. [endMs] is where the video ends once known,
 * and [complete] says every part is in. [youtubeTracks] are YouTube's own caption tracks of the
 * video when it had some (an AI transcript picked over auto-generated captions), so the Original
 * language list still offers them while the AI transcript shows.
 */
internal data class AiSubtitleTrack(
    val videoId: String,
    val language: String,
    val parts: Map<Long, List<RawCaptionCue>>,
    val endMs: Long? = null,
    val complete: Boolean = false,
    val youtubeTracks: List<CaptionLanguage> = emptyList(),
    /** The lines are a song's synced lyrics from LRCLIB, not written by Gemini. */
    val lyrics: Boolean = false,
    /** A compilation's songs that have synced lyrics; Gemini's parts fill only the rest. */
    val lyricChapters: List<LyricChapter> = emptyList(),
) {
    /**
     * Every part's lines in time order, without a line written twice where two parts meet. In a
     * compilation, the songs with synced lyrics keep them and Gemini's lines there are left out.
     */
    fun cues(): List<RawCaptionCue> {
        val kept = ArrayList<RawCaptionCue>()
        val gemini = parts.values.flatten().filter { cue -> lyricChapters.none { cue.startMs >= it.startMs && cue.startMs < it.endMs } }
        for (cue in (gemini + lyricChapters.flatMap { it.cues }).sortedBy { it.startMs }) {
            val previous = kept.lastOrNull()
            if (previous != null && cue.startMs < previous.endMs - DUPLICATE_OVERLAP_MS) continue
            kept += cue
        }
        return kept
    }

    /**
     * Gemini's parts that need no asking, because the songs with synced lyrics cover them whole.
     * Only known once [endMs] is.
     */
    fun coveredParts(): Set<Long> {
        val end = endMs ?: return emptySet()
        if (lyricChapters.isEmpty()) return emptySet()
        return (0 until end step AI_SUBTITLE_PART_MS)
            .filter { start -> covered(start, minOf(start + AI_SUBTITLE_PART_MS, end)) }
            .toSet()
    }

    private fun covered(
        from: Long,
        to: Long,
    ): Boolean {
        var at = from
        for (chapter in lyricChapters.sortedBy { it.startMs }) {
            if (chapter.startMs > at) break
            if (chapter.endMs > at) at = chapter.endMs
            if (at >= to) return true
        }
        return at >= to
    }

    /** A compilation with lyrics for some songs only: some of Gemini's parts are neither covered nor written. */
    fun hasGaps(): Boolean {
        val end = endMs ?: return false
        if (lyricChapters.isEmpty()) return false
        return nextAiSubtitlePart(0L, parts.keys + coveredParts(), end) != null
    }

    fun withPart(
        startMs: Long,
        part: AiSubtitlePart,
    ): AiSubtitleTrack = copy(language = language.ifBlank { part.language }, parts = parts + (startMs to part.cues))

    /**
     * Free synced lyrics only: a song's, or a compilation's songs with no Gemini part. Such a track
     * saved with the AI transcripts by v1.9.19 counts as the song lyrics.
     */
    fun freeLyricsOnly(): Boolean = lyrics || (lyricChapters.isNotEmpty() && parts.isEmpty() && complete)

    /** As [trackId]: the AI transcript (labelled AI even when part of it is lyrics), or [SONG_LYRICS_TRACK_ID]. */
    fun asCaptionTrack(
        languageCode: String,
        trackId: String = AI_SUBTITLE_TRACK_ID,
    ): CaptionTrackResult =
        CaptionTrackResult(
            languageCode = languageCode,
            // Not YouTube's generated captions: the page has no live captions or word timing to read for it.
            isGenerated = false,
            cues = cues(),
            availableLanguages = youtubeTracks,
            trackId = trackId,
            lyrics = trackId == SONG_LYRICS_TRACK_ID,
        )
}

/**
 * A video's saved AI transcript and its free song lyrics, kept in two stores so the Original
 * language list can switch between them (owner pick 2026-11-25).
 */
internal class SavedTranscripts(
    private val ai: AiSubtitleStore,
    private val songLyrics: AiSubtitleStore,
) {
    /** Gemini's lines, with any songs' lyrics among them. */
    fun aiTranscript(videoId: String): AiSubtitleTrack? = ai.read(videoId)?.takeIf { !it.freeLyricsOnly() && it.cues().isNotEmpty() }

    /** The free song lyrics; ones v1.9.19 saved with the AI transcripts move over. */
    fun songLyrics(videoId: String): AiSubtitleTrack? =
        songLyrics.read(videoId)?.takeIf { it.cues().isNotEmpty() }
            ?: ai
                .read(videoId)
                ?.takeIf { it.freeLyricsOnly() && it.cues().isNotEmpty() }
                ?.also(songLyrics::write)

    /**
     * The track to show for [picked] ([AI_SUBTITLE_TRACK_ID], [SONG_LYRICS_TRACK_ID], or null for
     * Auto, which takes the AI transcript and then the lyrics), with its `trackId`; null when it is
     * not saved or one of YouTube's tracks was picked.
     */
    fun forPick(
        videoId: String,
        picked: String?,
    ): Pair<String, AiSubtitleTrack>? {
        val aiTrack = { aiTranscript(videoId)?.let { AI_SUBTITLE_TRACK_ID to it } }
        val lyricsTrack = { songLyrics(videoId)?.let { SONG_LYRICS_TRACK_ID to it } }
        return when (picked) {
            AI_SUBTITLE_TRACK_ID -> aiTrack()
            SONG_LYRICS_TRACK_ID -> lyricsTrack()
            null -> aiTrack() ?: lyricsTrack()
            else -> null
        }
    }
}

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * Videos whose transcripts stay saved (owner pick 2026-11-17: 600, up from 30). Each is about
 * 5–20 KB, so about 3–12 MB at most, in the cache folder that Android's Clear cache empties.
 */
internal const val AI_SUBTITLE_STORE_ENTRIES = 600

/**
 * Made subtitles, one JSON file per video in the cache folder, so a video opened again asks Gemini
 * nothing. Keeps the [maxEntries] most recently used; disk errors only mean the video is made again.
 */
internal class AiSubtitleStore(
    private val directory: File,
    private val maxEntries: Int = AI_SUBTITLE_STORE_ENTRIES,
) {
    @Synchronized
    fun read(videoId: String): AiSubtitleTrack? {
        if (!VIDEO_ID.matches(videoId)) return null
        val file = File(directory, "$videoId.json")
        if (!file.isFile) return null
        return try {
            decodeAiSubtitleTrack(file.readText(Charsets.UTF_8))?.takeIf { it.videoId == videoId }?.also {
                file.setLastModified(System.currentTimeMillis())
            } ?: run {
                file.delete()
                null
            }
        } catch (_: IOException) {
            null
        }
    }

    @Synchronized
    fun write(track: AiSubtitleTrack) {
        if (!VIDEO_ID.matches(track.videoId)) return
        try {
            directory.mkdirs()
            val file = File(directory, "${track.videoId}.json")
            val temporary = File(directory, "${track.videoId}.json.tmp")
            temporary.writeText(encodeAiSubtitleTrack(track), Charsets.UTF_8)
            if (!temporary.renameTo(file)) {
                file.delete()
                temporary.renameTo(file)
            }
            prune()
        } catch (_: IOException) {
            // The subtitles still show; only reopening the video makes them again.
        }
    }

    private fun prune() {
        val files = directory.listFiles { file -> file.name.endsWith(".json") }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(maxEntries).forEach(File::delete)
    }
}

private const val STORE_VERSION = 1

internal fun encodeAiSubtitleTrack(track: AiSubtitleTrack): String {
    val parts = JSONArray()
    track.parts.toSortedMap().forEach { (start, cues) ->
        val lines = JSONArray()
        cues.forEach { lines.put(JSONArray().put(it.startMs).put(it.endMs).put(it.text)) }
        parts.put(JSONObject().put("start", start).put("cues", lines))
    }
    val youtube = JSONArray()
    track.youtubeTracks.forEach {
        youtube.put(
            JSONObject()
                .put("code", it.code)
                .put("name", it.name)
                .put("trackId", it.trackId)
                .put("generated", it.generated),
        )
    }
    return JSONObject()
        .put("version", STORE_VERSION)
        .put("videoId", track.videoId)
        .put("language", track.language)
        .put("endMs", track.endMs ?: JSONObject.NULL)
        .put("complete", track.complete)
        .put("parts", parts)
        .put("youtubeTracks", youtube)
        .put("lyrics", track.lyrics)
        .put("lyricChapters", encodeLyricChapters(track.lyricChapters))
        .put("scriptChecked", true)
        .toString()
}

private fun encodeLyricChapters(chapters: List<LyricChapter>): JSONArray {
    val array = JSONArray()
    chapters.forEach { chapter ->
        val lines = JSONArray()
        chapter.cues.forEach { lines.put(JSONArray().put(it.startMs).put(it.endMs).put(it.text)) }
        array.put(
            JSONObject()
                .put("start", chapter.startMs)
                .put("end", chapter.endMs)
                .put("cues", lines),
        )
    }
    return array
}

/** A compilation's songs with synced lyrics; older files have none. */
private fun decodeLyricChapters(array: JSONArray?): List<LyricChapter> =
    (0 until (array?.length() ?: 0)).mapNotNull { index ->
        val chapter = array?.optJSONObject(index) ?: return@mapNotNull null
        val lines = chapter.optJSONArray("cues") ?: return@mapNotNull null
        LyricChapter(
            chapter.getLong("start"),
            chapter.getLong("end"),
            (0 until lines.length()).map { line ->
                val cue = lines.getJSONArray(line)
                RawCaptionCue(cue.getLong(0), cue.getLong(1), cue.getString(2))
            },
        )
    }

/** YouTube's tracks saved beside an AI transcript; files from before 2026-11-17 have none. */
private fun decodeYouTubeTracks(array: JSONArray?): List<CaptionLanguage> =
    (0 until (array?.length() ?: 0)).mapNotNull { index ->
        val item = array?.optJSONObject(index) ?: return@mapNotNull null
        val code = item.optString("code").takeIf(String::isNotBlank) ?: return@mapNotNull null
        CaptionLanguage(code, item.optString("name").ifBlank { code }, item.optString("trackId"), item.optBoolean("generated"))
    }

/** Null for a file of another version or a broken one. */
internal fun decodeAiSubtitleTrack(text: String): AiSubtitleTrack? =
    try {
        val root = JSONObject(text)
        if (root.getInt("version") != STORE_VERSION) {
            null
        } else {
            val parts = root.getJSONArray("parts")
            val language = root.optString("language")
            val lyrics = root.optBoolean("lyrics")
            val decoded =
                (0 until parts.length()).associate { index ->
                    val part = parts.getJSONObject(index)
                    val lines = part.getJSONArray("cues")
                    part.getLong("start") to
                        (0 until lines.length()).map { line ->
                            val cue = lines.getJSONArray(line)
                            RawCaptionCue(cue.getLong(0), cue.getLong(1), cue.getString(2))
                        }
                }
            // Parts saved before Gemini's lines were checked ([writtenInLanguage]) are written again when asked.
            val checked = lyrics || root.optBoolean("scriptChecked")
            val kept = if (checked) decoded else decoded.filterValues { writtenInLanguage(language, it) }
            AiSubtitleTrack(
                videoId = root.getString("videoId"),
                language = language,
                parts = kept,
                endMs = if (root.isNull("endMs")) null else root.getLong("endMs"),
                complete = root.optBoolean("complete") && kept.size == decoded.size,
                youtubeTracks = decodeYouTubeTracks(root.optJSONArray("youtubeTracks")),
                lyrics = lyrics,
                lyricChapters = decodeLyricChapters(root.optJSONArray("lyricChapters")),
            )
        }
    } catch (_: JSONException) {
        null
    }
