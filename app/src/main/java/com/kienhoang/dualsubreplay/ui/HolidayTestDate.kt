package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/*
 * Holiday test date (2026-12-14): preview and debug builds only (BuildConfig.HOLIDAY_TEST_DATES, off in every
 * release and Play build). Under Settings → Updates & messages → Holiday effects, a row of dates lets the owner
 * pretend today is a holiday and try each effect on a phone. Picking a date forgets which effects were shown, so the
 * next app open shows the big one; later opens keep the 30-minute gap, as on a real holiday (owner report 2026-12-15).
 * docs/project/holiday-effects.md, "Trying the effects".
 */

private const val HOLIDAY_TEST_DATE_KEY = "test_date"

/** The culture whose Lunar New Year a test date shows, when the person's languages pick none. */
internal const val HOLIDAY_TEST_LUNAR_CULTURE = "vi"

/** The dates offered to try: Christmas Eve, Christmas Day, Jan 1, Jan 2 and the Lunar New Year after them. */
internal fun holidayTestDates(
    today: LocalDate,
    lunarCulture: String?,
): List<LocalDate> {
    val christmasYear = if (today.monthValue == 1) today.year - 1 else today.year
    val newYear = christmasYear + 1
    val lunar = lunarNewYearDay(newYear, lunarCulture ?: HOLIDAY_TEST_LUNAR_CULTURE)
    return listOfNotNull(
        LocalDate.of(christmasYear, 12, 24),
        LocalDate.of(christmasYear, 12, 25),
        LocalDate.of(newYear, 1, 1),
        LocalDate.of(newYear, 1, 2),
        lunar,
    )
}

/** The picked test date, kept with the big-effect record so Reset all settings and backups leave it alone. */
internal object HolidayTestDate {
    var date by mutableStateOf<LocalDate?>(null)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (!BuildConfig.HOLIDAY_TEST_DATES || loaded) return
        loaded = true
        val stored = holidayShownStore(context).getString(HOLIDAY_TEST_DATE_KEY, null)
        date = stored?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    fun pick(
        context: Context,
        picked: LocalDate?,
    ) {
        if (!BuildConfig.HOLIDAY_TEST_DATES) return
        date = picked
        val store = holidayShownStore(context).edit()
        if (picked == null) {
            store.remove(HOLIDAY_TEST_DATE_KEY)
        } else {
            store.putString(HOLIDAY_TEST_DATE_KEY, picked.toString())
        }
        forgetShownHolidayEffects(store)
        store.apply()
    }
}

/** The test date in preview builds, or null (always null in release builds). */
@Composable
internal fun rememberHolidayTestDate(): LocalDate? {
    if (!BuildConfig.HOLIDAY_TEST_DATES) return null
    HolidayTestDate.load(LocalContext.current)
    return HolidayTestDate.date
}

/** The test date row under the Holiday effects switch; shows only in preview builds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HolidayTestDateSetting() {
    if (!BuildConfig.HOLIDAY_TEST_DATES) return
    val context = LocalContext.current
    val picked = rememberHolidayTestDate()
    val dates = remember { holidayTestDates(LocalDate.now(), null) }
    val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    Column(Modifier.fillMaxWidth().testTag("holiday_test_date"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingsSubheading(stringResource(R.string.settings_holiday_test_date_title))
        SettingsHint(stringResource(R.string.settings_holiday_test_date_description))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = picked == null,
                onClick = { HolidayTestDate.pick(context, null) },
                label = { Text(stringResource(R.string.settings_holiday_test_date_off)) },
                modifier = Modifier.testTag("holiday_test_date_off"),
            )
            dates.forEach { date ->
                FilterChip(
                    selected = picked == date,
                    onClick = { HolidayTestDate.pick(context, date) },
                    label = { Text(date.format(format)) },
                    modifier = Modifier.testTag("holiday_test_date_$date"),
                )
            }
        }
    }
}
