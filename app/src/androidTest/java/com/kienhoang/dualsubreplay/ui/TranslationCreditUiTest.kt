package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Google's credit for translations made on the phone (ML Kit's terms), on synthetic lines. */
class TranslationCreditUiTest {
    @get:Rule val compose = createComposeRule()

    private val lines =
        listOf(
            "Good morning, everyone." to "Chào buổi sáng mọi người.",
            "Today we are going to learn how to order coffee." to "Hôm nay chúng ta sẽ học cách gọi cà phê.",
            "Are you ready?" to "Bạn sẵn sàng chưa?",
            "What would you like to drink?" to "Bạn muốn uống gì?",
        )

    private fun state(engine: TranslationEngine) =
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
            translationEngine = engine,
            wordHighlightEnabled = false,
            wordLearningEnabled = false,
        )

    private fun showPanel(engine: TranslationEngine) {
        compose.setContent {
            DualSubTheme {
                SideSubtitlePanel(state(engine), Modifier.fillMaxSize(), onHide = {}, onSettings = {}, onRetry = {}, onReplay = {})
            }
        }
    }

    @Test
    fun thePanelCreditsGoogleForLinesTranslatedOnThePhone() {
        showPanel(TranslationEngine.ON_DEVICE)
        compose.onNodeWithTag("translation_credit").assertIsDisplayed().assertTextEquals("Translated by Google")
        saveUiEvidence("translation-credit-panel")
    }

    @Test
    fun thePanelHasNoCreditForLinesTranslatedOnline() {
        showPanel(TranslationEngine.GOOGLE_WEB)
        compose.onNodeWithTag("translation_credit").assertDoesNotExist()
    }

    @Test
    fun theWordCardCreditsGoogleUnderTheMeaning() {
        val selection =
            LearningWordSelection(
                AnalyzedToken("coffee", 0, 6, PartOfSpeech.NOUN),
                "en",
                "vi",
                "synthetic",
                SubtitleSegment(1, 1000, 3000, "coffee", null),
                false,
            )
        compose.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalOnDeviceMeaning provides true) {
                    WordLearningDialog(selection, false, { "cà phê" }, { _, _ -> }, {}, null, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("translation_credit", useUnmergedTree = true).assertExists()
        saveUiEvidence("translation-credit-word-card")
    }

    @Test
    fun translationSettingsOpenGooglesDisclaimerWithoutPressingTheOption() {
        var chosen = 0
        val actions = TranslationEngineActions(select = {}, selectTranslator = { chosen++ })
        compose.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalTranslationEngineActions provides actions) {
                    SubtitleSettingsDialog(
                        sourcePreference = "ja",
                        targetLanguage = "en",
                        availableSourceLanguages = emptyList(),
                        fontScale = 1f,
                        landscapeSplitEnabled = true,
                        onlineTranslation = OnlineTranslationSettings(engine = TranslationEngine.ON_DEVICE),
                        onSourceChange = {},
                        onTargetChange = {},
                        onFontScaleChange = {},
                        onLandscapeSplitChange = {},
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("settings_section_translation").performScrollTo().performClick()
        compose.onNodeWithTag("translation_credit_note").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Powered by Google Translate", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("translation_credit_disclaimer", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("translation-credit-settings")

        compose.onNodeWithText("Show more", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("translation_credit_disclaimer", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Powered by Google Translate", useUnmergedTree = true).assertExists()
        saveUiEvidence("translation-credit-settings-open")

        compose.onNodeWithText("Show less", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithTag("translation_credit_disclaimer", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("Opening the note must not press the option around it", 0, chosen)
    }
}
