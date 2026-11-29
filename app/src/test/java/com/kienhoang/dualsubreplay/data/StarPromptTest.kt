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
    fun learningSinceShowsOnlyForInstallsBeforeWatchedTimeWasCounted() {
        fun at(
            year: Int,
            month: Int,
            day: Int,
        ) = ZonedDateTime.of(year, month, day, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val now = at(2026, 11, 29)
        assertEquals(YearMonth.of(2026, 10), starPromptLearningSince(at(2026, 10, 3), now, ZoneOffset.UTC))
        assertEquals(YearMonth.of(2025, 12), starPromptLearningSince(at(2025, 12, 31), now, ZoneOffset.UTC))
        assertEquals(YearMonth.of(2026, 11), starPromptLearningSince(at(2026, 11, 9), now, ZoneOffset.UTC))
        // Installed once watched time was counted: the total is complete, so a new user sees no such line.
        assertNull(starPromptLearningSince(at(2026, 11, 10), now, ZoneOffset.UTC))
        assertNull(starPromptLearningSince(at(2026, 11, 20), now, ZoneOffset.UTC))
        assertNull(starPromptLearningSince(at(2027, 1, 5), at(2027, 3, 1), ZoneOffset.UTC))
        assertNull(starPromptLearningSince(0, now, ZoneOffset.UTC))
        assertNull(starPromptLearningSince(now + 1, now, ZoneOffset.UTC))
    }
}
