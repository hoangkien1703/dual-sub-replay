package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HolidayLogoTest {
    @Test fun holidayLogoShowsFromDecemberFifteenthToNewYearsDay() {
        assertTrue(isHolidayLogoDay(LocalDate.of(2026, 12, 15)))
        assertTrue(isHolidayLogoDay(LocalDate.of(2026, 12, 24)))
        assertTrue(isHolidayLogoDay(LocalDate.of(2026, 12, 31)))
        assertTrue(isHolidayLogoDay(LocalDate.of(2027, 1, 1)))
    }

    @Test fun holidayLogoIsHiddenOnEveryOtherDay() {
        assertFalse(isHolidayLogoDay(LocalDate.of(2026, 12, 14)))
        assertFalse(isHolidayLogoDay(LocalDate.of(2027, 1, 2)))
        assertFalse(isHolidayLogoDay(LocalDate.of(2027, 6, 15)))
        assertFalse(isHolidayLogoDay(LocalDate.of(2027, 11, 30)))
    }
}
