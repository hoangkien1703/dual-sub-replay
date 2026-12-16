package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.MILESTONE_SEEN_PREFERENCE
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_ASKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_DONE_PREFERENCE
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_DUE_PREFERENCE
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/** How long a screenshot waits for the frozen-clock frame to reach the screen. */
private const val EVIDENCE_FRAME_MS = 500L

/** The one-time "star the project" card (owner request 2026-11-29). */
class StarPromptUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @After
    fun forget() {
        preferences
            .edit()
            .remove(STAR_PROMPT_DUE_PREFERENCE)
            .remove(STAR_PROMPT_ASKS_PREFERENCE)
            .remove(STAR_PROMPT_DONE_PREFERENCE)
            .remove(MILESTONE_SEEN_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
        WebVideoBridge.publish(null)
        YouTubeHomePage.set(false)
    }

    @Test
    fun theCardShowsTheWatchedTimeOnDarkAndLightThemes() {
        var starred = 0
        var shared = 0
        var later = 0
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    StarPromptCard(
                        totalMs = (2 * 60 + 15) * 60_000L,
                        learningSince = "October 2026",
                        onStar = { starred++ },
                        onShare = { shared++ },
                        onLater = { later++ },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Wow, great work!").assertIsDisplayed()
        composeRule.onNodeWithText("Each star on GitHub helps other learners find and trust the app.").assertIsDisplayed()
        composeRule.onNodeWithText("2 h 15 min").assertIsDisplayed()
        composeRule.onNodeWithText("Learning with us since October 2026").assertIsDisplayed()
        composeRule.onNodeWithTag("star_prompt_star").assertIsDisplayed()
        composeRule.onNodeWithTag("star_prompt_share").assertIsDisplayed()
        composeRule.onNodeWithTag("star_prompt_later").assertIsDisplayed()
        saveUiEvidence("star-prompt-dark")
        composeRule.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
        composeRule.waitForIdle()
        saveUiEvidence("star-prompt-light")
        composeRule.onNodeWithTag("star_prompt_star").performClick()
        composeRule.onNodeWithTag("star_prompt_share").performClick()
        composeRule.onNodeWithTag("star_prompt_later").performClick()
        composeRule.runOnIdle {
            assertEquals(1, starred)
            assertEquals(1, shared)
            assertEquals(1, later)
        }
    }

    private fun starCardDue() {
        preferences
            .edit()
            .putLong(STAR_PROMPT_DUE_PREFERENCE, 0)
            .putInt(STAR_PROMPT_ASKS_PREFERENCE, 0)
            .commit()
    }

    private fun starCardShown() = composeRule.onAllNodes(hasTestTag("star_prompt")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aDueCardWaitsForTheHomePageStaysWhenAVideoOpensAndMaybeLaterAsksAgainLater() {
        starCardDue()
        // The app opened straight into a video: the card waits (owner rule 2026-12-16).
        YouTubeHomePage.set(false)
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("star_prompt").assertDoesNotExist()
        composeRule.runOnIdle { YouTubeHomePage.set(true) }
        composeRule.waitUntil(5_000) { starCardShown() }
        // Opening a video from the home page does not take it away.
        composeRule.runOnIdle {
            YouTubeHomePage.set(false)
            WebVideoBridge.publish(
                WebVideoPlayback("abc", "Title", paused = false, positionMs = 60_000, durationMs = 600_000, playbackRate = 1f),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("star_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("star_prompt_later").performClick()
        composeRule.waitUntil(5_000) { !starCardShown() }
        composeRule.runOnIdle {
            assertEquals(1, preferences.getInt(STAR_PROMPT_ASKS_PREFERENCE, 0))
            assertFalse(preferences.getBoolean(STAR_PROMPT_DONE_PREFERENCE, false))
        }
    }

    @Test
    fun aCardLeftAloneGoesAfterItsTimeAndAsksAgainLater() {
        starCardDue()
        YouTubeHomePage.set(true)
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.waitUntil(5_000) { starCardShown() }
        composeRule.mainClock.advanceTimeBy(HOME_CARD_SHOW_MS + 1_000)
        composeRule.waitUntil(5_000) { !starCardShown() }
        composeRule.runOnIdle {
            // Left alone counts as Maybe later, so the card asks once more later.
            assertEquals(1, preferences.getInt(STAR_PROMPT_ASKS_PREFERENCE, 0))
            assertFalse(preferences.getBoolean(STAR_PROMPT_DONE_PREFERENCE, false))
        }
    }

    @Test
    fun milestoneCardsGetMoreExcitedWithTheHours() {
        var hours by mutableIntStateOf(10)
        var shared = 0
        var closed = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    MilestoneCard(
                        hours = hours,
                        learningSince = "October 2026",
                        onShare = { shared++ },
                        onClose = { closed++ },
                    )
                }
            }
        }
        for ((value, name) in listOf(10 to "10h", 100 to "100h", 500 to "500h", 1_000 to "1000h")) {
            composeRule.runOnIdle { hours = value }
            // Mid-fall, so the confetti shows in the screenshot.
            composeRule.mainClock.advanceTimeBy(900)
            // The screen shows a frame only after the clock moves; give it time to draw.
            Thread.sleep(EVIDENCE_FRAME_MS)
            saveUiEvidence("milestone-$name-dark")
        }
        composeRule.onNodeWithText("1,000 hours, legendary!").assertIsDisplayed()
        composeRule.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
        composeRule.runOnIdle { hours = 100 }
        composeRule.mainClock.advanceTimeBy(900)
        composeRule.onNodeWithText("100 hours, amazing!").assertIsDisplayed()
        Thread.sleep(EVIDENCE_FRAME_MS)
        saveUiEvidence("milestone-100h-light")
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag("milestone_share").performClick()
        composeRule.onNodeWithTag("milestone_close").performClick()
        composeRule.runOnIdle {
            assertEquals(1, shared)
            assertEquals(1, closed)
        }
    }
}
