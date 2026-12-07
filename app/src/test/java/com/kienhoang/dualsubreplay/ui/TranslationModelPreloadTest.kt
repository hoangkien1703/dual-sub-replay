package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Test

class TranslationModelPreloadTest {
    // Owner decision 2026-12-07: offline languages download only when Google fails, the user picks
    // "On this device only", or taps Download, so new installs keep 30-60 MB per language free.
    @Test fun offlineLanguagesAreNotPreloadedByDefault() {
        assertFalse(DualSubUiState().preloadModelsEnabled)
    }
}
