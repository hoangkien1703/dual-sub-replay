package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun nextStaysAboveTheNavigationBar() {
        var bottomInsetDp = 0f
        composeRule.setContent {
            val density = LocalDensity.current
            val bottomInset = WindowInsets.safeDrawing.getBottom(density)
            bottomInsetDp = with(density) { bottomInset.toDp() }.value
            DualSubTheme { GuideScreen(onFinish = {}) }
        }

        val screen = composeRule.onRoot().getBoundsInRoot()
        val next = composeRule.onNodeWithTag("guide_next").getBoundsInRoot()
        val screenBottom = screen.bottom.value
        val nextBottom = next.bottom.value
        assertTrue(
            "Next ends at $nextBottom dp, under the $bottomInsetDp dp bar at the bottom of a $screenBottom dp screen",
            nextBottom <= screenBottom - bottomInsetDp + 0.5f,
        )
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
        composeRule.onNodeWithTag("guide_replay_picture").assertIsDisplayed()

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
    fun firstPageShowsTheCafeWithSubtitlesOnDarkAndLight() {
        val preferences =
            ApplicationProvider
                .getApplicationContext<Context>()
                .getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = {}, learning = "en", native = "vi") }
        }

        composeRule
            .onNodeWithTag("guide_subtitles_picture")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Video playing with original and translated subtitles overlaid")
        saveUiEvidence("guide-subtitles-picture")
        try {
            composeRule.runOnIdle {
                preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
            }
            composeRule.waitForIdle()
            saveUiEvidence("guide-subtitles-picture-light")
        } finally {
            preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
        }
    }

    @Test
    fun firstPageFitsLongLinesAndLargeText() {
        composeRule.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 1.5f)
            CompositionLocalProvider(LocalDensity provides density) {
                DualSubTheme { GuideScreen(onFinish = {}, learning = "de", native = "pt") }
            }
        }

        composeRule.onNodeWithTag("guide_subtitles_picture").assertIsDisplayed()
        composeRule.onNodeWithText("Dual subtitles while you watch").assertIsDisplayed()
        saveUiEvidence("guide-subtitles-picture-large-text")
    }

    @Test
    fun replayPageShowsTheCafeInTheChosenLanguages() {
        composeRule.setContent {
            DualSubTheme { GuideScreen(onFinish = {}, learning = "ja", native = "vi") }
        }

        composeRule.onNodeWithTag("guide_next").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("guide_replay_picture")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Caption panel listing subtitle lines with replay buttons")
        saveUiEvidence("guide-replay-picture")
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
