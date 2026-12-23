package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog

/** The app's own heavier page steps after a video opens, named in a slow video open's log line. */
internal enum class VideoOpenStep(
    val label: String,
) {
    CAPTIONS("captions"),
    PAGE_TOKEN("page token"),
}

private const val WATCHED_MS = 15_000L
private const val SLOW_PAGE_MS = 2_000L
private const val SLOW_APP_MS = 1_000L

/** Longer than this is the phone asleep or the app stopped by Android, not a slow video. */
private const val LONGEST_PAUSE_MS = 60_000L

/** So a slow phone does not push other problems out of the log. */
private const val MAX_LINES_PER_RUN = 5

/**
 * Notes in the problem log when the screen stood still while a video opened (owner report 2026-12-23,
 * docs/specs/2026-12-23-video-open-lag.md): how long the page did not answer, how long the app's own
 * thread was held up, and when the app's heavier page steps started. An app pause delays the page's
 * answer too, so "page" alone being long points at the page. Seconds only, never which video.
 * Main thread only.
 */
internal class VideoOpenWatch(
    private val report: (String) -> Unit = { ProblemLog.record(ProblemArea.VIDEO_OPEN, it) },
) {
    private var videoId: String? = null
    private var openedAt = 0L
    private var watching = false
    private var lines = 0
    private var pageMs = 0L
    private var pageFrom = 0L
    private var appMs = 0L
    private val steps = linkedMapOf<VideoOpenStep, Long>()

    /** Called on every look at the page with the video it shows, or null for none. */
    fun onPage(
        id: String?,
        now: Long,
    ) {
        if (id != videoId) {
            finish()
            videoId = id
            openedAt = now
            watching = id != null
        } else if (watching && now - openedAt > WATCHED_MS) {
            finish()
        }
    }

    fun onStep(
        step: VideoOpenStep,
        now: Long,
    ) {
        if (watching) steps.getOrPut(step) { now - openedAt }
    }

    /** The page answered at [now] what the app asked at [askedAt]. */
    fun onPageAnswer(
        askedAt: Long,
        now: Long,
    ) {
        val took = now - askedAt
        if (!watching || askedAt < openedAt || took <= pageMs || took > LONGEST_PAUSE_MS) return
        pageMs = took
        pageFrom = askedAt - openedAt
    }

    /** The app's own thread came back at [now] from a wait that was due at [dueAt]. */
    fun onAppBack(
        dueAt: Long,
        now: Long,
    ) {
        val late = now - dueAt
        if (watching && dueAt >= openedAt && late in appMs..LONGEST_PAUSE_MS) appMs = late
    }

    /** The app left the screen: what follows says nothing about opening the video. */
    fun stop() {
        watching = false
        clear()
    }

    private fun finish() {
        if (watching && (pageMs >= SLOW_PAGE_MS || appMs >= SLOW_APP_MS) && lines < MAX_LINES_PER_RUN) {
            lines += 1
            val started = steps.entries.joinToString("") { (step, at) -> "; ${step.label} at ${seconds(at)}" }
            report("page ${seconds(pageMs)} from ${seconds(pageFrom)}, app ${seconds(appMs)}$started")
        }
        stop()
    }

    private fun clear() {
        pageMs = 0L
        pageFrom = 0L
        appMs = 0L
        steps.clear()
    }

    private fun seconds(ms: Long): String = "${(ms + 500) / 1_000} s"

    companion object {
        /** The app shows one page at a time. */
        val Shared = VideoOpenWatch()
    }
}
