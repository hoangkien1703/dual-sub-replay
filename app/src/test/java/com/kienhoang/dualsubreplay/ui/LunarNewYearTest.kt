package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LunarNewYearTest {
    @Test fun onlyVietnameseChineseAndKoreanHaveALunarNewYear() {
        assertEquals("vi", lunarNewYearCulture("vi"))
        assertEquals("zh", lunarNewYearCulture("zh-CN"))
        assertEquals("zh", lunarNewYearCulture("zh-TW"))
        assertEquals("zh", lunarNewYearCulture("yue"))
        assertEquals("ko", lunarNewYearCulture("ko"))
        assertNull(lunarNewYearCulture("ja"))
        assertNull(lunarNewYearCulture("en"))
        assertNull(lunarNewYearCulture("auto"))
        assertNull(lunarNewYearCulture(null))
    }

    @Test fun theNativeLanguageComesFirstThenTheOneBeingLearned() {
        assertEquals("vi", lunarNewYearCultureFor("vi", "ko"))
        assertEquals("ko", lunarNewYearCultureFor("en", "ko"))
        assertNull(lunarNewYearCultureFor("en", "auto"))
        assertEquals("vi", lunarNewYearCultureFor("en", "ja", phoneLanguage = "vi"))
        assertEquals("ko", lunarNewYearCultureFor("en", "ko", phoneLanguage = "vi"))
        assertNull(lunarNewYearCultureFor("en", "ja", phoneLanguage = "fr"))
    }

    @Test fun eachCultureGetsItsOwnDay() {
        assertEquals(LocalDate.of(2027, 2, 6), lunarNewYearDay(2027, "vi"))
        assertEquals(LocalDate.of(2027, 2, 6), lunarNewYearDay(2027, "zh"))
        assertEquals(LocalDate.of(2027, 2, 7), lunarNewYearDay(2027, "ko"))
        assertEquals(LocalDate.of(2028, 1, 26), lunarNewYearDay(2028, "vi"))
        assertEquals(LocalDate.of(2030, 2, 2), lunarNewYearDay(2030, "vi"))
        assertEquals(LocalDate.of(2030, 2, 3), lunarNewYearDay(2030, "zh"))
        assertNull(lunarNewYearDay(2027, null))
    }

    @Test fun theHolidayIsTheFirstThreeDays() {
        assertFalse(isLunarNewYear(LocalDate.of(2027, 2, 5), "vi"))
        assertTrue(isLunarNewYear(LocalDate.of(2027, 2, 6), "vi"))
        assertTrue(isLunarNewYear(LocalDate.of(2027, 2, 8), "vi"))
        assertFalse(isLunarNewYear(LocalDate.of(2027, 2, 9), "vi"))
        // Korea's days start a day later in 2027.
        assertFalse(isLunarNewYear(LocalDate.of(2027, 2, 6), "ko"))
        assertTrue(isLunarNewYear(LocalDate.of(2027, 2, 9), "ko"))
        assertFalse(isLunarNewYear(LocalDate.of(2027, 2, 6), null))
    }

    @Test fun theTableRunsWellIntoTheFuture() {
        assertTrue(LUNAR_NEW_YEAR_LAST_YEAR >= 2050)
        assertFalse(isLunarNewYear(LocalDate.of(LUNAR_NEW_YEAR_LAST_YEAR + 1, 2, 1), "vi"))
    }
}
