package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZonedDateTime

class StarPromptTest {
    private val hour = 60L * 60 * 1000

    private fun video(
        paused: Boolean,
        positionMs: Long,
        durationMs: Long? = 600_000,
    ) = WebVideoPlayback("abc", "Title", paused, positionMs, durationMs, 1f)

    @Test
    fun aNewInstallIsAskedAfterTwoWatchedHours() {
        assertEquals(2 * hour, firstStarPromptDue(totalMs = 0, updatedFromOlderVersion = false))
    }

    @Test
    fun someoneWhoUpdatedIsAskedAfterOneMoreHourOfTheirRealTotal() {
        assertEquals(38 * hour, firstStarPromptDue(totalMs = 37 * hour, updatedFromOlderVersion = true))
        assertEquals(hour, firstStarPromptDue(totalMs = 0, updatedFromOlderVersion = true))
        // Watched time already stored means the app was used before, even if Android says it is a fresh install.
        assertEquals(hour + 600_000, firstStarPromptDue(totalMs = 600_000, updatedFromOlderVersion = false))
    }

    @Test
    fun theCardIsDueOnlyOnceTheTotalIsReached() {
        val memory = StarPromptMemory(dueMs = 2 * hour)
        assertFalse(starPromptDue(memory, 2 * hour - 1))
        assertTrue(starPromptDue(memory, 2 * hour))
        assertFalse(starPromptDue(StarPromptMemory(), 100 * hour))
        assertFalse(starPromptDue(memory.copy(done = true), 100 * hour))
    }

    @Test
    fun maybeLaterAsksOnceMoreAfterFiveHoursThenNever() {
        val first = starPromptLater(StarPromptMemory(dueMs = 2 * hour), totalMs = 2 * hour + 60_000)
        assertEquals(1, first.asks)
        assertFalse(first.done)
        assertEquals(7 * hour + 60_000, first.dueMs)
        assertFalse(starPromptDue(first, 7 * hour))
        assertTrue(starPromptDue(first, 7 * hour + 60_000))
        val second = starPromptLater(first, totalMs = 7 * hour + 60_000)
        assertTrue(second.done)
        assertFalse(starPromptDue(second, 1_000 * hour))
    }

    @Test
    fun onlyNoVideoOrAnEndedVideoIsACalmMoment() {
        assertTrue(starPromptCalm(null))
        assertFalse(starPromptCalm(video(paused = false, positionMs = 599_500)))
        // People pause to read a line or look up a word: a plain pause is not calm.
        assertFalse(starPromptCalm(video(paused = true, positionMs = 120_000)))
        assertTrue(starPromptCalm(video(paused = true, positionMs = 599_000)))
        assertFalse(starPromptCalm(video(paused = true, positionMs = 599_000, durationMs = null)))
        assertFalse(starPromptCalm(video(paused = true, positionMs = 0, durationMs = 0)))
    }

    @Test
    fun learningSinceShowsAnEarlierMonthOnceFiveHoursAreWatched() {
        fun at(
            year: Int,
            month: Int,
            day: Int,
        ) = ZonedDateTime.of(year, month, day, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val now = at(2026, 11, 29)
        val watched = 5 * hour
        assertEquals(YearMonth.of(2026, 10), starPromptLearningSince(at(2026, 10, 3), now, ZoneOffset.UTC, watched))
        assertEquals(YearMonth.of(2025, 12), starPromptLearningSince(at(2025, 12, 31), now, ZoneOffset.UTC, 40 * hour))
        // Only 2 or 3 hours watched: no such line (owner pick 2026-11-29).
        assertNull(starPromptLearningSince(at(2026, 10, 3), now, ZoneOffset.UTC, 3 * hour))
        assertNull(starPromptLearningSince(at(2026, 11, 1), now, ZoneOffset.UTC, watched))
        assertNull(starPromptLearningSince(0, now, ZoneOffset.UTC, watched))
        assertNull(starPromptLearningSince(now + 1, now, ZoneOffset.UTC, watched))
    }

    @Test
    fun milestonesShowOnceEachAndOnlyTheHighestNewOne() {
        assertNull(dueMilestone(4 * hour, seenHours = 0))
        assertEquals(5, dueMilestone(5 * hour, seenHours = 0))
        assertNull(dueMilestone(9 * hour, seenHours = 5))
        assertEquals(10, dueMilestone(10 * hour, seenHours = 5))
        assertNull(dueMilestone(19 * hour, seenHours = 10))
        assertEquals(20, dueMilestone(20 * hour, seenHours = 10))
        // Several passed at once (a backup restored): only the highest shows.
        assertEquals(100, dueMilestone(150 * hour, seenHours = 20))
        assertEquals(10_000, dueMilestone(12_000 * hour, seenHours = 5_000))
        assertNull(dueMilestone(20_000 * hour, seenHours = 10_000))
    }

    @Test
    fun someoneWhoUpdatesWithManyHoursStartsFromTheirNextMilestone() {
        val seen = firstMilestoneSeen(37 * hour)
        assertEquals(20, seen)
        assertNull(dueMilestone(37 * hour, seen))
        assertEquals(50, dueMilestone(50 * hour, seen))
        assertEquals(0, firstMilestoneSeen(0))
    }

    @Test
    fun theExcitementGrowsWithTheHours() {
        assertEquals(listOf(5, 10, 20, 50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000), MILESTONE_HOURS)
        assertEquals(MilestoneTier.GOOD, milestoneTier(5))
        assertEquals(MilestoneTier.GOOD, milestoneTier(10))
        assertEquals(MilestoneTier.GOOD, milestoneTier(20))
        assertEquals(MilestoneTier.GREAT, milestoneTier(50))
        assertEquals(MilestoneTier.GREAT, milestoneTier(100))
        assertEquals(MilestoneTier.AMAZING, milestoneTier(200))
        assertEquals(MilestoneTier.AMAZING, milestoneTier(500))
        assertEquals(MilestoneTier.LEGENDARY, milestoneTier(1_000))
        assertEquals(MilestoneTier.LEGENDARY, milestoneTier(10_000))
        val confetti = MilestoneTier.entries.map { it.confetti }
        assertEquals(confetti.sorted(), confetti)
    }

    @Test
    fun progressBadgesShowEveryReachedMilestoneAndTheNextOne() {
        assertEquals(emptyList<Int>(), reachedMilestones(4 * hour))
        assertEquals(5, nextMilestone(4 * hour))
        assertEquals(listOf(5), reachedMilestones(9 * hour))
        assertEquals(10, nextMilestone(9 * hour))
        assertEquals(listOf(5, 10, 20, 50, 100), reachedMilestones(120 * hour))
        assertEquals(200, nextMilestone(120 * hour))
        assertEquals(MILESTONE_HOURS, reachedMilestones(10_000 * hour))
        assertNull(nextMilestone(10_000 * hour))
    }
}
