package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TranslationPositionAndThemeUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @After
    fun forgetTheTheme() {
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(APP_THEME_ACCENT_PREFERENCE)
            .remove(SUBTITLE_BOX_BACKGROUND_PREFERENCE)
            .remove(BOX_OPACITY)
            .commit()
    }

    // Unmerged: a subtitle card is one clickable node that holds both of its lines.
    private fun top(text: String) =
        composeRule
            .onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot.top

    @Test
    fun aboveShowsTheTranslationFirstInThePanelAndTheOverlay() {
        val segment = SubtitleSegment(1, 0, 2_000, "Original line", "Translated line")
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(12.dp)) {
                        CompactSubtitleCard(segment, true, 1f, {}, translationPosition = TranslationPosition.BELOW)
                        CompactSubtitleCard(
                            segment.copy(id = 2, originalText = "Card original", translatedText = "Card translation"),
                            true,
                            1f,
                            {},
                            translationPosition = TranslationPosition.ABOVE,
                        )
                        LearningSubtitleOverlay(
                            LearningOverlayContent("Overlay original", "Overlay translation", null),
                            1f,
                            translationPosition = TranslationPosition.ABOVE,
                            onSettings = {},
                            onClose = {},
                        )
                    }
                }
            }
        }

        assertTrue(top("Original line") < top("Translated line"))
        assertTrue(top("Card translation") < top("Card original"))
        assertTrue(top("Overlay translation") < top("Overlay original"))
        saveUiEvidence("translation-position-above", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theSettingsPageChangesTheTranslationPositionAndTheWholeAppColors() {
        var position = TranslationPosition.BELOW
        var background = 0f
        composeRule.setContent {
            DualSubTheme {
                background = MaterialTheme.colorScheme.background.luminance()
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    translationPosition = position,
                    onTranslationPositionChange = { position = it },
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_section_reading").performScrollTo().performClick()
        composeRule.onNodeWithTag("translation_position_above").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(TranslationPosition.ABOVE, position) }
        assertTrue(background < 0.1f)

        composeRule.onNodeWithTag("settings_back").performClick()
        composeRule.onNodeWithTag("settings_section_colors").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_option_app_colors_light").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { background > 0.8f }
        // The theme is chosen before its new colors are drawn; let that frame finish first.
        composeRule.waitForIdle()
        assertEquals("light", preferences.getString(APP_COLOR_THEME_PREFERENCE, null))
        saveUiEvidence("settings-light-theme")

        composeRule.onNodeWithTag("color_option_app_colors_navy").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { background < 0.1f }
        composeRule.waitForIdle()
        saveUiEvidence("settings-navy-theme")

        // The look before Ocean stays one tap away.
        composeRule.onNodeWithTag("color_option_app_colors_deep_teal").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { preferences.getString(APP_COLOR_THEME_PREFERENCE, null) == "deep_teal" }
        composeRule.waitForIdle()
        saveUiEvidence("settings-deep-teal-theme")
    }

    @Test
    fun themeCardsTagTheDefaultUndoAWrongTapAndResetPutsTheColorsBack() {
        forgetTheTheme()
        var original by mutableStateOf("amber")
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    originalColorKey = original,
                    onOriginalColorChange = { original = it },
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }

        fun stored() = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)

        composeRule.onNodeWithTag("settings_section_colors").performScrollTo().performClick()
        // The theme is first in the section, and Ocean says it is the default.
        composeRule.onNodeWithTag("color_option_app_colors_ocean").assertIsSelected()
        composeRule.onNodeWithTag("app_theme_default_tag", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("settings-theme-cards")

        // A wrong tap is one Undo away.
        composeRule.onNodeWithTag("color_option_app_colors_plum").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { stored() == "plum" }
        composeRule.onNodeWithTag("app_theme_undo").assertIsDisplayed()
        saveUiEvidence("settings-theme-undo")
        composeRule.onNodeWithTag("app_theme_undo_button", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { stored() == "ocean" }

        // Reset puts every color back, and its Undo brings them all back again.
        preferences
            .edit()
            .putString(APP_COLOR_THEME_PREFERENCE, "navy")
            .putString(APP_THEME_ACCENT_PREFERENCE, "rose")
            .putInt(BOX_OPACITY, 0)
            .commit()
        composeRule.onNodeWithTag("reset_colors").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { stored() == null && original == DEFAULT_ORIGINAL_COLOR_KEY }
        assertEquals(null, preferences.getString(APP_THEME_ACCENT_PREFERENCE, null))
        assertEquals(false, preferences.contains(BOX_OPACITY))
        composeRule.onNodeWithTag("reset_colors_undo").performScrollTo().assertIsDisplayed()
        saveUiEvidence("settings-reset-colors")
        composeRule.onNodeWithTag("reset_colors_undo_button", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { stored() == "navy" && original == "amber" }
        assertEquals("rose", preferences.getString(APP_THEME_ACCENT_PREFERENCE, null))
        assertEquals(0, preferences.getInt(BOX_OPACITY, -1))
    }

    @Test
    fun theScreenLayoutSectionSwitchesTheTranscriptToInTheMiddle() {
        var follow by mutableStateOf(TranscriptFollow.PAGE)
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    transcriptFollow = follow,
                    onTranscriptFollowChange = { follow = it },
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_section_layout").performScrollTo().performClick()
        composeRule.onNodeWithTag("transcript_follow_center").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(TranscriptFollow.CENTER, follow) }
        saveUiEvidence("settings-transcript-follow")
    }

    @Test
    fun theLightThemeKeepsSubtitlesReadableOnItsCards() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Light theme transcript", style = MaterialTheme.typography.titleMedium)
                        val first = SubtitleSegment(1, 0, 2_000, "猫が好きです", "I like cats")
                        CompactSubtitleCard(first, true, 1f, {}, wordLearningEnabled = true)
                        CompactSubtitleCard(SubtitleSegment(2, 2_000, 4_000, "Next line", "Dòng tiếp theo"), false, 1f, {})
                    }
                }
            }
        }

        composeRule.onNodeWithText("I like cats").fetchSemanticsNode()
        saveUiEvidence("light-theme-transcript", composeRule.onRoot().captureToImage())
    }
}
