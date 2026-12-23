package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AnkiConnectNotes
import com.kienhoang.dualsubreplay.data.AnkiDroidNotes
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.KnownWordsRepository
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Word learning → Hide translation on easy lines: easy lines play without it, and a pause shows it. */
class EasyLinesUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val composeRule = createComposeRule()

    private val segments =
        listOf(
            "I want to go home." to "Tôi muốn về nhà.",
            "The negotiations collapsed unexpectedly." to "Cuộc đàm phán đổ vỡ bất ngờ.",
            "We can't see the house." to "Chúng tôi không nhìn thấy ngôi nhà.",
        ).mapIndexed { index, (original, translated) ->
            SubtitleSegment(index.toLong(), index * 3_000L, index * 3_000L + 2_800L, original, translated)
        }

    private var state by mutableStateOf(
        DualSubUiState(
            activeVideoId = "easy_lines_test",
            segments = segments,
            currentIndex = 1,
            playbackPaused = false,
            resolvedSourceLanguage = "en",
            wordLearningEnabled = true,
        ),
    )

    private fun showPanel(level: EasyLineLevel) {
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val tools =
                remember {
                    StudyTools(
                        KnownWordsRepository(File(context.cacheDir, "known-words-easy-lines-test")),
                        AnkiDroidNotes(context),
                        AnkiConnectNotes.create(context),
                        scope,
                    ).apply {
                        settings = StudySettings(easyLines = level)
                        wordsLanguage = "en"
                    }
                }
            DualSubTheme {
                CompositionLocalProvider(LocalStudyTools provides tools) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(480.dp).testTag(PANEL),
                        color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                    ) {
                        Box(Modifier.fillMaxWidth()) {
                            TranslatedSubtitleTimeline(state, onWordClick = {}, onReplay = {})
                        }
                    }
                }
            }
        }
    }

    private fun waitUntilGone(text: String) =
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    @Test
    fun easyLinesPlayWithoutTheirTranslationAndAPauseShowsIt() {
        LearnerData.useAssets(context.assets)
        assertTrue("English word levels did not load", EnglishMorphology.awaitReady())
        showPanel(EasyLineLevel.B1)
        waitUntilGone("Tôi muốn về nhà.")
        waitUntilGone("Chúng tôi không nhìn thấy ngôi nhà.")
        composeRule.onNodeWithText("I want to go home.").assertIsDisplayed()
        composeRule.onNodeWithText("Cuộc đàm phán đổ vỡ bất ngờ.").assertIsDisplayed()
        saveUiEvidence("easy-lines-playing", composeRule.onNodeWithTag(PANEL).captureToImage())

        composeRule.runOnIdle { state = state.copy(playbackPaused = true) }
        composeRule.onNodeWithText("Tôi muốn về nhà.").assertIsDisplayed()
        composeRule.onNodeWithText("Chúng tôi không nhìn thấy ngôi nhà.").assertIsDisplayed()
        saveUiEvidence("easy-lines-paused", composeRule.onNodeWithTag(PANEL).captureToImage())
    }

    @Test
    fun everyTranslationShowsWhileItIsOff() {
        showPanel(EasyLineLevel.OFF)
        segments.forEach { composeRule.onNodeWithText(it.translatedText!!).assertIsDisplayed() }
    }

    private companion object {
        const val PANEL = "easy_lines_panel"
    }
}
