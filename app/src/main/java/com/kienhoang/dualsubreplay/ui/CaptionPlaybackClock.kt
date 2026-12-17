package com.kienhoang.dualsubreplay.ui

internal const val PLAYBACK_CLOCK_STALE_MS = 250L

/** Only a seek observed on the same page video is marked. Source changes get a fresh unmarked clock. */
internal fun isPageScrub(sessionId: String): Boolean = sessionId.endsWith(":scrub")

/** One media clock for all caption surfaces. Android monotonic time is injected for tests. */
internal class CaptionPlaybackClock {
    private var snapshot: WebPlaybackSnapshot? = null
    private var sampledAt = 0L
    private var lastWallSample = 0L
    private var positionMs = 0L
    private var pausedSince = 0L
    private var lastEmittedPositionMs: Long? = null
    private var lastEmittedSessionId: String? = null
    private val retiredSessions = ArrayDeque<String>()

    fun accept(
        sample: WebPlaybackSnapshot,
        requestedAt: Long,
        receivedAt: Long,
        receivedWallMs: Long,
    ): Boolean {
        val second = sample.currentSecond ?: return false
        val age = receivedWallMs - sample.sampledAtEpochMs
        if (!second.isFinite() || second < 0 || sample.sessionId.isBlank() ||
            !sample.playbackRate.isFinite() || sample.playbackRate !in 0.0..16.0 ||
            age !in 0..PLAYBACK_CLOCK_STALE_MS || receivedAt - requestedAt !in 0..500 ||
            sample.sampledAtEpochMs < lastWallSample || sample.sessionId in retiredSessions
        ) {
            return false
        }
        val previous = snapshot
        if (previous != null && previous.sessionId != sample.sessionId) {
            retiredSessions.addLast(previous.sessionId)
            if (retiredSessions.size > 64) retiredSessions.removeFirst()
        }
        // The page can poll faster than the debounce interval. Measure from the first
        // matching sample, resetting on every movement, session change or resume.
        if (!sample.paused || previous?.paused != true || previous.sessionId != sample.sessionId ||
            previous.currentSecond != second
        ) {
            pausedSince = sample.sampledAtEpochMs
        }
        snapshot = sample
        lastWallSample = sample.sampledAtEpochMs
        sampledAt = receivedAt - age
        positionMs = (second * 1000).toLong()
        return true
    }

    fun position(now: Long): Long? {
        val sample = snapshot ?: return null
        val age = now - sampledAt
        // Do not march through words when the renderer stops reporting playback.
        if (age !in 0..PLAYBACK_CLOCK_STALE_MS) return null
        if (sample.seeking && !settledScrub(sample)) return null
        val advance = if (sample.paused || sample.buffering) 0 else (age * sample.playbackRate).toLong()
        val projectedPositionMs = positionMs + advance
        if (lastEmittedSessionId != sample.sessionId) {
            lastEmittedSessionId = sample.sessionId
            lastEmittedPositionMs = null
        }
        return maxOf(projectedPositionMs, lastEmittedPositionMs ?: projectedPositionMs).also {
            lastEmittedPositionMs = it
        }
    }

    private fun settledScrub(sample: WebPlaybackSnapshot): Boolean =
        sample.paused && isPageScrub(sample.sessionId) && sample.sampledAtEpochMs - pausedSince >= 150

    fun sample(): WebPlaybackSnapshot? = snapshot
}
