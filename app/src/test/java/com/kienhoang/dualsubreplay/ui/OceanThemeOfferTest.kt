package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** New colors for new installs only (owner request 2026-12-15): an earlier install keeps its colors and is offered Ocean once. */
class OceanThemeOfferTest {
    private fun earlierInstall(vararg stored: Pair<String, Any>) = MemoryPreferences(mapOf("onboarding_completed" to true, *stored))

    private fun theme(preferences: MemoryPreferences) = storedAppColorTheme(preferences.getString(APP_COLOR_THEME_PREFERENCE, null))

    private fun box(preferences: MemoryPreferences) =
        storedSubtitleBoxBackgroundKey(preferences.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, null))

    @Test
    fun aNewInstallGetsOceanAndTheMatchingBox() {
        val preferences = MemoryPreferences()
        keepColorsForEarlierInstall(preferences)
        assertEquals(AppColorThemeOption.OCEAN, theme(preferences))
        assertEquals(SubtitleBoxBackgroundOption.APP_THEME.key, box(preferences))
        assertFalse(oceanOfferPending(preferences))
        assertTrue(preferences.getBoolean(COLOR_DEFAULTS_CHECKED_PREFERENCE, false))
    }

    @Test
    fun anEarlierInstallKeepsTheDeepTealItHad() {
        val preferences = earlierInstall()
        keepColorsForEarlierInstall(preferences)
        assertEquals(AppColorThemeOption.DEEP_TEAL, theme(preferences))
        assertEquals(SubtitleBoxBackgroundOption.DEEP_TEAL.key, box(preferences))
        assertTrue(oceanOfferPending(preferences))
    }

    @Test
    fun anEarlierInstallKeepsWhatItPicked() {
        val preferences =
            earlierInstall(APP_COLOR_THEME_PREFERENCE to "plum", SUBTITLE_BOX_BACKGROUND_PREFERENCE to "black")
        keepColorsForEarlierInstall(preferences)
        assertEquals(AppColorThemeOption.PLUM, theme(preferences))
        assertEquals("black", box(preferences))
        assertTrue(oceanOfferPending(preferences))
        assertFalse(preferences.getBoolean(OCEAN_OFFER_KEPT_BOX_PREFERENCE, true))
    }

    @Test
    fun anEarlierInstallAlreadyOnOceanIsNotAsked() {
        val preferences = earlierInstall(APP_COLOR_THEME_PREFERENCE to "ocean")
        keepColorsForEarlierInstall(preferences)
        assertEquals(AppColorThemeOption.OCEAN, theme(preferences))
        assertFalse(oceanOfferPending(preferences))
    }

    @Test
    fun theCheckRunsOncePerInstall() {
        val preferences = MemoryPreferences()
        keepColorsForEarlierInstall(preferences)
        // Setup finished after the check: a new install, so it stays on the new defaults.
        preferences.edit().putBoolean("onboarding_completed", true).commit()
        keepColorsForEarlierInstall(preferences)
        assertEquals(AppColorThemeOption.OCEAN, theme(preferences))
        assertFalse(oceanOfferPending(preferences))

        val earlier = earlierInstall()
        keepColorsForEarlierInstall(earlier)
        answerOceanOffer(earlier)
        earlier.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
        keepColorsForEarlierInstall(earlier)
        assertNull(earlier.getString(APP_COLOR_THEME_PREFERENCE, null))
        assertFalse(oceanOfferPending(earlier))
    }

    @Test
    fun tryItSwitchesToOceanAndUndoPutsEverythingBack() {
        val preferences = earlierInstall()
        keepColorsForEarlierInstall(preferences)
        val before = tryOcean(preferences)
        assertEquals(AppColorThemeOption.OCEAN, theme(preferences))
        assertEquals(SubtitleBoxBackgroundOption.APP_THEME.key, box(preferences))
        assertFalse(oceanOfferPending(preferences))
        undoOcean(preferences, before)
        assertEquals(AppColorThemeOption.DEEP_TEAL, theme(preferences))
        assertEquals(SubtitleBoxBackgroundOption.DEEP_TEAL.key, box(preferences))
        // Answered: Undo doesn't bring the card back.
        assertFalse(oceanOfferPending(preferences))
    }

    @Test
    fun tryItLeavesABoxThePersonPicked() {
        val preferences = earlierInstall(SUBTITLE_BOX_BACKGROUND_PREFERENCE to "deep_teal")
        keepColorsForEarlierInstall(preferences)
        tryOcean(preferences)
        assertEquals(AppColorThemeOption.OCEAN, theme(preferences))
        assertEquals(SubtitleBoxBackgroundOption.DEEP_TEAL.key, box(preferences))
    }

    @Test
    fun notNowKeepsTheColorsAndNeverAsksAgain() {
        val preferences = earlierInstall()
        keepColorsForEarlierInstall(preferences)
        answerOceanOffer(preferences)
        assertFalse(oceanOfferPending(preferences))
        assertEquals(AppColorThemeOption.DEEP_TEAL, theme(preferences))
        keepColorsForEarlierInstall(preferences)
        assertFalse(oceanOfferPending(preferences))
    }

    @Test
    fun pickingAThemeInSettingsOnlyAnswersAWaitingCard() {
        val fresh = MemoryPreferences()
        answerOceanOffer(fresh)
        assertNull(fresh.getString(OCEAN_OFFER_PREFERENCE, null))
        val source = File("src/main/java/com/kienhoang/dualsubreplay/ui/AppearanceCustomizationSettings.kt").readText()
        assertTrue("a theme picked in settings answers the Ocean card", "answerOceanOffer(preferences)" in source)
    }

    @Test
    fun resettingColorsHidesTheCard() {
        val preferences = earlierInstall()
        keepColorsForEarlierInstall(preferences)
        preferences.edit().apply { RESETTABLE_COLOR_PREFERENCES.forEach { remove(it) } }.commit()
        assertFalse(oceanOfferPending(preferences))
    }

    @Test
    fun theCheckRunsBeforeAnyScreen() {
        val source = File("src/main/java/com/kienhoang/dualsubreplay/DualSubApplication.kt").readText()
        val onCreate = source.substringAfter("override fun onCreate()").substringBefore("\n    }")
        assertTrue("DualSubApplication.onCreate runs keepColorsForEarlierInstall", "keepColorsForEarlierInstall(" in onCreate)
    }
}
