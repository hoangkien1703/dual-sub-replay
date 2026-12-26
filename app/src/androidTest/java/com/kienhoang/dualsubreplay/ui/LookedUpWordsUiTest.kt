package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnkiConnectNotes
import com.kienhoang.dualsubreplay.data.AnkiDroidNotes
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.KnownWordsRepository
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.LookedUpWordsRepository
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Word learning → Mark looked-up words (Discussion #81, lion737, 2026-12-10). */
class LookedUpWordsUiTest {
    // Temporary CI samples. Each gets its own JUnit fixture and independently reported result.
    @Test
    fun sampleA02() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA03() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA04() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA05() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA06() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA07() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA08() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA09() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA10() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA11() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA12() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA13() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA14() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA15() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA16() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA17() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA18() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA19() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleA20() = nothingIsCountedWhileTheSettingIsOff()

    @Test
    fun sampleB02() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB03() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB04() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB05() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB06() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB07() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB08() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB09() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB10() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB11() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB12() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB13() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB14() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB15() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB16() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB17() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB18() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB19() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    @Test
    fun sampleB20() = eachLookAtAWordCountsAndTheBarShowsTheCount()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val compose = createComposeRule()

    private val original = "I want to understand this idea."
    private val translated = "Tôi muốn hiểu ý tưởng này."
    private val directory = File(context.cacheDir, "looked-up-words-ui-test").apply { deleteRecursively() }
    private val lookups = LookedUpWordsRepository(directory)

    private fun show(markLookedUp: Boolean) {
        // SelectableSubtitleText clears the selection when the analyzer finishes loading.
        LearnerData.useAssets(context.assets)
        assertTrue("English morphology did not load", EnglishMorphology.awaitReady())
        val controller = PhraseSelectionController()
        controller.actions = PhraseActions(translate = { text, _ -> "nghĩa của $text" })
        compose.setContent {
            val scope = rememberCoroutineScope()
            val tools =
                remember {
                    StudyTools(
                        KnownWordsRepository(File(context.cacheDir, "known-words-looked-up-test")),
                        AnkiDroidNotes(context),
                        AnkiConnectNotes.create(context),
                        scope,
                        lookups = lookups,
                    ).apply {
                        settings = StudySettings(markLookedUpWords = markLookedUp)
                        wordsLanguage = "en"
                    }
                }
            LaunchedEffect(tools) { lookups.counts("en").collect { tools.lookedUp = it } }
            DualSubTheme {
                CompositionLocalProvider(LocalPhraseSelection provides controller, LocalStudyTools provides tools) {
                    CompactSubtitleCard(
                        segment = SubtitleSegment(1, 1_000, 3_000, original, translated),
                        active = true,
                        fontScale = 1.4f,
                        onReplay = {},
                        wordLearningEnabled = true,
                        tapToLearnEnabled = true,
                        resolvedSourceLanguage = "en",
                        targetLanguage = "vi",
                        onWordClick = {},
                    )
                }
            }
        }
    }

    private fun tapWord(word: String) {
        val node = compose.onNodeWithText(original, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!
            .invoke(layouts)
        val center = layouts.first().getBoundingBox(original.indexOf(word) + 1).center
        node.performTouchInput { click(center) }
        compose.waitForIdle()
    }

    private fun waitForCount(count: Int) {
        val label = context.resources.getQuantityString(R.plurals.study_looked_up_count, count, count)
        compose.waitUntil(5_000) {
            runCatching { compose.onNodeWithContentDescription(label).assertIsDisplayed() }.isSuccess
        }
    }

    @Test
    fun eachLookAtAWordCountsAndTheBarShowsTheCount() {
        show(markLookedUp = true)
        tapWord("understand")
        waitForCount(1)
        saveUiEvidence("looked_up_count_first")
        compose.onNodeWithTag("phrase_close").performClick()
        compose.waitForIdle()

        tapWord("understand")
        waitForCount(2)
        compose.onNodeWithTag("phrase_close").performClick()
        compose.waitForIdle()
        // The bar is closed: the line shows "understand" with its yellow mark.
        saveUiEvidence("looked_up_word_marked")
        assertEquals(mapOf("understand" to 2), lookups.counts("en").value)
    }

    @Test
    fun nothingIsCountedWhileTheSettingIsOff() {
        show(markLookedUp = false)
        tapWord("understand")
        compose.onNodeWithTag("phrase_action_bar").assertIsDisplayed()
        // LookedUpCount delays in a LaunchedEffect, on the Compose clock.
        compose.mainClock.advanceTimeBy(LOOK_UP_COUNT_DELAY_MS * 3)
        compose.waitForIdle()
        compose.onNodeWithTag("phrase_action_bar").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("phrase_looked_up_count").fetchSemanticsNodes().size)
        assertEquals(emptyMap<String, Int>(), lookups.counts("en").value)
    }
}
