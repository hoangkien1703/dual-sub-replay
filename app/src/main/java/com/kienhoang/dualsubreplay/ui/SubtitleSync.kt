package com.kienhoang.dualsubreplay.ui

import java.util.Locale

/** Step size for subtitle timing sync nudges (`-0.5s` / `+0.5s`). */
internal const val SUBTITLE_SYNC_STEP_MS = 500L

/** Maximum subtitle timing offset in either direction (`±30s`). */
internal const val SUBTITLE_SYNC_MAX_MS = 30_000L

/**
 * Applies a subtitle timing [offsetMs] to [positionMs] (clamped at 0).
 * Positive [offsetMs] shows cues earlier; negative [offsetMs] delays cues.
 */
internal fun shiftedPositionMs(
    positionMs: Long,
    offsetMs: Long,
): Long = (positionMs + offsetMs).coerceAtLeast(0L)

/** Formats [offsetMs] as a compact signed second label such as `+0.5s`, `-1.0s`, or `0.0s`. */
internal fun formatSubtitleOffset(offsetMs: Long): String {
    val seconds = offsetMs / 1_000.0
    return if (offsetMs > 0L) {
        String.format(Locale.US, "+%.1fs", seconds)
    } else {
        String.format(Locale.US, "%.1fs", seconds)
    }
}
