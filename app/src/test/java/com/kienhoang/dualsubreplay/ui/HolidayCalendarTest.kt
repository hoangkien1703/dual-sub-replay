package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HolidayCalendarTest {
    private val newYear2027 = LocalDate.of(2027, 1, 1)
    private val christmas2026 = LocalDate.of(2026, 12, 25)
    private val tet2027 = LocalDate.of(2027, 2, 6)
    private val anHourAgo = 60L * 60 * 1000

    @Test fun theFirstOpenOnNewYearsDayGetsTheBigEffectAndBanner() {
        assertEquals(HolidayShow(HolidayDay.NEW_YEAR, big = true, year = 2027), holidayShowOnOpen(newYear2027, emptySet(), null))
    }

    @Test fun laterOpensOnNewYearsDayGetSimpleFireworks() {
        val shown = setOf(HolidayDay.NEW_YEAR.bigKey(2027))
        assertEquals(HolidayShow(HolidayDay.NEW_YEAR, big = false, year = 2027), holidayShowOnOpen(newYear2027, shown, null))
        assertEquals(HolidayShow(HolidayDay.NEW_YEAR, big = false, year = 2027), holidayShowOnOpen(newYear2027, shown, anHourAgo))
    }

    @Test fun aQuickSwitchOrTurnOfThePhoneShowsNothing() {
        val shown = setOf(HolidayDay.NEW_YEAR.bigKey(2027))
        assertNull(holidayShowOnOpen(newYear2027, shown, 5_000L))
        assertNull(holidayShowOnOpen(newYear2027, shown, HOLIDAY_OPEN_GAP_MS - 1))
    }

    @Test fun theBigEffectWaitsForTheFirstOpenWithinJanuaryFirstToThird() {
        assertEquals(true, holidayShowOnOpen(LocalDate.of(2027, 1, 3), emptySet(), null)?.big)
        assertEquals(false, holidayShowOnOpen(LocalDate.of(2027, 1, 2), setOf(HolidayDay.NEW_YEAR.bigKey(2027)), null)?.big)
        assertNull(holidayShowOnOpen(LocalDate.of(2027, 1, 4), emptySet(), null))
    }

    @Test fun theBigEffectComesBackEachYear() {
        val shown = setOf(HolidayDay.NEW_YEAR.bigKey(2027))
        assertEquals(true, holidayShowOnOpen(LocalDate.of(2028, 1, 1), shown, null)?.big)
    }

    @Test fun christmasDayShowsItsBigEffectOnceThenLightSnow() {
        assertEquals(HolidayShow(HolidayDay.CHRISTMAS, big = true, year = 2026), holidayShowOnOpen(christmas2026, emptySet(), null))
        val shown = setOf(HolidayDay.CHRISTMAS.bigKey(2026))
        assertEquals(HolidayShow(HolidayDay.CHRISTMAS, big = false, year = 2026), holidayShowOnOpen(christmas2026, shown, anHourAgo))
        assertNull(holidayShowOnOpen(christmas2026, shown, 5_000L))
    }

    @Test fun christmasEveGetsOnlyLightSnowAndBoxingDayStillGetsTheBigOne() {
        assertEquals(false, holidayShowOnOpen(LocalDate.of(2026, 12, 24), emptySet(), null)?.big)
        assertEquals(true, holidayShowOnOpen(LocalDate.of(2026, 12, 26), emptySet(), null)?.big)
        val shown = setOf(HolidayDay.CHRISTMAS.bigKey(2026))
        assertEquals(false, holidayShowOnOpen(LocalDate.of(2026, 12, 26), shown, anHourAgo)?.big)
        assertNull(holidayShowOnOpen(LocalDate.of(2026, 12, 23), emptySet(), null))
        assertNull(holidayShowOnOpen(LocalDate.of(2026, 12, 27), emptySet(), null))
    }

    @Test fun ordinaryDaysShowNothing() {
        assertNull(holidayShowOnOpen(LocalDate.of(2027, 1, 4), emptySet(), null))
        assertNull(holidayShowOnOpen(LocalDate.of(2027, 7, 4), emptySet(), null, lunarCulture = "vi"))
    }

    @Test fun lunarNewYearShowsOnlyForItsCultures() {
        assertNull(holidayShowOnOpen(tet2027, emptySet(), null))
        assertNull(holidayShowOnOpen(tet2027, emptySet(), null, lunarCulture = lunarNewYearCultureFor("en", "es")))
        assertEquals(
            HolidayShow(HolidayDay.LUNAR_NEW_YEAR, big = true, year = 2027, culture = "vi"),
            holidayShowOnOpen(tet2027, emptySet(), null, lunarCulture = "vi"),
        )
        val shown = setOf(HolidayDay.LUNAR_NEW_YEAR.bigKey(2027))
        assertEquals(false, holidayShowOnOpen(tet2027, shown, null, lunarCulture = "zh")?.big)
        // Korea's new moon falls a day later in 2027.
        assertNull(holidayShowOnOpen(tet2027, emptySet(), null, lunarCulture = "ko"))
        assertEquals(true, holidayShowOnOpen(LocalDate.of(2027, 2, 7), emptySet(), null, lunarCulture = "ko")?.big)
        // The first open within the first three days gets the big effect.
        assertEquals(true, holidayShowOnOpen(LocalDate.of(2027, 2, 8), emptySet(), null, lunarCulture = "vi")?.big)
        assertNull(holidayShowOnOpen(LocalDate.of(2027, 2, 9), emptySet(), null, lunarCulture = "vi"))
    }

    @Test fun onlyThisYearsAndLastYearsKeysAreKept() {
        val keys = setOf("new-year-2025", "christmas-2026", "new-year-2027", "lunar-new-year-2027", "junk")
        assertEquals(setOf("christmas-2026", "new-year-2027", "lunar-new-year-2027"), keptHolidayKeys(keys, 2027))
    }

    @Test fun simpleEffectsEndWithinThreeSecondsAndBigOnesWithinSix() {
        listOf(HolidayDay.NEW_YEAR, HolidayDay.CHRISTMAS, HolidayDay.LUNAR_NEW_YEAR).forEach { day ->
            assertTrue(day.id, holidayEffectDurationMs(HolidayShow(day, big = false, year = 2027)) <= SIMPLE_EFFECT_MAX_MS)
            assertTrue(day.id, holidayEffectDurationMs(HolidayShow(day, big = true, year = 2027)) <= 6_000L)
        }
        // Every light snowflake has started well before the fade at the end.
        assertTrue(fallingFlakes(count = LIGHT_SNOW_FLAKES, maxDelayMs = LIGHT_SNOW_MAX_DELAY_MS).all { it.delayMs < 1_000L })
    }

    @Test fun effectsAreShortAndTheBigOneIsLonger() {
        val big = holidayEffectDurationMs(HolidayShow(HolidayDay.NEW_YEAR, big = true, year = 2027))
        val small = holidayEffectDurationMs(HolidayShow(HolidayDay.NEW_YEAR, big = false, year = 2027))
        assertTrue(small < big)
        assertTrue("the big fireworks end within 6 s", big <= 6_000L)
        assertEquals(SNOW_DURATION_MS, holidayEffectDurationMs(HolidayShow(HolidayDay.CHRISTMAS, big = true, year = 2026)))
        assertEquals(LIGHT_SNOW_DURATION_MS, holidayEffectDurationMs(HolidayShow(HolidayDay.CHRISTMAS, big = false, year = 2026)))
        assertTrue(holidayEffectDurationMs(HolidayShow(HolidayDay.LUNAR_NEW_YEAR, big = true, year = 2027)) <= SNOW_DURATION_MS)
    }

    @Test fun fireworksStayOnScreenAndAreTheSameEachTime() {
        assertEquals(fireworkShow(big = true), fireworkShow(big = true))
        assertTrue(fireworkShow(big = true).size > fireworkShow(big = false).size)
        (fireworkShow(big = true) + fireworkShow(big = false)).forEach { firework ->
            assertTrue(firework.x in 0f..1f && firework.y in 0f..0.5f && firework.startX in 0f..1f)
            assertTrue(firework.radius in 0.1f..0.3f)
            assertTrue("rockets climb before they burst", firework.riseMs > 0 && firework.burstMs < firework.endMs)
            assertTrue(firework.sparks.size >= 30)
        }
        val willows = fireworkShow(big = true).filter { it.shape == FireworkShape.WILLOW }
        assertTrue("the big show has gold willows", willows.isNotEmpty() && willows.all { it.colorIndex == GOLD })
        assertTrue("simple fireworks end within 3 s", fireworkShow(big = false).maxOf { it.endMs } <= SIMPLE_EFFECT_MAX_MS)
        assertEquals(70, fallingFlakes().size)
        assertEquals(LIGHT_SNOW_FLAKES, fallingFlakes(count = LIGHT_SNOW_FLAKES).size)
        assertFalse(fallingFlakes() == fallingFlakes(PETAL_SEED))
    }

    @Test fun testDatesCoverEachHolidayOfTheComingSeason() {
        val dates = holidayTestDates(LocalDate.of(2026, 12, 14), null)
        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 24),
                LocalDate.of(2026, 12, 25),
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 2, 6),
            ),
            dates,
        )
        assertEquals(dates, holidayTestDates(LocalDate.of(2027, 1, 20), null))
        assertEquals(LocalDate.of(2027, 2, 7), holidayTestDates(LocalDate.of(2026, 12, 14), "ko").last())
        dates.forEach { date -> assertTrue("$date", holidayDayOn(date, HOLIDAY_TEST_LUNAR_CULTURE) != null) }
    }
}
