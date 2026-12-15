package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Flat subtitle lines for new installs only (owner pick 2026-12-15): an earlier install keeps its boxes. */
class FlatLinesDefaultTest {
    @Test
    fun aNewInstallGetsFlatLines() {
        val preferences = MemoryPreferences()
        keepBoxedLinesForEarlierInstall(preferences)
        assertTrue(readFlatSubtitleLines(preferences))
        assertFalse(preferences.contains(FLAT_SUBTITLE_LINES_PREFERENCE))
        assertTrue(preferences.getBoolean(FLAT_LINES_DEFAULT_CHECKED_PREFERENCE, false))
    }

    @Test
    fun anEarlierInstallKeepsItsBoxes() {
        val preferences = MemoryPreferences(mapOf("onboarding_completed" to true))
        keepBoxedLinesForEarlierInstall(preferences)
        assertFalse(readFlatSubtitleLines(preferences))
    }

    @Test
    fun anEarlierInstallKeepsWhatItPicked() {
        val preferences = MemoryPreferences(mapOf("onboarding_completed" to true, FLAT_SUBTITLE_LINES_PREFERENCE to true))
        keepBoxedLinesForEarlierInstall(preferences)
        assertTrue(readFlatSubtitleLines(preferences))
    }

    @Test
    fun theCheckRunsOncePerInstall() {
        val preferences = MemoryPreferences()
        keepBoxedLinesForEarlierInstall(preferences)
        // Finishing setup later doesn't turn a new install into an earlier one.
        preferences.edit().putBoolean("onboarding_completed", true).commit()
        keepBoxedLinesForEarlierInstall(preferences)
        assertTrue(readFlatSubtitleLines(preferences))
    }

    @Test
    fun resettingColorsGoesBackToFlatLines() {
        val preferences = MemoryPreferences(mapOf("onboarding_completed" to true))
        keepBoxedLinesForEarlierInstall(preferences)
        preferences.edit().remove(FLAT_SUBTITLE_LINES_PREFERENCE).commit()
        assertTrue(readFlatSubtitleLines(preferences))
    }

    @Test
    fun theCheckRunsBeforeAnyScreen() {
        val source = File("src/main/java/com/kienhoang/dualsubreplay/DualSubApplication.kt").readText()
        val onCreate = source.substringAfter("override fun onCreate()").substringBefore("\n    }")
        assertTrue(onCreate.contains("keepBoxedLinesForEarlierInstall(preferences)"))
    }
}
