package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import java.time.Instant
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

/** The "Learning with us since …" line needs at least this much watched time (owner pick 2026-11-29). */
internal const val LEARNING_SINCE_MIN_MS = 5L * 60 * 60 * 1000

/**
 * The month the app was installed, shown as "Learning with us since …" when it is before this month and
 * the person has watched at least 5 hours: someone with only 2 or 3 hours gets no such line (owner pick
 * 2026-11-29). Watched time is only counted since 2026-11-10, so it also tells long-time users the rest.
 */
internal fun starPromptLearningSince(
    firstInstallMs: Long,
    nowMs: Long,
    zone: ZoneId,
    totalMs: Long,
): YearMonth? {
    if (firstInstallMs <= 0 || firstInstallMs > nowMs || totalMs < LEARNING_SINCE_MIN_MS) return null
    val installed = YearMonth.from(Instant.ofEpochMilli(firstInstallMs).atZone(zone))
    val now = YearMonth.from(Instant.ofEpochMilli(nowMs).atZone(zone))
    return installed.takeIf { it < now }
}

/** Watched hours that get a celebration card, each once (owner request 2026-11-29). */
internal val MILESTONE_HOURS = listOf(5, 10, 20, 50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000)

internal const val MILESTONE_SEEN_PREFERENCE = "milestone_seen_hours"

private const val HOUR_MS = 60L * 60 * 1000

/** How excited a milestone card is: the words, the icon and the amount of confetti grow with it. */
internal enum class MilestoneTier(
    val confetti: Int,
) {
    GOOD(28),
    GREAT(48),
    AMAZING(72),
    LEGENDARY(110),
}

internal fun milestoneTier(hours: Int): MilestoneTier =
    when {
        hours >= 1_000 -> MilestoneTier.LEGENDARY
        hours >= 200 -> MilestoneTier.AMAZING
        hours >= 50 -> MilestoneTier.GREAT
        else -> MilestoneTier.GOOD
    }

/** The highest milestone at or below [totalMs], or 0. */
internal fun milestoneReached(totalMs: Long): Int = MILESTONE_HOURS.lastOrNull { totalMs >= it * HOUR_MS } ?: 0

/** Every milestone at or below [totalMs], smallest first: the Progress screen's badges. */
internal fun reachedMilestones(totalMs: Long): List<Int> = MILESTONE_HOURS.filter { totalMs >= it * HOUR_MS }

/** The next milestone to reach, or null after 10,000 hours. */
internal fun nextMilestone(totalMs: Long): Int? = MILESTONE_HOURS.firstOrNull { totalMs < it * HOUR_MS }

/**
 * The first time this version runs, milestones already passed count as seen, so someone who updates
 * with 37 hours is not shown the 10 and 20 hour cards at once; their next one is 50.
 */
internal fun firstMilestoneSeen(totalMs: Long): Int = milestoneReached(totalMs)

/** The milestone to celebrate now, or null. Only the highest new one shows when several were passed at once. */
internal fun dueMilestone(
    totalMs: Long,
    seenHours: Int,
): Int? = milestoneReached(totalMs).takeIf { it > 0 && it > seenHours }
