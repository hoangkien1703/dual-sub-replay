package com.kienhoang.dualsubreplay.playback

import android.content.Context
import android.content.SharedPreferences
import com.kienhoang.dualsubreplay.data.YouTubeUrlParser
import com.kienhoang.dualsubreplay.ui.browseVideoSelection
import org.json.JSONArray
import org.json.JSONObject

// Owner request 2026-11-30 (spec docs/specs/2026-11-30-resume-where-you-left.md): a video reopened
// after leaving the app started earlier than where it was left. The app now keeps each video's time
// itself, like NewPipe's watch history, instead of trusting YouTube's own resume time, which its
// servers only learn every 10 to 40 seconds.

internal const val VIDEO_POSITIONS_PREFERENCES = "video_positions"
private const val VIDEO_POSITIONS_KEY = "positions"

/** Only this many videos are remembered; the oldest are forgotten first. */
internal const val MAX_REMEMBERED_VIDEOS = 1_000

/** While a video plays, its time is saved again once it moved this far (pausing saves at once). */
internal const val VIDEO_POSITION_SAVE_STEP_MS = 5_000L

/** Shorter videos (YouTube Shorts) start over, as YouTube's own app does. */
internal const val MIN_REMEMBERED_DURATION_MS = 60_000L

/** A video left this close to its end counts as watched, so it starts over next time. */
internal const val VIDEO_WATCHED_END_MS = 15_000L

/** A saved time earlier than this is not worth jumping to. */
internal const val MIN_RESUME_POSITION_MS = 5_000L

/** The saved time must be this much later than where the page started before the video jumps. */
internal const val RESUME_JUMP_MIN_MS = 3_000L

/** Just after the jump the page may still report the old time, which must not be saved. */
internal const val RESUME_JUMP_SETTLE_MS = 2_000L

/** After this long without the video's length (a live stream, a stuck page), the check gives up. */
internal const val RESUME_CHECK_TIMEOUT_MS = 20_000L

internal data class SavedVideoPosition(
    val positionMs: Long,
    val savedAtMs: Long,
)

/** Where each video was left. */
internal interface VideoPositionMemory {
    fun positionOf(videoId: String): Long?

    fun remember(
        videoId: String,
        positionMs: Long,
        nowMs: Long,
    )

    fun forget(videoId: String)
}

/** The [MAX_REMEMBERED_VIDEOS] most recently saved videos, newest last. */
internal fun trimVideoPositions(positions: Map<String, SavedVideoPosition>): Map<String, SavedVideoPosition> =
    positions.entries
        .sortedBy { it.value.savedAtMs }
        .takeLast(MAX_REMEMBERED_VIDEOS)
        .associate { it.key to it.value }

internal fun encodeVideoPositions(positions: Map<String, SavedVideoPosition>): String =
    JSONArray()
        .apply {
            positions.forEach { (videoId, saved) ->
                put(JSONArray().put(videoId).put(saved.positionMs).put(saved.savedAtMs))
            }
        }.toString()

/** Saved positions, or none when nothing was saved yet or the text can't be read. */
internal fun decodeVideoPositions(stored: String?): Map<String, SavedVideoPosition> {
    if (stored.isNullOrBlank()) return emptyMap()
    val array = runCatching { JSONArray(stored) }.getOrNull() ?: return emptyMap()
    val positions = LinkedHashMap<String, SavedVideoPosition>()
    for (index in 0 until array.length()) {
        val item = array.optJSONArray(index) ?: continue
        val videoId = item.optString(0).takeIf { it.isNotBlank() && it.length <= MAX_VIDEO_KEY_LENGTH } ?: continue
        val positionMs = item.optLong(1, -1L).takeIf { it >= 0 } ?: continue
        positions[videoId] = SavedVideoPosition(positionMs, item.optLong(2, 0L))
    }
    return trimVideoPositions(positions)
}

private const val MAX_VIDEO_KEY_LENGTH = 64

/**
 * Kept in its own small file, so saving every few seconds never rewrites the app's settings file.
 * Only the main thread uses it.
 */
internal class VideoPositionStore(
    private val preferences: SharedPreferences,
) : VideoPositionMemory {
    private var positions: Map<String, SavedVideoPosition> =
        decodeVideoPositions(preferences.getString(VIDEO_POSITIONS_KEY, null))

    override fun positionOf(videoId: String): Long? = positions[videoId]?.positionMs

    override fun remember(
        videoId: String,
        positionMs: Long,
        nowMs: Long,
    ) {
        if (positions[videoId]?.positionMs == positionMs) return
        // Newest last: the map keeps insertion order, so the oldest video is the first one dropped.
        val next = LinkedHashMap(positions)
        next.remove(videoId)
        next[videoId] = SavedVideoPosition(positionMs, nowMs)
        while (next.size > MAX_REMEMBERED_VIDEOS) next.remove(next.keys.first())
        write(next)
    }

    override fun forget(videoId: String) {
        if (videoId in positions) write(positions - videoId)
    }

    private fun write(next: Map<String, SavedVideoPosition>) {
        positions = next
        preferences.edit().putString(VIDEO_POSITIONS_KEY, encodeVideoPositions(next)).apply()
    }

    companion object {
        @Volatile private var instance: VideoPositionStore? = null

        fun get(context: Context): VideoPositionStore =
            instance ?: synchronized(this) {
                instance ?: VideoPositionStore(
                    context.applicationContext.getSharedPreferences(VIDEO_POSITIONS_PREFERENCES, Context.MODE_PRIVATE),
                ).also { instance = it }
            }
    }
}

/**
 * The time to jump to when a video starts at [startMs] and was left at [savedMs]; null to leave it.
 * A later start than the saved one (watched further on another device) is kept.
 */
internal fun resumeTargetMs(
    savedMs: Long?,
    startMs: Long,
    durationMs: Long,
): Long? {
    if (savedMs == null || savedMs < MIN_RESUME_POSITION_MS) return null
    if (durationMs < MIN_REMEMBERED_DURATION_MS || savedMs >= durationMs - VIDEO_WATCHED_END_MS) return null
    return savedMs.takeIf { it > startMs + RESUME_JUMP_MIN_MS }
}

/** Whether a video's time is worth keeping: a normal video with a known length, not an ad. */
private fun WebVideoPlayback.rememberable(): Boolean = !ad && (durationMs ?: 0L) >= MIN_REMEMBERED_DURATION_MS

/**
 * Follows the page's one video: saves where it is, and once per video load jumps to the saved time
 * when the page started it earlier (a stale `t=` in a tab's address, or YouTube's late resume time).
 * A load the app asked for with its own start time (a shared link, a tab reopened at its saved
 * time) is left where it starts.
 */
internal class VideoResumeKeeper(
    private val memory: VideoPositionMemory,
) {
    private var videoId: String? = null
    private var pageId = 0L

    /** The page that was shown when the app asked for a new load; it answers until the new page is there. */
    private var leavingPageId = 0L
    private var checking = false
    private var checkSinceMs = 0L
    private var explicitStartVideoId: String? = null
    private var last: WebVideoPlayback? = null
    private var savedPositionMs: Long? = null
    private var savedPaused: Boolean? = null
    private var holdSavesUntilMs = 0L

    /** The app loads [url] in the page: its video is checked again, unless the address names a start time. */
    fun expectLoad(url: String) {
        leavePage()
        val loadedVideo = browseVideoSelection(url)?.videoId
        explicitStartVideoId = loadedVideo?.takeIf { YouTubeUrlParser.extractStartSeconds(url) != null }
    }

    /** The app loads the shown page again by itself: its video goes on where it was, also past a link's start time. */
    fun expectReload() {
        leavePage()
        explicitStartVideoId = null
    }

    private fun leavePage() {
        flush()
        videoId = null
        last = null
        leavingPageId = pageId
    }

    /**
     * The page's latest state (null on pages without a video). Returns a time to seek to, at most
     * once per video load.
     */
    fun onPlayback(
        playback: WebVideoPlayback?,
        nowMs: Long,
    ): Long? {
        if (playback == null) {
            flush()
            last = null
            return null
        }
        if (playback.videoId != videoId || playback.pageId != pageId) {
            flush()
            videoId = playback.videoId
            pageId = playback.pageId
            // The old page still answers until the new one is there, and must not use up the link's start time.
            val leaving = pageId != 0L && pageId == leavingPageId
            checking = leaving || playback.videoId != explicitStartVideoId
            if (!leaving) explicitStartVideoId = null
            checkSinceMs = nowMs
            last = null
            savedPositionMs = null
            savedPaused = null
            holdSavesUntilMs = 0L
        }
        if (checking) {
            val target = check(playback, nowMs)
            if (target != null || checking) return target
        }
        if (nowMs < holdSavesUntilMs) return null
        last = playback
        if (playback.rememberable() && shouldSave(playback)) save(playback, nowMs)
        return null
    }

    /** Saves the last state now: the app leaves the screen, or the page moves to another video. */
    fun flush(nowMs: Long = System.currentTimeMillis()) {
        val playback = last ?: return
        if (!checking && playback.rememberable()) save(playback, nowMs)
    }

    private fun check(
        playback: WebVideoPlayback,
        nowMs: Long,
    ): Long? {
        // An ad plays first: the video's own start time is not known yet.
        if (playback.ad) checkSinceMs = nowMs
        val durationMs = playback.durationMs
        if (playback.ad || durationMs == null) {
            if (nowMs - checkSinceMs > RESUME_CHECK_TIMEOUT_MS) checking = false
            return null
        }
        checking = false
        last = playback
        val target = resumeTargetMs(memory.positionOf(playback.videoId), playback.positionMs, durationMs)
        if (target != null) {
            last = playback.copy(positionMs = target)
            savedPositionMs = target
            savedPaused = playback.paused
            holdSavesUntilMs = nowMs + RESUME_JUMP_SETTLE_MS
        }
        return target
    }

    private fun shouldSave(playback: WebVideoPlayback): Boolean {
        val savedMs = savedPositionMs ?: return true
        return playback.paused != savedPaused || kotlin.math.abs(playback.positionMs - savedMs) >= VIDEO_POSITION_SAVE_STEP_MS
    }

    private fun save(
        playback: WebVideoPlayback,
        nowMs: Long,
    ) {
        savedPositionMs = playback.positionMs
        savedPaused = playback.paused
        val durationMs = playback.durationMs ?: return
        if (playback.positionMs >= durationMs - VIDEO_WATCHED_END_MS) {
            memory.forget(playback.videoId)
        } else {
            memory.remember(playback.videoId, playback.positionMs, nowMs)
        }
    }
}
