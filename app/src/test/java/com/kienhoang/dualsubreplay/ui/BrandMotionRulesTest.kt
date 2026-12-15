package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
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
    fun theLogoRevealIsForTheFirstOpenOfEachWeekOnly() {
        assertEquals(AppOpenStyle.LOGO_REVEAL, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = true))
        assertEquals(AppOpenStyle.ZOOM_THROUGH, appOpenStyle(lastWeek = "2026-W51", thisWeek = "2026-W51", setupDone = true))
        // Someone updating from a version without the animation gets the reveal on their next open.
        assertEquals(AppOpenStyle.LOGO_REVEAL, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = true))
    }

    @Test
    fun aFreshInstallGetsTheQuickAnimation() {
        assertEquals(AppOpenStyle.ZOOM_THROUGH, appOpenStyle(lastWeek = null, thisWeek = "2026-W51", setupDone = false))
        assertEquals(AppOpenStyle.ZOOM_THROUGH, appOpenStyle(lastWeek = "2026-W50", thisWeek = "2026-W51", setupDone = false))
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
}
