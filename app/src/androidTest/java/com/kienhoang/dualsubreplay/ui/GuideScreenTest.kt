package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class GuideScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun firstPageShowsContentWithSkipOption() {
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = {}) }
        }

        composeRule.onNodeWithTag("guide_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Dual subtitles while you watch").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_skip").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_next").assertIsDisplayed()
    }

    @Test
    fun skipJumpsToTheGoalPageThenSkipsTheGoal() {
        var result: Int? = -1
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = { result = it }) }
        }

        composeRule.onNodeWithTag("guide_skip").performClick()
        composeRule.onNodeWithTag("daily_goal_setup").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(-1, result) }

        composeRule.onNodeWithTag("daily_goal_skip").performClick()
        composeRule.runOnIdle { assertNull(result) }
    }

    @Test
    fun nextAdvancesThroughPagesAndGetStartedSavesTheGoal() {
        var result: Int? = null
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = { result = it }) }
        }

        composeRule.onNodeWithTag("guide_next").performClick()
        composeRule.onNodeWithText("Replay any line instantly").assertIsDisplayed()

        composeRule.onNodeWithTag("guide_next").performClick()
        composeRule.onNodeWithText("Set a daily goal").assertIsDisplayed()
        composeRule.onNodeWithTag("daily_goal_15").assertIsSelected()
        composeRule.onNodeWithTag("daily_goal_clock").assertIsDisplayed()
        saveUiEvidence("daily-goal-setup")

        composeRule.onNodeWithTag("daily_goal_30").performClick()
        composeRule.onNodeWithTag("daily_goal_30").assertIsSelected()
        composeRule.waitForIdle()
        saveUiEvidence("daily-goal-setup-30")
        composeRule.onNodeWithTag("guide_done").performClick()

        composeRule.runOnIdle { assertEquals(30, result) }
    }

    @Test
    fun startOnGoalOpensOnTheGoalPage() {
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = {}, startOnGoal = true) }
        }

        composeRule.onNodeWithTag("daily_goal_setup").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_done").assertIsDisplayed()
    }
}
