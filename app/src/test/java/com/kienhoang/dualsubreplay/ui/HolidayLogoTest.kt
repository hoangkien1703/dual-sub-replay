package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HolidayLogoTest {
    @Test fun christmasLogoShowsFromDecemberFifteenthToNewYearsEve() {
        for (day in listOf(15, 24, 31)) {
            assertEquals(HolidayLogoLook.CHRISTMAS, holidayLogoLookOn(LocalDate.of(2026, 12, day)))
        }
    }

    @Test fun newYearLogoShowsOnJanuaryFirstToThird() {
        for (day in 1..3) {
            assertEquals(HolidayLogoLook.NEW_YEAR, holidayLogoLookOn(LocalDate.of(2027, 1, day), "vi"))
        }
        assertNull(holidayLogoLookOn(LocalDate.of(2027, 1, 4)))
    }

    @Test fun tetLogoShowsOnEachCulturesOwnThreeDays() {
        // 2027: Feb 6 in Vietnam and China, Feb 7 in Korea.
        assertEquals(HolidayLogoLook.LUNAR_NEW_YEAR, holidayLogoLookOn(LocalDate.of(2027, 2, 6), "vi"))
        assertEquals(HolidayLogoLook.LUNAR_NEW_YEAR, holidayLogoLookOn(LocalDate.of(2027, 2, 8), "zh"))
        assertNull(holidayLogoLookOn(LocalDate.of(2027, 2, 9), "zh"))
        assertNull(holidayLogoLookOn(LocalDate.of(2027, 2, 6), "ko"))
        assertEquals(HolidayLogoLook.LUNAR_NEW_YEAR, holidayLogoLookOn(LocalDate.of(2027, 2, 9), "ko"))
    }

    @Test fun tetLogoNeedsALunarNewYearCulture() {
        assertNull(holidayLogoLookOn(LocalDate.of(2027, 2, 6), null))
    }

    @Test fun logoIsPlainOnEveryOtherDay() {
        for (date in listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2027, 6, 15), LocalDate.of(2027, 11, 30))) {
            assertNull(holidayLogoLookOn(date, "vi"))
        }
    }
}
