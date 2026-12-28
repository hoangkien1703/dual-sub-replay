package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A word tap opens its popup also while the subtitles move with the video. */
class TappedLineUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val controller = PhraseSelectionController()
    private val lines = List(40) { SubtitleSegment(it.toLong(), it * 1_000L, it * 1_000L + 900, "The number $it is looking good", null) }

    /** A line drops its selection when the English analyzer arrives, so it must not arrive mid-test. */
    @Before
    fun loadTheEnglishAnalyzerFirst() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue("English morphology did not load", EnglishMorphology.awaitReady())
    }

    private fun middleOf(
        line: String,
        word: String,
    ): Offset {
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(line, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!
            .invoke(layouts)
        return layouts.first().getBoundingBox(line.indexOf(word) + word.length / 2).center
    }

    /** Taps "looking" in the fifth line while the list scrolls slowly, by itself for the video ([follows]) or not. */
    private fun tapWhileTheListScrolls(follows: Boolean) {
        val list = LazyListState()
        val scroll = FollowScroll()
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            DualSubTheme {
                CompositionLocalProvider(LocalPhraseSelection provides controller, LocalFollowScroll provides scroll) {
                    LazyColumn(Modifier.height(500.dp), state = list) {
                        items(lines.size) { index ->
                            CompactSubtitleCard(
                                segment = lines[index],
                                active = false,
                                fontScale = 1.4f,
                                onReplay = {},
                                tapToLearnEnabled = true,
                                resolvedSourceLanguage = "en",
                                targetLanguage = "vi",
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val line = lines[4].originalText
        val word = middleOf(line, "looking")
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            scope.launch {
                val glide: suspend () -> Unit = { list.animateScrollBy(200f, tween(20_000, easing = LinearEasing)) }
                if (follows) scroll.during(glide) else glide()
            }
        }
        compose.mainClock.advanceTimeBy(500)
        assertTrue("the list is not scrolling", list.isScrollInProgress)
        compose.onNodeWithText(line, useUnmergedTree = true).performTouchInput { click(word) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun aTapWhileTheListFollowsTheVideoOpensThePopup() {
        tapWhileTheListScrolls(follows = true)
        compose.onNodeWithTag("phrase_action_bar").assertIsDisplayed()
        compose.runOnIdle { assertNotNull(controller.selection) }
    }

    @Test
    fun aTapThatStopsTheLearnersOwnScrollOpensNothing() {
        tapWhileTheListScrolls(follows = false)
        compose.runOnIdle { assertNull(controller.selection) }
    }

    private var playing by mutableStateOf(PlaybackCursor(currentIndex = 4))

    /** The subtitle box on the video, following [playing]. */
    private fun showBox() {
        val state = DualSubUiState(activeVideoId = "video", segments = lines, tapToLearnEnabled = true)
        compose.setContent {
            val hold = remember { TappedLineHold() }
            DualSubTheme {
                CompositionLocalProvider(LocalPhraseSelection provides controller) {
                    learningOverlayContent(heldOverlayState(state, playing, hold))?.let { content ->
                        CompositionLocalProvider(LocalTappedLineHold provides hold) {
                            LearningSubtitleOverlay(
                                content = content.copy(translatedText = null),
                                fontScale = 1f,
                                originalLanguageCode = "en",
                                onSettings = {},
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun thePopupStaysWhenTheNextLineStartsBeforeTheVideoPauses() {
        showBox()
        val line = lines[4].originalText
        val word = middleOf(line, "looking")
        compose.onNodeWithText(line, useUnmergedTree = true).performTouchInput { click(word) }
        compose.runOnIdle { playing = PlaybackCursor(currentIndex = 5) }
        compose.onNodeWithTag("phrase_action_bar").assertIsDisplayed()
        compose.onNodeWithText(line, useUnmergedTree = true).assertExists()
        // Closed, the box goes on with the video.
        compose.runOnIdle { controller.dismiss() }
        compose.onNodeWithText(lines[5].originalText, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aLineChangeUnderTheFingerKeepsTheTap() {
        showBox()
        val line = lines[4].originalText
        val word = middleOf(line, "looking")
        compose.onNodeWithText(line, useUnmergedTree = true).performTouchInput { down(word) }
        compose.runOnIdle { playing = PlaybackCursor(currentIndex = 5) }
        compose.waitForIdle()
        compose.onNodeWithText(line, useUnmergedTree = true).performTouchInput { up() }
        compose.onNodeWithTag("phrase_action_bar").assertIsDisplayed()
        compose.runOnIdle { assertNotNull(controller.selection) }
    }
}
