package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Shadowing's turn after each line: the video waits while the learner says the line aloud, then
 * plays on. No microphone: the app neither records nor listens (owner decision 2026-12-08).
 */
internal class ShadowingTurn {
    /** True while the video waits for the learner; the panel shows Your turn with Done. */
    var waiting by mutableStateOf(false)
        private set

    private var onEnd: (() -> Unit)? = null

    /** Starts a turn; [end] runs when it is over (the wait ran out or the learner tapped Done). */
    fun start(end: () -> Unit) {
        onEnd = end
        waiting = true
    }

    /** Ends the turn now and lets the video play on (Done, or the wait ran out). */
    fun finish() {
        val end = onEnd
        cancel()
        end?.invoke()
    }

    /** Ends the turn without playing on: the learner played, sought or left the video. */
    fun cancel() {
        onEnd = null
        waiting = false
    }
}

/** Time to say a line [lineMs] long: half as long again, plus a second to start, within 2 to 15 s. */
internal fun shadowingWaitMs(lineMs: Long): Long =
    (lineMs + lineMs / 2 + SHADOWING_START_MS).coerceIn(SHADOWING_MIN_WAIT_MS, SHADOWING_MAX_WAIT_MS)

private const val SHADOWING_START_MS = 1_000L
private const val SHADOWING_MIN_WAIT_MS = 2_000L
private const val SHADOWING_MAX_WAIT_MS = 15_000L
