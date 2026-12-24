package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

/** The gliding highlight and the short panel title (owner picks 2026-12-24), on synthetic lines. */
class PlayingLineGlideUiTest {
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

    private var state by mutableStateOf(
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
        ),
    )

    private fun row(description: String): List<Rect> =
        compose
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .sortedBy { it.top }

    private fun string(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test fun theHighlightCrossesTheGapToTheNextLine() {
        compose.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(520.dp)) { SubtitleTimeline(state, onReplay = {}) }
            }
        }
        compose.waitForIdle()
        val first = row(string(R.string.player_active_subtitle)).single()
        val second = row(string(R.string.player_subtitle)).first()
        val gapX = first.center.x.toInt()
        val gapY = ((first.bottom + second.top) / 2).toInt()

        fun gapColor(): Color = compose.onRoot().captureToImage().toPixelMap()[gapX, gapY]
        val panel = gapColor()

        compose.mainClock.autoAdvance = false
        state = state.copy(currentIndex = 1)
        compose.mainClock.advanceTimeBy(PLAYING_LINE_GLIDE_MILLIS / 2L)
        // A fade never touches the space between two rows; the sliding box passes over it.
        assertNotEquals("the box is on its way over the gap", panel, gapColor())
        compose.mainClock.advanceTimeBy(PLAYING_LINE_GLIDE_MILLIS * 2L)
        assertEquals("the box has arrived", panel, gapColor())

        // Two lines further is a jump: it fades, and the gap under the new line stays the panel's.
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        state = state.copy(currentIndex = 0)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        state = state.copy(currentIndex = 2)
        compose.mainClock.advanceTimeBy(PLAYING_LINE_GLIDE_MILLIS / 2L)
        assertEquals("a jump fades", panel, gapColor())
        compose.mainClock.autoAdvance = true
    }

    @Test fun panelTitleAndGlideOnDarkTheme() = panelClip("dark")

    @Test fun panelTitleAndGlideOnLightTheme() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
        val previous = prefs.getString(APP_COLOR_THEME_PREFERENCE, null)
        prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, "light").commit()
        try {
            panelClip("light")
        } finally {
            prefs
                .edit()
                .apply { if (previous == null) remove(APP_COLOR_THEME_PREFERENCE) else putString(APP_COLOR_THEME_PREFERENCE, previous) }
                .commit()
        }
    }

    private fun panelClip(theme: String) {
        compose.setContent {
            DualSubTheme {
                SideSubtitlePanel(state, Modifier.fillMaxSize(), onHide = {}, onSettings = {}, onRetry = {}, onReplay = {})
            }
        }
        compose.onNodeWithText("English  →  Vietnamese").assertIsDisplayed()
        saveUiMotion("playing-line-glide-$theme", compose, durationMs = 400) { state = state.copy(currentIndex = 1) }
        saveUiEvidence("subtitle-panel-short-title-$theme")
    }
}
