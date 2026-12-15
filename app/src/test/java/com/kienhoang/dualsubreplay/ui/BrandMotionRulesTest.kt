package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** The rules behind the owner's 2026-12-15 motion picks (docs/specs/2026-12-15-motion-redesign.md). */
class BrandMotionRulesTest {
    @Test
    fun aWeekRunsFromMondayToSunday() {
        // 2026-12-14 is a Monday.
        assertEquals("2026-W51", isoWeek(LocalDate.of(2026, 12, 14)))
        assertEquals("2026-W51", isoWeek(LocalDate.of(2026, 12, 20)))
        assertEquals("2026-W52", isoWeek(LocalDate.of(2026, 12, 21)))
        // The first days of January can belong to the last week of the year before.
        assertEquals("2026-W53", isoWeek(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun theHopIsForTheFirstOpenOfEachWeekOnly() {
        assertEquals(AppOpenStyle.HOP_AND_SLIDE_DOWN, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = true))
        assertEquals(AppOpenStyle.SLIDE_DOWN, appOpenStyle(lastWeek = "2026-W51", thisWeek = "2026-W51", setupDone = true))
        // Someone updating from a version without the animation gets the reveal on their next open.
        assertEquals(AppOpenStyle.HOP_AND_SLIDE_DOWN, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = true))
    }

    @Test
    fun everyOtherOpenAndAFreshInstallGetThePlainSlide() {
        assertEquals(AppOpenStyle.SLIDE_DOWN, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = false))
        assertEquals(AppOpenStyle.SLIDE_DOWN, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = false))
    }

    @Test
    fun theLogoWaitsForTheFirstPageForTwoAndAHalfSecondsAtMost() {
        assertEquals(2_500L, appOpenWaitLeft(startedAt = 1_000L, now = 1_000L))
        assertEquals(1_000L, appOpenWaitLeft(startedAt = 1_000L, now = 2_500L))
        assertEquals(0L, appOpenWaitLeft(startedAt = 1_000L, now = 9_000L))
    }

    @Test
    fun theCoverStartsAboveTheScreenAndEndsBelowIt() {
        val width = 1080f
        val height = 2400f
        val feather = height * SLIDE_FEATHER_SHARE
        // At the start even the top corners are past the soft edge: the whole screen is cyan.
        val start = slideCoverEdge(height, 0f)
        assertTrue(slideCoverBoundary(0f, width, height, start) + feather / 2f <= 0f)
        // At the end even the lowest part of the soft edge, at the sides, is below the screen.
        val end = slideCoverEdge(height, 1f)
        assertTrue(slideCoverBoundary(0f, width, height, end) - feather / 2f >= height)
        assertTrue(slideCoverBoundary(width, width, height, end) - feather / 2f >= height)
        // The middle is the lowest point, so the app comes down in a curve.
        val mid = slideCoverEdge(height, 0.5f)
        assertTrue(slideCoverBoundary(width / 2f, width, height, mid) > slideCoverBoundary(0f, width, height, mid))
    }

    @Test
    fun theSapphireGrowsFromTheBottomLeftUntilItFillsTheScreen() {
        val diagonal = 2633f
        assertEquals(0f, bloomRadius(diagonal, 0f), 0.0001f)
        // At its end even the solid part reaches past the top-right corner, so the whole screen has the logo's ramp.
        assertTrue(bloomSolidRadius(diagonal, 1f) > diagonal)
        assertTrue(bloomRadius(diagonal, 0.5f) > bloomSolidRadius(diagonal, 0.5f))
        // It runs while the first page loads, and stays short so a fast open is not held up for long.
        assertTrue(BLOOM_MS in 400L..600L)
    }

    @Test
    fun theAppComesDownIntoPlaceAsTheLogoFades() {
        assertEquals(1f, slideContentDrop(0f), 0.0001f)
        assertEquals(0f, slideContentDrop(1f), 0.0001f)
        assertEquals(1f, slideLogoAlpha(0f), 0.0001f)
        assertEquals(0f, slideLogoAlpha(SLIDE_LOGO_OUT_SHARE), 0.0001f)
        assertEquals(1f - SLIDE_LOGO_SHRINK, slideLogoScale(1f), 0.0001f)
        // Owner test 2026-12-15: slower and smoother than the first build.
        assertTrue(SLIDE_MS >= 600L)
    }

    @Test
    fun theWeeklyHopGoesUpAndComesBackBeforeTheLightIsDone() {
        assertEquals(1f, hopScale(0f), 0.0001f)
        assertEquals(1f + HOP_GROWTH, hopScale(0.5f), 0.0001f)
        assertEquals(1f, hopScale(1f), 0.0001f)
        assertEquals(1f, hopShare(HOP_MS.toFloat() / LOGO_SWEEP_MS), 0.0001f)
    }

    @Test
    fun theLightStartsAndEndsOutsideTheLogo() {
        val diagonal = 400f
        assertTrue(sweepBandCenter(diagonal, 0f) < -diagonal / 2f)
        assertTrue(sweepBandCenter(diagonal, 1f) > diagonal / 2f)
        assertEquals(0f, sweepBandCenter(diagonal, 0.5f), 0.01f)
    }

    @Test
    fun theGreetingFollowsTheLanguageAndFallsBackToEnglish() {
        assertEquals("Xin chào, rất vui được gặp bạn", welcomeGreeting("vi"))
        assertEquals("Olá, muito prazer", welcomeGreeting("pt-BR"))
        assertEquals("你好，很高興認識你", welcomeGreeting("zh-TW"))
        assertEquals("你好，很高兴认识你", welcomeGreeting("zh-CN"))
        assertEquals("Hello, nice to meet you", welcomeGreeting("xx"))
        assertEquals("Hello, nice to meet you", welcomeGreeting(null))
    }

    @Test
    fun linesWithoutSpacesWriteThemselvesCharacterByCharacter() {
        assertEquals(listOf("Hello,", " nice", " to", " meet", " you"), greetingPieces("Hello, nice to meet you"))
        assertEquals(12, greetingPieces("こんにちは、はじめまして").size)
    }

    @Test
    fun screensUseTheSpringyButtons() {
        val buttons = "Button|TextButton|OutlinedButton|FilledTonalButton|IconButton|FilterChip"
        val material = Regex("""import androidx\.compose\.material3\.($buttons)\n""")
        val plain =
            File("src/main/java")
                .walkTopDown()
                .filter { it.extension == "kt" && it.name != "MotionButtons.kt" }
                .filter { material.containsMatchIn(it.readText()) }
                .map { it.name }
                .toList()
        assertEquals("Import these from ui/theme/MotionButtons.kt instead", emptyList<String>(), plain)
    }

    @Test
    fun theWelcomePageComesInTopToBottomAndSlowly() {
        val steps = WelcomeStep.entries
        // Owner test 2026-12-15: nothing may show before the pieces above it.
        assertEquals(
            listOf("LOGO", "FIRST_LINE", "SECOND_LINE", "TITLE", "INTRO", "NATIVE_FIELD", "LEARNING_FIELD", "BUTTONS"),
            steps.map { it.name },
        )
        steps.zipWithNext().forEach { (above, below) -> assertTrue("$below before $above", below.startMs > above.startMs) }
        // Slow enough to read as gliding: no piece takes less than 0.6 s.
        steps.forEach { assertTrue("$it too quick", it.durationMs >= 600) }
        // And the whole page is in within 3 s.
        assertTrue(steps.maxOf { it.startMs + it.durationMs } <= 3_000)
    }
}
