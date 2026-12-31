package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.TRADITIONAL_CHINESE
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Google's credit shows by the lines its translator on the phone made, and only there. */
class TranslationCreditTest {
    private val translated = listOf(SubtitleSegment(1, 0, 1_000, "Good morning.", "Chào buổi sáng."))
    private val onDevice = DualSubUiState(segments = translated, translationEngine = TranslationEngine.ON_DEVICE)

    @Test
    fun linesTranslatedOnThePhoneAreCredited() {
        assertTrue(onDevice.showsOnDeviceTranslations())
        assertTrue(DualSubUiState(liveTranslated = "Chào", translationEngine = TranslationEngine.ON_DEVICE).showsOnDeviceTranslations())
        // The phone's translator standing in for Google's site.
        assertTrue(onDevice.copy(translationEngine = TranslationEngine.GOOGLE_WEB, onDeviceFallback = true).showsOnDeviceTranslations())
        // Traditional Chinese still uses ML Kit Simplified Chinese before HanLP script conversion.
        assertTrue(onDevice.copy(resolvedSourceLanguage = "en", targetLanguage = TRADITIONAL_CHINESE).showsOnDeviceTranslations())
        // Pivoting Japanese -> English (ML Kit) -> Azerbaijani (Bergamot) still involves ML Kit.
        assertTrue(onDevice.copy(resolvedSourceLanguage = "ja", targetLanguage = "az").showsOnDeviceTranslations())
    }

    @Test
    fun otherLinesAreNot() {
        assertFalse(onDevice.copy(translationEngine = TranslationEngine.GOOGLE_WEB).showsOnDeviceTranslations())
        assertFalse(onDevice.copy(segments = translated.map { it.copy(translatedText = null) }).showsOnDeviceTranslations())
        val fallback = onDevice.copy(translationEngine = TranslationEngine.GOOGLE_WEB, onDeviceFallback = true)
        assertFalse(fallback.copy(youTubeTranslationFallback = true).showsOnDeviceTranslations())
        assertFalse(onDevice.copy(translatedVisibility = CaptionVisibility.NEVER).showsOnDeviceTranslations())
        // Direct Mozilla Bergamot pairs do not call Google ML Kit.
        assertFalse(onDevice.copy(resolvedSourceLanguage = "en", targetLanguage = "az").showsOnDeviceTranslations())
        assertFalse(onDevice.copy(resolvedSourceLanguage = "az", targetLanguage = "en").showsOnDeviceTranslations())
        assertFalse(onDevice.copy(resolvedSourceLanguage = "az", targetLanguage = "sr").showsOnDeviceTranslations())
    }
}
