package com.kienhoang.dualsubreplay.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** How much of the daily goal a day's watched time covers. */
internal enum class StudyDayLevel { NONE, SOME, HALF, GOAL }

internal data class StudyCalendarDay(
    val date: LocalDate,
    val ms: Long,
    val level: StudyDayLevel,
    val today: Boolean,
    /** False when the app can't say anything about the day: it is still to come, or before the first saved day. */
    val known: Boolean,
)

internal data class StudyMonth(
    val month: YearMonth,
    /** Empty places before the 1st, so it lands under its own weekday. */
    val leadingBlanks: Int,
    val days: List<StudyCalendarDay>,
) {
    val studiedDays: Int get() = days.count { it.ms > 0 }
    val ms: Long get() = days.sumOf { it.ms }
}

internal fun studyDayLevel(
    ms: Long,
    goalMinutes: Int,
): StudyDayLevel {
    // Without a goal, the goal the app suggests at first start is the measure.
    val goalMs = (if (goalMinutes > 0) goalMinutes else DEFAULT_DAILY_GOAL_MINUTES) * 60_000L
    return when {
        ms <= 0 -> StudyDayLevel.NONE
        ms >= goalMs -> StudyDayLevel.GOAL
        ms * 2 >= goalMs -> StudyDayLevel.HALF
        else -> StudyDayLevel.SOME
    }
}

/**
 * The months the calendar can show: from the first saved day to the current month. Days are saved with the
 * phone's date, so after flying west the last saved day can be tomorrow; its month still counts.
 */
internal fun studyMonths(
    days: List<ImmersionDay>,
    today: LocalDate,
): ClosedRange<YearMonth> {
    val saved = days.filter { it.ms > 0 }.map { it.day } + today
    return YearMonth.from(saved.min())..YearMonth.from(saved.max())
}

internal fun studyMonth(
    days: List<ImmersionDay>,
    month: YearMonth,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    goalMinutes: Int,
): StudyMonth {
    val firstSaved = days.filter { it.ms > 0 }.minOfOrNull { it.day } ?: today
    val msByDay = days.filter { YearMonth.from(it.day) == month }.groupBy { it.day }.mapValues { (_, rows) -> rows.sumOf { it.ms } }
    return StudyMonth(
        month = month,
        leadingBlanks = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value).mod(DayOfWeek.entries.size),
        days =
            (1..month.lengthOfMonth()).map { dayOfMonth ->
                val date = month.atDay(dayOfMonth)
                val ms = msByDay[date] ?: 0L
                StudyCalendarDay(
                    date = date,
                    ms = ms,
                    level = studyDayLevel(ms, goalMinutes),
                    today = date == today,
                    known = ms > 0 || date == today || date in firstSaved..today,
                )
            },
    )
}
