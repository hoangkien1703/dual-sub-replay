package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ImmersionDay
import com.kienhoang.dualsubreplay.data.StudyCalendarDay
import com.kienhoang.dualsubreplay.data.StudyDayLevel
import com.kienhoang.dualsubreplay.data.StudyMonth
import com.kienhoang.dualsubreplay.data.studyMonth
import com.kienhoang.dualsubreplay.data.studyMonths
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.Motion
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

private val CALENDAR_MAX_WIDTH = 560.dp
private val DAY_MIN_HEIGHT = 48.dp
private val DAY_RING_SHAPE = RoundedCornerShape(12.dp)
private val DAY_FILL_SHAPE = RoundedCornerShape(8.dp)
private const val SOME_TINT = 0.1f
private const val HALF_TINT = 0.4f

/** How far a new month slides in: an eighth of the calendar's width. */
private const val MONTH_SLIDE_PART = 8

/**
 * One month of watched time (lion737, Discussion #81, 2026-12-08). The more of the daily goal a day covers, the
 * stronger its color; the whole goal is the accent itself. Tapping a day picks it, tapping it again lets it go.
 */
@Composable
internal fun StudyCalendar(
    days: List<ImmersionDay>,
    month: YearMonth,
    selectedDay: LocalDate?,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    goalMinutes: Int,
    onMonthChange: (YearMonth) -> Unit,
    onDaySelect: (LocalDate?) -> Unit,
) {
    val months = remember(days, today) { studyMonths(days, today) }
    val shown =
        remember(days, month, today, firstDayOfWeek, goalMinutes) { studyMonth(days, month, today, firstDayOfWeek, goalMinutes) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = CALENDAR_MAX_WIDTH).fillMaxWidth().testTag("study_calendar")) {
            MonthHeader(month, months, onMonthChange)
            WeekdayNames(firstDayOfWeek)
            AnimatedContent(
                targetState = shown,
                contentKey = { it.month },
                transitionSpec = {
                    val direction = if (targetState.month > initialState.month) 1 else -1
                    (fadeIn(tween(Motion.FADE_MS)) + slideInHorizontally(Motion.move()) { direction * it / MONTH_SLIDE_PART }) togetherWith
                        fadeOut(tween(Motion.FADE_QUICK_MS))
                },
                label = "study calendar month",
            ) { MonthGrid(it, selectedDay, onDaySelect) }
            CalendarSummary(shown, selectedDay)
        }
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    months: ClosedRange<YearMonth>,
    onMonthChange: (YearMonth) -> Unit,
) {
    val locale = currentInterfaceLocale()
    val title = remember(month, locale) { learningSinceText(month, locale).replaceFirstChar { it.titlecase(locale) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onMonthChange(month.minusMonths(1)) },
            enabled = month > months.start,
            modifier = Modifier.testTag("study_calendar_previous"),
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.study_calendar_previous_month))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() }.testTag("study_calendar_title"),
        )
        IconButton(
            onClick = { onMonthChange(month.plusMonths(1)) },
            enabled = month < months.endInclusive,
            modifier = Modifier.testTag("study_calendar_next"),
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.study_calendar_next_month))
        }
    }
}

/** Skipped by screen readers: every day says its own weekday. */
@Composable
private fun WeekdayNames(firstDayOfWeek: DayOfWeek) {
    val locale = currentInterfaceLocale()
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics {}) {
        DayOfWeek.entries.indices.forEach { offset ->
            Text(
                firstDayOfWeek.plus(offset.toLong()).getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: StudyMonth,
    selectedDay: LocalDate?,
    onDaySelect: (LocalDate?) -> Unit,
) {
    val places = List<StudyCalendarDay?>(month.leadingBlanks) { null } + month.days
    Column(Modifier.fillMaxWidth()) {
        places.chunked(DayOfWeek.entries.size).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        CalendarDay(day, day.date == selectedDay, onDaySelect, Modifier.weight(1f))
                    }
                }
                repeat(DayOfWeek.entries.size - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CalendarDay(
    day: StudyCalendarDay,
    selected: Boolean,
    onDaySelect: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val description = dayDescription(day)
    val tappable =
        if (day.known) {
            Modifier
                .selectable(selected = selected, role = Role.Button) { onDaySelect(day.date.takeUnless { selected }) }
                .semantics { contentDescription = description }
                .testTag("study_day_${day.date}")
        } else {
            Modifier
        }
    // The ring for today or the picked day sits outside the fill with a gap, so it shows on any color.
    val ring =
        when {
            selected -> Modifier.border(2.dp, colors.onBackground, DAY_RING_SHAPE)
            day.today -> Modifier.border(1.dp, colors.primary, DAY_RING_SHAPE)
            else -> Modifier
        }
    Box(
        modifier
            .heightIn(min = DAY_MIN_HEIGHT)
            .clip(DAY_RING_SHAPE)
            .then(tappable)
            .then(ring)
            .padding(4.dp),
    ) {
        DayNumber(day)
    }
}

@Composable
private fun BoxScope.DayNumber(day: StudyCalendarDay) {
    val (fill, text) = studyDayColors(day.level, MaterialTheme.colorScheme)
    Box(Modifier.matchParentSize().background(fill, DAY_FILL_SHAPE))
    Text(
        day.date.dayOfMonth.toString(),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (day.today) FontWeight.Bold else null,
        color = if (day.known) text else MaterialTheme.colorScheme.outline,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.align(Alignment.Center).clearAndSetSemantics {},
    )
}

/** The picked day's date and time, or how many days of the month had some time and how much together. */
@Composable
private fun CalendarSummary(
    month: StudyMonth,
    selectedDay: LocalDate?,
) {
    val day = month.days.firstOrNull { it.date == selectedDay }
    val studied = month.studiedDays
    if (day == null && studied == 0) return
    Text(
        if (day != null) {
            dayDescription(day)
        } else {
            stringResource(
                R.string.onboarding_progress_language_counts,
                pluralStringResource(R.plurals.study_calendar_days, studied, studied),
                immersionDurationText(month.ms),
            )
        },
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("study_calendar_summary"),
    )
}

@Composable
private fun dayDescription(day: StudyCalendarDay): String {
    val locale = currentInterfaceLocale()
    val date = remember(day.date, locale) { day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)) }
    return stringResource(R.string.onboarding_progress_bar_description, date, immersionDurationText(day.ms))
}

/** A day's fill and the number on it, whichever of the theme's text colors reads best there. */
internal fun studyDayColors(
    level: StudyDayLevel,
    colors: ColorScheme,
): Pair<Color, Color> {
    val fill =
        when (level) {
            StudyDayLevel.NONE -> return Color.Transparent to colors.onBackground
            StudyDayLevel.SOME -> lerp(colors.surfaceVariant, colors.primary, SOME_TINT)
            StudyDayLevel.HALF -> lerp(colors.surfaceVariant, colors.primary, HALF_TINT)
            StudyDayLevel.GOAL -> colors.primary
        }
    return fill to listOf(colors.onBackground, colors.onPrimary).maxBy { contrastRatio(it, fill) }
}

private fun contrastRatio(
    one: Color,
    other: Color,
): Float {
    val (dark, light) = listOf(one.luminance(), other.luminance()).sorted()
    return (light + LUMINANCE_OFFSET) / (dark + LUMINANCE_OFFSET)
}

private const val LUMINANCE_OFFSET = 0.05f
