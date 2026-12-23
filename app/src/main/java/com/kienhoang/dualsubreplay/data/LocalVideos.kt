package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** How many videos Explore's recent list keeps; the oldest one's file permission is given back. */
internal const val MAX_RECENT_LOCAL_VIDEOS = 20

/** A local video opened in Explore: its file, its name, and where the learner stopped. */
internal data class LocalVideo(
    val id: String,
    val uri: String,
    val name: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val openedAtMs: Long = 0L,
)

/** Where the subtitles of a local video came from. */
internal enum class LocalTranscriptSource {
    FILE,
    AI,
}

/**
 * A local video's subtitles: from a subtitle file the learner added, or written by Gemini from its
 * sound. [aiDoneUntilMs] is how far Gemini got; Gemini continues from there on the next tap.
 */
internal data class LocalTranscript(
    val source: LocalTranscriptSource,
    val language: String?,
    val cues: List<RawCaptionCue>,
    val aiDoneUntilMs: Long = 0L,
    val complete: Boolean = true,
)

/**
 * A local video's own id, never a YouTube id: "local-" and the start of the SHA-256 of its address,
 * so saved words and transcripts never mix with a YouTube video's.
 */
internal fun localVideoId(uri: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
    return "local-" + digest.take(LOCAL_ID_BYTES).joinToString("") { "%02x".format(it) }
}

private const val LOCAL_ID_BYTES = 8

/**
 * The recent list with [video] at the top (opened now), keeping [MAX_RECENT_LOCAL_VIDEOS]; the
 * second list holds the videos that fell off, whose file permissions can be given back.
 */
internal fun withOpenedVideo(
    recent: List<LocalVideo>,
    video: LocalVideo,
): Pair<List<LocalVideo>, List<LocalVideo>> {
    val earlier = recent.firstOrNull { it.id == video.id }
    val opened =
        video.copy(
            positionMs = if (video.positionMs > 0) video.positionMs else earlier?.positionMs ?: 0L,
            durationMs = if (video.durationMs > 0) video.durationMs else earlier?.durationMs ?: 0L,
        )
    val all = listOf(opened) + recent.filter { it.id != video.id }
    return all.take(MAX_RECENT_LOCAL_VIDEOS) to all.drop(MAX_RECENT_LOCAL_VIDEOS)
}

/** [recent] with the stopping point of [id] moved to [positionMs] (and its length, once known). */
internal fun withVideoPosition(
    recent: List<LocalVideo>,
    id: String,
    positionMs: Long,
    durationMs: Long,
): List<LocalVideo> =
    recent.map { video ->
        if (video.id != id) {
            video
        } else {
            video.copy(positionMs = positionMs.coerceAtLeast(0), durationMs = if (durationMs > 0) durationMs else video.durationMs)
        }
    }

/** Near the end, the next open starts from the beginning again. */
internal fun resumePosition(video: LocalVideo): Long =
    if (video.durationMs > 0 && video.positionMs >= video.durationMs - RESTART_NEAR_END_MS) 0L else video.positionMs

private const val RESTART_NEAR_END_MS = 5_000L

internal fun encodeLocalVideos(videos: List<LocalVideo>): String =
    JSONObject()
        .put("version", LOCAL_VIDEOS_VERSION)
        .put(
            "videos",
            JSONArray().apply {
                videos.forEach { video ->
                    put(
                        JSONObject()
                            .put("id", video.id)
                            .put("uri", video.uri)
                            .put("name", video.name)
                            .put("position", video.positionMs)
                            .put("duration", video.durationMs)
                            .put("opened", video.openedAtMs),
                    )
                }
            },
        ).toString()

internal fun decodeLocalVideos(text: String): List<LocalVideo> =
    try {
        val root = JSONObject(text)
        if (root.optInt("version") != LOCAL_VIDEOS_VERSION) {
            emptyList()
        } else {
            val videos = root.optJSONArray("videos") ?: JSONArray()
            (0 until videos.length()).mapNotNull { index ->
                val item = videos.optJSONObject(index) ?: return@mapNotNull null
                val uri = item.optString("uri").takeIf { it.startsWith("content://") } ?: return@mapNotNull null
                LocalVideo(
                    id = localVideoId(uri),
                    uri = uri,
                    name = item.optString("name"),
                    positionMs = item.optLong("position").coerceAtLeast(0),
                    durationMs = item.optLong("duration").coerceAtLeast(0),
                    openedAtMs = item.optLong("opened"),
                )
            }
        }
    } catch (_: JSONException) {
        emptyList()
    }

private const val LOCAL_VIDEOS_VERSION = 1

internal fun encodeLocalTranscript(transcript: LocalTranscript): String =
    JSONObject()
        .put("version", LOCAL_TRANSCRIPT_VERSION)
        .put("source", transcript.source.name)
        .put("language", transcript.language.orEmpty())
        .put("aiDoneUntil", transcript.aiDoneUntilMs)
        .put("complete", transcript.complete)
        .put(
            "cues",
            JSONArray().apply {
                transcript.cues.forEach { cue -> put(JSONArray().put(cue.startMs).put(cue.endMs).put(cue.text)) }
            },
        ).toString()

internal fun decodeLocalTranscript(text: String): LocalTranscript? =
    try {
        val root = JSONObject(text)
        val source = LocalTranscriptSource.entries.firstOrNull { it.name == root.optString("source") }
        if (root.optInt("version") != LOCAL_TRANSCRIPT_VERSION || source == null) {
            null
        } else {
            val cues = root.optJSONArray("cues") ?: JSONArray()
            LocalTranscript(
                source = source,
                language = root.optString("language").takeIf(String::isNotBlank),
                cues =
                    (0 until cues.length()).mapNotNull { index ->
                        val cue = cues.optJSONArray(index) ?: return@mapNotNull null
                        RawCaptionCue(cue.optLong(0), cue.optLong(1), cue.optString(2)).takeIf { it.text.isNotBlank() }
                    },
                aiDoneUntilMs = root.optLong("aiDoneUntil"),
                complete = root.optBoolean("complete", true),
            )
        }
    } catch (_: JSONException) {
        null
    }

private const val LOCAL_TRANSCRIPT_VERSION = 1

/** Three-letter language codes subtitle files often carry, as two-letter ones. */
private val THREE_LETTER_LANGUAGES =
    mapOf(
        "eng" to "en",
        "jpn" to "ja",
        "kor" to "ko",
        "chi" to "zh",
        "zho" to "zh",
        "spa" to "es",
        "vie" to "vi",
        "fre" to "fr",
        "fra" to "fr",
        "ger" to "de",
        "deu" to "de",
        "por" to "pt",
        "ita" to "it",
        "rus" to "ru",
        "tha" to "th",
        "ind" to "id",
    )

/**
 * More three-letter codes, read only after a dot or an underscore (`movie.ara.srt`): some are also
 * words or names, as in "Big Ben.srt".
 */
private val DOTTED_LANGUAGES =
    mapOf(
        "ara" to "ar",
        "ben" to "bn",
        "bul" to "bg",
        "ces" to "cs",
        "cze" to "cs",
        "dan" to "da",
        "dut" to "nl",
        "nld" to "nl",
        "ell" to "el",
        "gre" to "el",
        "est" to "et",
        "fas" to "fa",
        "fil" to "tl",
        "tgl" to "tl",
        "fin" to "fi",
        "heb" to "he",
        "hin" to "hi",
        "hrv" to "hr",
        "hun" to "hu",
        "lav" to "lv",
        "lit" to "lt",
        "msa" to "ms",
        "nor" to "no",
        "nob" to "no",
        "pol" to "pl",
        "ron" to "ro",
        "rum" to "ro",
        "slk" to "sk",
        "slo" to "sk",
        "slv" to "sl",
        "srp" to "sr",
        "swa" to "sw",
        "swe" to "sv",
        "tam" to "ta",
        "tel" to "te",
        "tur" to "tr",
        "ukr" to "uk",
        "urd" to "ur",
    )

/**
 * The language a subtitle file's name gives, such as "ja" for `movie.ja.srt`, `movie.jpn.srt` or
 * `movie.zh-Hans.vtt`; null when the name names none the app can translate.
 */
internal fun subtitleFileLanguage(name: String): String? {
    val title = name.substringBeforeLast('.')
    val parts = title.split('.', '_', ' ')
    if (parts.size < 2) return null
    val code = parts.last().trim()
    if (code.isEmpty() || code.length > MAX_LANGUAGE_TAG_LENGTH) return null
    val base = code.substringBefore('-').lowercase()
    val dotted = title.getOrNull(title.length - code.length - 1) != ' '
    val known = THREE_LETTER_LANGUAGES[base] ?: DOTTED_LANGUAGES[base].takeIf { dotted } ?: base.takeIf { it.length == 2 }
    // A region or script, as in zh-Hans, stays; otherwise the two-letter code in lower case.
    val tag = if (known == base && code.contains('-')) code else known
    return tag?.takeIf(TranslationLanguages::isSupported)
}

private const val MAX_LANGUAGE_TAG_LENGTH = 8

/**
 * Explore's recent videos and their subtitles, in the app's own files (not backed up). The video
 * files stay where they are; only their addresses are kept.
 */
internal class LocalVideoStore(
    private val directory: File,
) {
    private val recentFile = File(directory, "recent.json")

    private fun transcriptFile(id: String) = File(File(directory, "transcripts"), "$id.json")

    fun recent(): List<LocalVideo> = read(recentFile)?.let(::decodeLocalVideos).orEmpty()

    fun saveRecent(videos: List<LocalVideo>) = write(recentFile, encodeLocalVideos(videos))

    fun transcript(id: String): LocalTranscript? = read(transcriptFile(id))?.let(::decodeLocalTranscript)

    fun saveTranscript(
        id: String,
        transcript: LocalTranscript,
    ) = write(transcriptFile(id), encodeLocalTranscript(transcript))

    fun deleteTranscript(id: String) {
        transcriptFile(id).delete()
    }

    private fun read(file: File): String? =
        try {
            file.takeIf(File::isFile)?.readText()
        } catch (_: IOException) {
            null
        }

    private fun write(
        file: File,
        text: String,
    ) {
        try {
            file.parentFile?.mkdirs()
            val next = File(file.parentFile, "${file.name}.tmp")
            next.writeText(text)
            if (!next.renameTo(file)) {
                file.writeText(text)
                next.delete()
            }
        } catch (_: IOException) {
            // A full disk only loses the list or the subtitles; the video still plays.
        }
    }
}
