package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner request 2026-12-13 (spec docs/specs/2026-12-13-default-text-size-and-phone-language.md): Text size and
 * Fullscreen text size start at 120% unless the user saved a size, and "Your native language" starts on the
 * phone's language, with English when the phone's language can't be used or nothing is picked.
 */
class DefaultTextSizeAndNativeLanguageTest {
    @Test fun newInstallGets120PercentText() {
        val state = load(MemoryPreferences())
        assertEquals(1.2f, DEFAULT_FONT_SCALE)
        assertEquals(DEFAULT_FONT_SCALE, state.fontScale)
        // Fullscreen follows Text size until it is set, so it is 120% too.
        assertNull(state.fullscreenFontScale)
        assertEquals(DEFAULT_FONT_SCALE, state.fullscreenTextScale())
    }

    @Test fun savedTextSizesAreKept() {
        // A saved 100% is the user's own choice, not an old default.
        val state = load(MemoryPreferences(mapOf("font_scale" to 1f, FULLSCREEN_FONT_SCALE_PREFERENCE to 1f)))
        assertEquals(1f, state.fontScale)
        assertEquals(1f, state.fullscreenTextScale())

        val onlyFullscreen = load(MemoryPreferences(mapOf(FULLSCREEN_FONT_SCALE_PREFERENCE to 1.6f)))
        assertEquals(DEFAULT_FONT_SCALE, onlyFullscreen.fontScale)
        assertEquals(1.6f, onlyFullscreen.fullscreenTextScale())

        val onlyText = load(MemoryPreferences(mapOf("font_scale" to 0.9f)))
        assertEquals(0.9f, onlyText.fontScale)
        assertEquals(0.9f, onlyText.fullscreenTextScale())
    }

    @Test fun resetGoesBackTo120PercentAndThePhoneLanguage() {
        val preferences = MemoryPreferences(mapOf("font_scale" to 1f, "target_language" to "ja", "onboarding_completed" to true))
        val store = AppSettingsStore(preferences) { listOf("es-MX") }
        val reset = store.resetStateDefaults(DualSubUiState(fontScale = 1f, fullscreenFontScale = 1.5f, targetLanguage = "ja"))
        assertEquals(DEFAULT_FONT_SCALE, reset.fontScale)
        assertNull(reset.fullscreenFontScale)
        assertEquals("es", reset.targetLanguage)

        store.clearAllResettable()
        val reloaded = load(preferences, listOf("es-MX"))
        assertEquals(DEFAULT_FONT_SCALE, reloaded.fontScale)
        assertEquals("es", reloaded.targetLanguage)
    }

    @Test fun phoneLanguagePicksTheNativeLanguage() {
        assertEquals("vi", phoneNativeLanguage(listOf("vi-VN")))
        assertEquals("ja", phoneNativeLanguage(listOf("ja-JP")))
        assertEquals("pt", phoneNativeLanguage(listOf("pt-BR")))
        assertEquals("es", phoneNativeLanguage(listOf("es-419")))
        assertEquals("zh", phoneNativeLanguage(listOf("zh-Hans-CN")))
        assertEquals("zh-TW", phoneNativeLanguage(listOf("zh-Hant-TW")))
        assertEquals("zh-TW", phoneNativeLanguage(listOf("zh-HK")))
        assertEquals("he", phoneNativeLanguage(listOf("iw-IL")))
        assertEquals("id", phoneNativeLanguage(listOf("in_ID")))
        assertEquals("tl", phoneNativeLanguage(listOf("fil-PH")))
        assertEquals("no", phoneNativeLanguage(listOf("nb-NO")))
    }

    @Test fun unknownPhoneLanguageFallsBackToEnglish() {
        assertEquals("en", phoneNativeLanguage(emptyList()))
        assertEquals("en", phoneNativeLanguage(listOf("")))
        assertEquals("en", phoneNativeLanguage(listOf("tlh-001")))
        // The next of the phone's languages is used before English.
        assertEquals("fr", phoneNativeLanguage(listOf("tlh", "fr-CA", "de-DE")))
    }

    @Test fun newInstallTranslatesToThePhoneLanguage() {
        assertEquals("ko", load(MemoryPreferences(), listOf("ko-KR")).targetLanguage)
        assertEquals("en", load(MemoryPreferences(), listOf("xx-YY")).targetLanguage)
    }

    @Test fun existingUsersKeepTheirTranslateTo() {
        assertEquals("ja", load(MemoryPreferences(mapOf("target_language" to "ja")), listOf("ko")).targetLanguage)
        // Finished or skipped first launch before, never saved a language: the app showed Vietnamese, so it stays.
        val legacy = MemoryPreferences(mapOf("onboarding_completed" to true))
        assertEquals(LEGACY_DEFAULT_TARGET_LANGUAGE, load(legacy, listOf("ko")).targetLanguage)
    }

    @Test fun skipKeepsTheShownLanguageOrEnglish() {
        val preferences = MemoryPreferences()
        val store = AppSettingsStore(preferences) { listOf("de-DE") }
        store.saveSkippedOnboarding("de")
        assertEquals("de", store.savedTargetLanguage())

        store.saveSkippedOnboarding(null)
        assertEquals("en", store.savedTargetLanguage())

        store.saveSkippedOnboarding("not-a-language")
        assertEquals("en", store.savedTargetLanguage())

        // After Skip the next start reads the saved language, not the legacy Vietnamese.
        store.saveSkippedOnboarding(null)
        preferences.edit().putBoolean("onboarding_completed", true).apply()
        assertEquals("en", load(preferences, listOf("de-DE")).targetLanguage)
    }

    @Test fun learningLanguageStartsOnEnglishForNonEnglishSpeakers() {
        assertEquals("en", suggestedLearningLanguage("vi"))
        assertEquals("en", suggestedLearningLanguage("zh-TW"))
        assertNull(suggestedLearningLanguage("en"))
        assertNull(suggestedLearningLanguage(null))
    }

    @Test fun initialTargetLanguageRules() {
        assertEquals("fr", initialTargetLanguage("fr", onboardingCompleted = true) { "en" })
        assertEquals("vi", initialTargetLanguage(null, onboardingCompleted = true) { "en" })
        assertEquals("vi", initialTargetLanguage("??", onboardingCompleted = true) { "en" })
        assertEquals("en", initialTargetLanguage(null, onboardingCompleted = false) { "en" })
        assertEquals("th", initialTargetLanguage(null, onboardingCompleted = false) { "th" })
    }

    private fun load(
        preferences: SharedPreferences,
        phoneLanguages: List<String> = emptyList(),
    ): DualSubUiState =
        AppSettingsStore(preferences) { phoneLanguages }.loadInitialState("https://m.youtube.com/", BrowserTabs())
}
