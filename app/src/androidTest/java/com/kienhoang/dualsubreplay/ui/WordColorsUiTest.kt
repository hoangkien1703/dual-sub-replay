package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordLinkStore
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Settings → Word colors and the colored lines (spec docs/specs/2026-12-07-better-word-colors.md). */
class WordColorsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    private val original = "There are trends in food much as there are"
    private val translation = "Có những xu hướng trong thực phẩm cũng như có"

    @Before
    fun setUp() {
        LearnerData.useAssets(context.assets)
        assertTrue(EnglishMorphology.awaitReady())
        HiddenWordTypes.attach(preferences)
        WordLinkStore.clear()
    }

    @After
    fun forgetTheSettings() {
        preferences
            .edit()
            .remove(WORD_COLOR_HIDDEN_PREFERENCE)
            .remove(AI_WORD_MATCHING_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
        WordLinkStore.clear()
    }

    private fun showSettings(
        target: String,
        colorsOn: Boolean = true,
    ) {
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    wordLearningEnabled = colorsOn,
                    wordLearningTarget = target,
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }
    }

    private fun showLines() {
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        CompactSubtitleCard(
                            SubtitleSegment(1, 0, 2_000, original, translation),
                            true,
                            1f,
                            {},
                            wordLearningEnabled = true,
                            wordLearningTarget = "both",
                            resolvedSourceLanguage = "en",
                            targetLanguage = "vi",
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun renderedColors(text: String): Map<String, Color> {
        composeRule.waitForIdle()
        // The card merges both lines into one node, so read the unmerged Text that shows exactly this line.
        val layout =
            composeRule
                .onAllNodesWithText(text, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { node ->
                    val results = mutableListOf<TextLayoutResult>()
                    node.config
                        .getOrNull(SemanticsActions.GetTextLayoutResult)
                        ?.action
                        ?.invoke(results)
                    results.map { it.layoutInput.text }
                }.first { it.text == text }
        return layout.spanStyles
            .filter { it.item.color != Color.Unspecified }
            .associate { layout.text.substring(it.start, it.end) to it.item.color }
    }

    @Test
    fun wordColorsHaveTheirOwnSectionWithAChipPerWordType() {
        showSettings("both")
        composeRule.onNodeWithTag("settings_section_word_colors").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_subpage_word_colors").assertIsDisplayed()
        composeRule.onNodeWithTag("word_learning_mode_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("colored_lines").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("word_type_noun").performScrollTo().assertIsDisplayed()
        // Match words with AI shows while the translation is colored, and is off until turned on.
        composeRule.onNodeWithTag("ai_word_matching_switch").performScrollTo().assertIsDisplayed()
        composeRule.waitForIdle()
        saveUiEvidence("word-colors-section-dark")

        composeRule.onNodeWithTag("word_type_particle").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals("PARTICLE", preferences.getString(WORD_COLOR_HIDDEN_PREFERENCE, null)) }
        composeRule.onNodeWithTag("ai_word_matching_switch").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(preferences.getBoolean(AI_WORD_MATCHING_PREFERENCE, false)) }
    }

    @Test
    fun tapWordForDefinitionStaysWhenColorsAreOff() {
        showSettings("original", colorsOn = false)
        composeRule.onNodeWithTag("settings_section_word_learning").performScrollTo().performClick()
        composeRule.onNodeWithTag("tap_to_learn_switch").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theTranslationTakesTheColorsOfTheWordsItMatches() {
        WordLinkStore.add(listOf(translation), mapOf("trends" to "xu hướng", "food" to "thực phẩm", "in" to "trong"))
        showLines()
        val english = renderedColors(original)
        val vietnamese = renderedColors(translation)
        val noun = partOfSpeechColor(PartOfSpeech.NOUN, false)
        assertEquals(noun, english["trends"])
        assertEquals(noun, vietnamese["xu hướng"] ?: vietnamese["xu"])
        assertEquals(noun, vietnamese["thực phẩm"] ?: vietnamese["thực"])
        assertNotEquals(partOfSpeechColor(PartOfSpeech.ADVERB, false), vietnamese["phẩm"])
        saveUiEvidence("word-colors-lines-dark", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theLightThemeShowsTheSectionAndTheLines() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        WordLinkStore.add(listOf(translation), mapOf("trends" to "xu hướng", "food" to "thực phẩm", "in" to "trong"))
        showLines()
        saveUiEvidence("word-colors-lines-light", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theLightThemeShowsTheSection() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        showSettings("both")
        composeRule.onNodeWithTag("settings_section_word_colors").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_subpage_word_colors").assertIsDisplayed()
        composeRule.onNodeWithTag("word_type_unaligned").performScrollTo().assertIsDisplayed()
        composeRule.waitForIdle()
        saveUiEvidence("word-colors-section-light")
    }

    @Test
    fun aHiddenWordTypeLosesItsColor() {
        preferences.edit().putString(WORD_COLOR_HIDDEN_PREFERENCE, "NOUN").commit()
        HiddenWordTypes.attach(preferences)
        showLines()
        assertEquals(null, renderedColors(original)["trends"])
        assertEquals(partOfSpeechColor(PartOfSpeech.VERB, false), renderedColors(original)["are"])
    }
}
