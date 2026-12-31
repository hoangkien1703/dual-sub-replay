package com.kienhoang.dualsubreplay.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneDateTest {
    private val vietnam = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test fun theDayChangesAtMidnightWhileTheAppStaysOpen() =
        runTest {
            val start = ZonedDateTime.of(2026, 12, 31, 23, 50, 0, 0, vietnam)
            val days = mutableListOf<LocalDate>()
            backgroundScope.launch { followDays({ start.plus(Duration.ofMillis(currentTime)) }) { days += it } }
            advanceTimeBy(Duration.ofMinutes(10).toMillis())
            assertEquals(listOf(LocalDate.of(2026, 12, 31)), days)
            assertEquals(HolidayLogoLook.CHRISTMAS, holidayLogoLookOn(days.last()))
            advanceTimeBy(2)
            runCurrent()
            assertEquals(LocalDate.of(2027, 1, 1), days.last())
            assertEquals(HolidayLogoLook.NEW_YEAR, holidayLogoLookOn(days.last()))
        }

    /** One look at the clock a day, so staying open costs no battery. */
    @Test fun theClockIsReadOnceADay() =
        runTest {
            val start = ZonedDateTime.of(2027, 2, 5, 12, 0, 0, 0, vietnam)
            var reads = 0
            val days = mutableListOf<LocalDate>()
            backgroundScope.launch {
                followDays({
                    reads++
                    start.plus(Duration.ofMillis(currentTime))
                }) { days += it }
            }
            advanceTimeBy(Duration.ofDays(4).toMillis())
            assertEquals((5..9).map { LocalDate.of(2027, 2, it) }, days)
            assertEquals(5, reads)
            assertEquals(
                listOf(null, HolidayLogoLook.LUNAR_NEW_YEAR, HolidayLogoLook.LUNAR_NEW_YEAR, HolidayLogoLook.LUNAR_NEW_YEAR, null),
                days.map { holidayLogoLookOn(it, "vi") },
            )
        }

    @Test fun theWaitFitsLongShortAndOddDays() {
        val berlin = ZoneId.of("Europe/Berlin")
        val hour = Duration.ofHours(1).toMillis()
        assertEquals(23 * hour + 1, millisToNextDay(LocalDate.of(2027, 3, 28).atStartOfDay(berlin)))
        assertEquals(25 * hour + 1, millisToNextDay(LocalDate.of(2027, 10, 31).atStartOfDay(berlin)))
        // Less than a millisecond before midnight still waits.
        assertEquals(1, millisToNextDay(ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 999_999_999, vietnam)))
    }

    @Test fun aTimeZoneChangeUsesTheNewZoneAndSurvivesAnUnknownOne() {
        assertEquals(vietnam, changedZone("Asia/Ho_Chi_Minh"))
        assertEquals(TimeZone.getDefault().toZoneId(), changedZone(null))
        assertEquals(TimeZone.getDefault().toZoneId(), changedZone("Not/AZone"))
    }
}
