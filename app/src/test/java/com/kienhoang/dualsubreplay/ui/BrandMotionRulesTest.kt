package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    fun theSweepAndRevealIsForTheFirstOpenOfEachWeekOnly() {
        assertEquals(AppOpenStyle.SWEEP_REVEAL, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = true))
        assertEquals(AppOpenStyle.LIFT, appOpenStyle(lastWeek = "2026-W51", thisWeek = "2026-W51", setupDone = true))
        // Someone updating from a version without the animation gets the reveal on their next open.
        assertEquals(AppOpenStyle.SWEEP_REVEAL, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = true))
    }

    @Test
    fun everyOtherOpenAndAFreshInstallGetTheLift() {
        assertEquals(AppOpenStyle.LIFT, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = false))
        assertEquals(AppOpenStyle.LIFT, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = false))
    }

    @Test
    fun theLogoWaitsForTheFirstPageForTwoAndAHalfSecondsAtMost() {
        assertEquals(2_500L, appOpenWaitLeft(startedAt = 1_000L, now = 1_000L))
        assertEquals(1_000L, appOpenWaitLeft(startedAt = 1_000L, now = 2_500L))
        assertEquals(0L, appOpenWaitLeft(startedAt = 1_000L, now = 9_000L))
    }

    @Test
    fun theAppSettlesToFullSizeUnderTheLogo() {
        assertEquals(0.95f, liftContentScale(0f), 0.0001f)
        assertEquals(1f, liftContentScale(1f), 0.0001f)
        assertEquals(1.04f, revealContentScale(0f), 0.0001f)
        assertEquals(1f, revealContentScale(1f), 0.0001f)
        assertEquals(1f, revealIconAlpha(0f), 0.0001f)
        assertEquals(0f, revealIconAlpha(0.5f), 0.0001f)
    }

    @Test
    fun theRevealStartsAsTheLogoAndEndsPastEveryCorner() {
        val screen = Size(1080f, 2400f)
        val center = Offset(540f, 1200f)
        val start = revealHole(screen, center, logoSize = 300f, progress = 0f)
        assertEquals(300f, start.width, 0.01f)
        assertEquals(300f * LOGO_CORNER_SHARE, start.topLeftCornerRadius.x, 0.01f)
        val end = revealHole(screen, center, logoSize = 300f, progress = 1f)
        assertTrue(end.left < 0f && end.top < 0f && end.right > 1080f && end.bottom > 2400f)
        assertEquals(0f, end.topLeftCornerRadius.x, 0.01f)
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
