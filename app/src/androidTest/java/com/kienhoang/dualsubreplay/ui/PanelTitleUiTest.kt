package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Rule
import org.junit.Test

/** The short panel title (owner pick 2026-12-24), on synthetic lines. */
class PanelTitleUiTest {
    @get:Rule val compose = createComposeRule()

    private val lines =
        listOf(
            "Good morning, everyone." to "Chào buổi sáng mọi người.",
            "Today we are going to learn how to order coffee in a small cafe." to
                "Hôm nay chúng ta sẽ học cách gọi cà phê trong một quán nhỏ.",
            "Are you ready?" to "Bạn sẵn sàng chưa?",
            "Let's begin with the menu." to "Hãy bắt đầu với thực đơn.",
            "What would you like to drink?" to "Bạn muốn uống gì?",
            "A coffee with milk, please." to "Cho tôi một cà phê sữa.",
            "Anything else?" to "Còn gì nữa không?",
            "No, that is all." to "Không, vậy là đủ rồi.",
        )

    private val state =
        DualSubUiState(
            activeVideoId = "synthetic",
            segments =
                lines.mapIndexed { index, (original, translated) ->
                    SubtitleSegment(index.toLong(), index * 2_000L, index * 2_000L + 2_000L, original, translated)
                },
            currentIndex = 0,
            resolvedSourceLanguage = "en",
            loadedTrackId = "a.en",
            generatedCaptions = true,
            availableSourceLanguages = listOf(CaptionLanguage("en", "English (auto-generated)", "a.en", generated = true)),
            targetLanguage = "vi",
            wordHighlightEnabled = false,
            wordLearningEnabled = false,
        )

    @Test fun panelTitleOnDarkTheme() = showPanel("dark")

    @Test fun panelTitleOnLightTheme() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
        val previous = prefs.getString(APP_COLOR_THEME_PREFERENCE, null)
        prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, "light").commit()
        try {
            showPanel("light")
        } finally {
            prefs
                .edit()
                .apply { if (previous == null) remove(APP_COLOR_THEME_PREFERENCE) else putString(APP_COLOR_THEME_PREFERENCE, previous) }
                .commit()
        }
    }

    private fun showPanel(theme: String) {
        compose.setContent {
            DualSubTheme {
                SideSubtitlePanel(state, Modifier.fillMaxSize(), onHide = {}, onSettings = {}, onRetry = {}, onReplay = {})
            }
        }
        compose.onNodeWithText("English  →  Vietnamese").assertIsDisplayed()
        saveUiEvidence("subtitle-panel-short-title-$theme")
    }
}
