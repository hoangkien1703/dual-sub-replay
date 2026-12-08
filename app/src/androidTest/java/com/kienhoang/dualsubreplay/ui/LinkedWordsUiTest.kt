package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordLinkStore
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Tapping a word lights up the words that carry it in the other line (spec docs/specs/2026-12-08-linked-word-glow.md). */
class LinkedWordsUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    private val original = "There are trends in food much as there are"
    private val translation = "Có những xu hướng trong thực phẩm cũng như có"

    /** What the tap bar's translator answers, like Google would for these words. */
    private val answers =
        mapOf(
            "food" to "thực phẩm",
            "much" to "nhiều",
            "trong" to "in",
            "những" to "there",
        )

    @Before
    fun setUp() {
        LearnerData.useAssets(context.assets)
        assertTrue(EnglishMorphology.awaitReady())
        WordLinkStore.clear()
    }

    @After
    fun forget() {
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(LINKED_WORDS_PREFERENCE)
            .commit()
        WordLinkStore.clear()
    }

    /** The card, with Settings → Word learning → Light up matching words [on] (off by default). */
    private fun showCard(on: Boolean = true) {
        val controller = PhraseSelectionController()
        controller.actions = PhraseActions(translate = { text, _ -> answers[text.lowercase()].orEmpty() }, linkedWords = on)
        compose.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalPhraseSelection provides controller) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.padding(start = 8.dp, top = 140.dp, end = 8.dp)) {
                            CompactSubtitleCard(
                                segment = SubtitleSegment(1, 1_000, 3_000, original, translation),
                                active = true,
                                fontScale = 1.4f,
                                onReplay = {},
                                wordLearningEnabled = true,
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
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!
            .invoke(layouts)
        return layouts.first()
    }

    private fun tapWord(
        text: String,
        word: String,
    ) {
        val center = layoutOf(text).getBoundingBox(text.indexOf(word) + 1).center
        compose.onNodeWithText(text, useUnmergedTree = true).performTouchInput { click(center) }
        compose.waitForIdle()
    }

    /** The words of [text] drawn with the soft linked glow (lighter than the selection). */
    private fun glowing(text: String): List<String> {
        val shown = layoutOf(text).layoutInput.text
        return shown.spanStyles
            .filter { it.item.background != Color.Unspecified && it.item.background.alpha < 0.3f }
            .map { shown.text.substring(it.start, it.end) }
    }

    private fun awaitGlow(
        text: String,
        expected: List<String>,
    ) {
        compose.waitUntil(5_000) { glowing(text) == expected }
        assertEquals(expected, glowing(text))
    }

    @Test
    fun anOriginalWordLightsUpItsTranslation() {
        showCard()
        tapWord(original, "food")
        awaitGlow(translation, listOf("thực phẩm"))
        assertEquals(emptyList<String>(), glowing(original))
        saveUiEvidence("linked-word-glow-original-tap-dark")
    }

    @Test
    fun aTranslationWordLightsUpTheOriginalWord() {
        showCard()
        tapWord(translation, "trong")
        awaitGlow(original, listOf("in"))
        compose.waitForIdle()
        saveUiEvidence("linked-word-glow-translation-tap-dark")
        // The bar moves below the translation line instead of covering the lit-up word above it.
        // The bar is a popup window of its own, so compare places on the screen.
        val bar =
            compose
                .onNodeWithTag("phrase_action_bar")
                .fetchSemanticsNode()
                .layoutInfo.coordinates
        val line =
            compose
                .onNodeWithText(translation, useUnmergedTree = true)
                .fetchSemanticsNode()
                .layoutInfo.coordinates
        val barTop = bar.localToScreen(Offset.Zero).y
        val lineBottom = line.localToScreen(Offset(0f, line.size.height.toFloat())).y
        assertTrue("bar top $barTop, translation bottom $lineBottom", barTop >= lineBottom)
    }

    @Test
    fun nothingLightsUpWithoutAConfidentMatch() {
        showCard()
        // The bar says "nhiều", which this translation does not use.
        tapWord(original, "much")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), glowing(translation))
        // "there" is in the original line twice: no guess which one.
        tapWord(translation, "những")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), glowing(original))
    }

    @Test
    fun nothingLightsUpWhileTheSettingIsOff() {
        assertTrue(!readLinkedWords(context))
        showCard(on = false)
        tapWord(original, "food")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), glowing(translation))
    }

    @Test
    fun theSwitchIsInWordLearningAndOffByDefault() {
        compose.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("settings_section_word_learning").performScrollTo().performClick()
        compose.onNodeWithTag("linked_words_switch").performScrollTo().assertIsOff()
        saveUiEvidence("linked-words-setting-off")
        compose.onNodeWithTag("linked_words_switch").performClick()
        compose.runOnIdle { assertTrue(readLinkedWords(context)) }
    }

    @Test
    fun closingTheSelectionTurnsTheGlowOff() {
        showCard()
        tapWord(original, "food")
        awaitGlow(translation, listOf("thực phẩm"))
        // A tap on the selected word clears the selection.
        tapWord(original, "food")
        awaitGlow(translation, emptyList())
    }

    @Test
    fun theLightThemeGlowsToo() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        showCard()
        tapWord(original, "food")
        awaitGlow(translation, listOf("thực phẩm"))
        saveUiEvidence("linked-word-glow-original-tap-light")
    }
}
