package com.kienhoang.dualsubreplay.ui

import kotlin.math.min

/**
 * Tells [StudyPlaybackDriver] of seeks in a player that has no seek event of its own (a local video,
 * or one on a web page): the session changes when the time jumps. YouTube's page gives its own
 * sessions. Without a new one the driver waits forever for its own seek to land, so Repeat each
 * line played a line again once and then stopped.
 */
internal class SeekSpotter {
    private var lastMs: Long? = null
    private var lastAtMs = 0L
    private var wasPaused = true
    private var seeks = 0

    /** The session for the player's [timeMs], read at [nowMs] of a clock that never goes back. */
    fun session(
        timeMs: Long,
        nowMs: Long,
        paused: Boolean,
    ): String {
        val last = lastMs
        if (last != null) {
            val played = if (wasPaused) 0L else min(nowMs - lastAtMs, LONGEST_TICK_MS) * FASTEST_RATE
            if (timeMs - last !in -BACK_JITTER_MS..(played + AHEAD_JITTER_MS)) seeks++
        }
        lastMs = timeMs
        lastAtMs = nowMs
        wasPaused = paused
        return "seek$seeks"
    }
}

/** A player's time can read a little earlier than the tick before with no seek. */
private const val BACK_JITTER_MS = 60L

/** Its time can also run a little ahead of the clock between two ticks. */
private const val AHEAD_JITTER_MS = 500L

/** A tick that came later than this counts as this late, so a seek after a long wait is still seen. */
private const val LONGEST_TICK_MS = 2_000L
private const val FASTEST_RATE = 2
