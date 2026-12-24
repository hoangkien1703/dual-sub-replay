package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class StudyCalendarTest {
    // Wednesday.
    private val today = LocalDate.of(2026, 9, 30)
    private val september = YearMonth.of(2026, 9)

    private fun day(
        date: LocalDate,
        minutes: Long,
        language: String = "ja",
    ) = ImmersionDay(date, language, minutes * 60_000, 1)

    private fun month(
        days: List<ImmersionDay>,
        month: YearMonth = september,
        today: LocalDate = this.today,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        goalMinutes: Int = 20,
    ) = studyMonth(days, month, today, firstDayOfWeek, goalMinutes)

    private fun StudyMonth.on(date: LocalDate) = days.single { it.date == date }

    @Test fun theFirstLandsUnderItsWeekday() {
        // September 1, 2026 is a Tuesday.
        assertEquals(1, month(emptyList()).leadingBlanks)
        assertEquals(2, month(emptyList(), firstDayOfWeek = DayOfWeek.SUNDAY).leadingBlanks)
        assertEquals(3, month(emptyList(), firstDayOfWeek = DayOfWeek.SATURDAY).leadingBlanks)
        // February 1, 2027 is a Monday.
        val february = YearMonth.of(2027, 2)
        assertEquals(0, month(emptyList(), february).leadingBlanks)
        assertEquals(1, month(emptyList(), february, firstDayOfWeek = DayOfWeek.SUNDAY).leadingBlanks)
    }

    @Test fun aMonthHasAllItsDaysAlsoInALeapYear() {
        assertEquals(30, month(emptyList()).days.size)
        assertEquals(28, month(emptyList(), YearMonth.of(2027, 2)).days.size)
        assertEquals(29, month(emptyList(), YearMonth.of(2028, 2)).days.size)
    }

    @Test fun aDayAddsUpItsLanguagesAndOnlyItsOwnMonthCounts() {
        val yesterday = today.minusDays(1)
        val shown =
            month(listOf(day(yesterday, 8), day(yesterday, 5, "en"), day(today, 10), day(LocalDate.of(2026, 8, 31), 99)))
        assertEquals(13 * 60_000L, shown.on(yesterday).ms)
        assertEquals(2, shown.studiedDays)
        assertEquals(23 * 60_000L, shown.ms)
    }

    @Test fun theLevelFollowsTheDailyGoal() {
        assertEquals(StudyDayLevel.NONE, studyDayLevel(0, 20))
        assertEquals(StudyDayLevel.SOME, studyDayLevel(1, 20))
        assertEquals(StudyDayLevel.SOME, studyDayLevel(10 * 60_000L - 1, 20))
        assertEquals(StudyDayLevel.HALF, studyDayLevel(10 * 60_000L, 20))
        assertEquals(StudyDayLevel.GOAL, studyDayLevel(20 * 60_000L, 20))
        assertEquals(StudyDayLevel.GOAL, studyDayLevel(DEFAULT_DAILY_GOAL_MINUTES * 60_000L, 0))
        assertEquals(StudyDayLevel.SOME, studyDayLevel(5 * 60_000L, 0))
    }

    /** Nothing was saved before the first saved day, so those days are not shown as days without study. */
    @Test fun daysBeforeTheFirstSavedDayAndAfterTodayAreUnknown() {
        val now = LocalDate.of(2026, 9, 20)
        val shown = month(listOf(day(LocalDate.of(2026, 9, 10), 5)), today = now)
        assertFalse(shown.on(LocalDate.of(2026, 9, 9)).known)
        assertTrue(shown.on(LocalDate.of(2026, 9, 10)).known)
        assertTrue(shown.on(LocalDate.of(2026, 9, 15)).known)
        assertTrue(shown.on(now).known)
        assertTrue(shown.on(now).today)
        assertFalse(shown.on(LocalDate.of(2026, 9, 21)).known)
    }

    @Test fun withNothingSavedOnlyTodayIsKnown() {
        assertEquals(listOf(today), month(emptyList()).days.filter { it.known }.map { it.date })
        assertEquals(september..september, studyMonths(emptyList(), today))
    }

    @Test fun monthsRunFromTheFirstSavedDayToTheCurrentMonth() {
        val days = listOf(day(LocalDate.of(2025, 11, 30), 5), day(today, 5))
        assertEquals(YearMonth.of(2025, 11)..september, studyMonths(days, today))
        // A new month or year opens as soon as the date changes, with nothing saved in it yet.
        assertEquals(YearMonth.of(2025, 11)..YearMonth.of(2027, 1), studyMonths(days, LocalDate.of(2027, 1, 1)))
        // A row without time is not a study day.
        assertEquals(september..september, studyMonths(listOf(day(LocalDate.of(2020, 1, 1), 0)), today))
    }

    /** Study at 1 AM on October 1 in Tokyo, then land in Los Angeles where it is still September 30. */
    @Test fun aDaySavedAheadOfTodayStaysVisibleAfterATimeZoneChange() {
        val tomorrow = LocalDate.of(2026, 10, 1)
        val days = listOf(day(tomorrow, 12))
        assertEquals(september..YearMonth.of(2026, 10), studyMonths(days, today))
        val october = month(days, YearMonth.of(2026, 10))
        assertTrue(october.on(tomorrow).known)
        assertFalse(october.on(tomorrow).today)
        assertFalse(october.on(LocalDate.of(2026, 10, 2)).known)
        assertTrue(month(days).on(today).known)
    }

    @Test fun languagesOfOneDay() {
        val days = listOf(day(today, 5), day(today, 9, "en"), day(today.minusDays(1), 60, "ko"))
        assertEquals(listOf("en", "ja"), languageBreakdown(days, today..today).map { it.language })
    }
}
