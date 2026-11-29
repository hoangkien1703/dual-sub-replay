package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The one-time "star the project" card (owner request 2026-11-29, docs/specs/2026-11-29-star-prompt.md).
 * It counts only watched time (the Progress screen's numbers), never time the app is merely open.
 */
internal const val STAR_PROMPT_NEW_USER_MS = 2L * 60 * 60 * 1000

/** Someone who updated from an older version is asked after this much more watching. */
internal const val STAR_PROMPT_EXISTING_USER_MS = 60L * 60 * 1000

/** Maybe later asks once more after this much more watching. */
internal const val STAR_PROMPT_LATER_MS = 5L * 60 * 60 * 1000

/** Maybe later twice, and the card never comes back. */
internal const val STAR_PROMPT_MAX_ASKS = 2

/** A paused video this close to its end has ended. */
internal const val STAR_PROMPT_END_SLACK_MS = 2_000L

internal const val STAR_PROMPT_DUE_PREFERENCE = "star_prompt_due_ms"
internal const val STAR_PROMPT_ASKS_PREFERENCE = "star_prompt_asks"
internal const val STAR_PROMPT_DONE_PREFERENCE = "star_prompt_done"

/** The project's website, which the Share button sends: it has every download. */
internal const val PROJECT_SITE_URL = "https://hoangkien1703.github.io/dual-sub-replay/"

/** When the card is due: [dueMs] of total watched time, or unset (below 0) before the first check. */
internal data class StarPromptMemory(
    val dueMs: Long = -1,
    val asks: Int = 0,
    val done: Boolean = false,
)

/**
 * The first watched total that brings the card: 2 hours for a new install, or 1 more hour for someone who
 * already used the app before updating (owner request 2026-11-29), so they see their real total.
 */
internal fun firstStarPromptDue(
    totalMs: Long,
    updatedFromOlderVersion: Boolean,
): Long =
    if (updatedFromOlderVersion || totalMs > 0) {
        totalMs.coerceAtLeast(0) + STAR_PROMPT_EXISTING_USER_MS
    } else {
        STAR_PROMPT_NEW_USER_MS
    }

internal fun starPromptDue(
    memory: StarPromptMemory,
    totalMs: Long,
): Boolean = !memory.done && memory.dueMs >= 0 && totalMs >= memory.dueMs

/** Maybe later: once more after 5 more hours of watching, then never. */
internal fun starPromptLater(
    memory: StarPromptMemory,
    totalMs: Long,
): StarPromptMemory {
    val asks = memory.asks + 1
    return if (asks >= STAR_PROMPT_MAX_ASKS) {
        memory.copy(asks = asks, done = true)
    } else {
        memory.copy(asks = asks, dueMs = totalMs.coerceAtLeast(0) + STAR_PROMPT_LATER_MS)
    }
}

/**
 * A calm moment for the card: no video page open, or a video that has ended. A paused video does not
 * count, because people pause to read a line or look up a word.
 */
internal fun starPromptCalm(playback: WebVideoPlayback?): Boolean {
    if (playback == null) return true
    if (!playback.paused) return false
    val duration = playback.durationMs ?: return false
    return duration > 0 && playback.positionMs >= duration - STAR_PROMPT_END_SLACK_MS
}

/** Watched time has been counted since this day (PR #214, the Progress screen). */
internal val WATCHED_TIME_COUNTED_SINCE: LocalDate = LocalDate.of(2026, 11, 10)

/**
 * The month the app was installed, shown as "Learning with us since …" only to people who installed it
 * before watched time was counted, whose total misses their early hours. Newer users' totals are
 * complete, so they get no such line (owner question 2026-11-29).
 */
internal fun starPromptLearningSince(
    firstInstallMs: Long,
    nowMs: Long,
    zone: ZoneId,
): YearMonth? {
    if (firstInstallMs <= 0 || firstInstallMs > nowMs) return null
    val installed = Instant.ofEpochMilli(firstInstallMs).atZone(zone).toLocalDate()
    return YearMonth.from(installed).takeIf { installed < WATCHED_TIME_COUNTED_SINCE }
}
