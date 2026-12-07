package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.translation.languagesToDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TranslationModelPreloadTest {
    // Owner decision 2026-12-07: offline languages download only when Google fails, the user picks
    // "On this device only", or taps Download, so new installs keep 30-60 MB per language free.
    @Test fun offlineLanguagesAreNotPreloadedByDefault() {
        assertFalse(DualSubUiState().preloadModelsEnabled)
    }

    // The status line names only the languages that still need a download; English is built in.
    @Test fun downloadStatusNamesOnlyMissingLanguages() {
        assertEquals(listOf("ja", "vi"), languagesToDownload("ja", "vi", downloaded = emptySet()))
        assertEquals(listOf("fr"), languagesToDownload("fr", "vi", downloaded = setOf("vi")))
        assertEquals(listOf("ja"), languagesToDownload("ja", "en", downloaded = emptySet()))
        assertEquals(emptyList<String>(), languagesToDownload("de", "vi", downloaded = setOf("de", "vi")))
    }
}
