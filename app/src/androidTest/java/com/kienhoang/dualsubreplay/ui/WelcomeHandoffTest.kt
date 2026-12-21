package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class WelcomeHandoffTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun githubNeverShowsSignInEvenOnFirstLaunch() {
        compose.setContent {
            DualSubTheme {
                assertFalse(CloudWelcome(true) { error("Unexpected sign-in scene") })
            }
        }
        compose.onNodeWithTag("welcome_google").assertDoesNotExist()
    }

    @Test
    fun languagePairFollowsTheLogoIntoTheGuide() {
        var step by mutableStateOf(SetupStep.LANGUAGES)
        compose.setContent {
            DualSubTheme {
                // Debug tests use the app's local artwork. The welcome illustration ships only with Play.
                SetupFlow(
                    step = step,
                    onLanguages = { _, _ -> step = SetupStep.GUIDE },
                    onSkipLanguages = {},
                    guideCompleted = false,
                    initialNativeLanguage = "vi",
                    scene = SetupScene(R.drawable.ic_launcher_background, "en", "vi"),
                    onGuideDone = {},
                )
            }
        }
        val button = compose.onNodeWithTag("onboarding_continue").performScrollTo()
        saveUiMotion("welcome-to-subtitles", compose) { button.performClick() }
        compose.onNodeWithTag("guide_screen").assertIsDisplayed()
        compose.onNodeWithTag("guide_page_0").assert(hasScrollAction())
        compose.onNodeWithText(welcomeGreeting("en")).assertIsDisplayed()
        compose.onNodeWithText(welcomeGreeting("vi")).assertIsDisplayed()
        compose.onNodeWithTag("guide_skip").performClick()
        compose.onNodeWithTag("daily_goal_setup").assertIsDisplayed()
    }
}
