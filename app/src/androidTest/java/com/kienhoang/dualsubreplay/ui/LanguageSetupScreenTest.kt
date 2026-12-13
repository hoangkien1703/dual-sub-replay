package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LanguageSetupScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun continueRequiresBothLanguagesAndReportsChoices() {
        var completed: Pair<String, String>? = null
        composeRule.setContent {
            DualSubTheme {
                LanguageSetupScreen(
                    onComplete = { native, learning -> completed = native to learning },
                    onSkip = {},
                )
            }
        }

        composeRule.onNodeWithTag("language_setup_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_continue").assertIsNotEnabled()

        composeRule.onNodeWithTag("native_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Viet")
        composeRule.onNodeWithTag("language_option_native_vi").performClick()
        composeRule.onNodeWithText("Vietnamese").assertIsDisplayed()
        // A non-English native language picks English to learn until the user picks another.
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_continue").assertIsEnabled()

        composeRule.onNodeWithTag("learning_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Japanese")
        composeRule.onNodeWithTag("language_option_learning_ja").performClick()
        composeRule.onNodeWithText("Japanese").assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding_continue").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals("vi" to "ja", completed) }
    }

    @Test
    fun nativeLanguageStartsOnThePhoneLanguageAndCanChange() {
        // Owner request 2026-12-13: the phone's language is picked in advance; Skip keeps what the field shows.
        var skippedWith: String? = null
        var completed: Pair<String, String>? = null
        composeRule.setContent {
            DualSubTheme {
                LanguageSetupScreen(
                    onComplete = { native, learning -> completed = native to learning },
                    onSkip = { skippedWith = it },
                    initialNativeLanguage = "vi",
                )
            }
        }

        composeRule.onNodeWithText("Vietnamese").assertIsDisplayed()
        // English is picked to learn, so Continue works at once.
        composeRule.onNodeWithText("English").assertIsDisplayed()
        saveUiEvidence("language-setup-phone-language", composeRule.onRoot().captureToImage())
        composeRule.onNodeWithTag("onboarding_continue").assertIsEnabled()

        // An English native language has no learning pick until the user makes one.
        composeRule.onNodeWithTag("native_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Engl")
        composeRule.onNodeWithTag("language_option_native_en").performClick()
        composeRule.onNodeWithTag("onboarding_continue").assertIsNotEnabled()

        composeRule.onNodeWithTag("learning_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Japanese")
        composeRule.onNodeWithTag("language_option_learning_ja").performClick()
        composeRule.onNodeWithTag("onboarding_continue").assertIsEnabled()

        composeRule.onNodeWithTag("onboarding_skip").performClick()
        composeRule.runOnIdle {
            assertEquals("en", skippedWith)
            assertEquals(null, completed)
        }
    }

    @Test
    fun skipFinishesWithoutSelections() {
        var skipped = false
        var completed: Pair<String, String>? = null
        composeRule.setContent {
            DualSubTheme {
                LanguageSetupScreen(
                    onComplete = { native, learning -> completed = native to learning },
                    onSkip = { native ->
                        skipped = true
                        assertEquals(null, native)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_skip").performClick()
        composeRule.runOnIdle {
            assertTrue(skipped)
            assertEquals(null, completed)
        }
    }

    @Test
    fun changingNativeLanguageUpdatesSelection() {
        composeRule.setContent {
            DualSubTheme {
                LanguageSetupScreen(onComplete = { _, _ -> }, onSkip = {})
            }
        }

        composeRule.onNodeWithTag("native_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Engl")
        composeRule.onNodeWithTag("language_option_native_en").performClick()
        composeRule.onNodeWithText("English").assertIsDisplayed()

        composeRule.onNodeWithTag("native_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Jap")
        composeRule.onNodeWithTag("language_option_native_ja").performClick()
        composeRule.onNodeWithText("Japanese").assertIsDisplayed()
    }
}
