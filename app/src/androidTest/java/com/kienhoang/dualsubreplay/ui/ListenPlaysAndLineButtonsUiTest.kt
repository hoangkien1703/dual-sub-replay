package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * lion737's #81 requests of 2026-12-03/04: Listen first play counts and ↻ / ▶ on the subtitle box; the
 * owner's report of the same day: Listening practice dots on the box and in fullscreen. 2026-12-07: ⏮ / ⏭
 * stay while waiting for the next caption, and Listen first can pause after a line's last play.
 */
class ListenPlaysAndLineButtonsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val preferences = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)

    @After
    fun clearSettings() {
        preferences
            .edit()
            .remove(STUDY_PLAY_MODE_PREFERENCE)
            .remove(STUDY_LISTEN_REPLAY_PREFERENCE)
            .remove(STUDY_LISTEN_HIDDEN_PLAYS_PREFERENCE)
            .remove(STUDY_LISTEN_SHOWN_PLAYS_PREFERENCE)
            .remove(STUDY_LISTEN_PAUSE_AFTER_PREFERENCE)
            .remove(OVERLAY_LINE_BUTTONS_PREFERENCE)
            .commit()
    }

    @Test
    fun listenFirstReplayShowsBothPlayCountsAndSavesThem() {
        preferences
            .edit()
            .putString(STUDY_PLAY_MODE_PREFERENCE, StudyPlayMode.LISTEN_FIRST.storageValue)
            .putBoolean(STUDY_LISTEN_REPLAY_PREFERENCE, true)
            .commit()
        composeRule.setContent {
            DualSubTheme {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState())) { StudyToolsSettingsSection() }
                }
            }
        }
        composeRule.onNodeWithTag("listen_hidden_plays_count", useUnmergedTree = true).assertTextContains("1 time")
        composeRule.onNodeWithTag("listen_hidden_plays_more").performClick()
        composeRule.onNodeWithTag("listen_hidden_plays_more").performClick()
        composeRule.onNodeWithTag("listen_hidden_plays_count", useUnmergedTree = true).assertTextContains("3 times")
        composeRule.onNodeWithTag("listen_shown_plays_less").performClick()
        composeRule.onNodeWithTag("listen_shown_plays_count", useUnmergedTree = true).assertTextContains("0 times")
        // With subtitles may be 0; without subtitles never goes under 1.
        composeRule.onNodeWithTag("listen_shown_plays_less").assertIsNotEnabled()
        composeRule.waitForIdle()
        saveUiEvidence("listen-first-play-counts")
        assertEquals(3, preferences.getInt(STUDY_LISTEN_HIDDEN_PLAYS_PREFERENCE, -1))
        assertEquals(0, preferences.getInt(STUDY_LISTEN_SHOWN_PLAYS_PREFERENCE, -1))
        // lion737, #81, 2026-12-07: wait on the line after its last play.
        composeRule.onNodeWithTag("listen_first_pause_after_switch").performScrollTo().performClick()
        assertEquals(true, preferences.getBoolean(STUDY_LISTEN_PAUSE_AFTER_PREFERENCE, false))
        composeRule.waitForIdle()
        saveUiEvidence("listen-first-pause-after")
        composeRule.onNodeWithTag("overlay_line_buttons_switch").performScrollTo().performClick()
        assertEquals(true, preferences.getBoolean(OVERLAY_LINE_BUTTONS_PREFERENCE, false))
    }

    @Test
    fun theBoxShowsPreviousBeforeTheLineAndNextAfterIt() {
        var previous = 0
        var nexts = 0
        composeRule.setContent {
            DualSubTheme {
                LearningSubtitleOverlay(
                    content =
                        LearningOverlayContent(
                            originalText = "So a change in leader in one member state can",
                            translatedText = "Vì vậy, một sự thay đổi lãnh đạo ở một quốc gia thành viên có thể",
                            statusText = null,
                            segment = SubtitleSegment(1, 1_000, 3_000, "So a change in leader in one member state can"),
                        ),
                    fontScale = 1f,
                    lineButtons = OverlayLineButtons(onPrevious = { previous++ }, onNext = { nexts++ }),
                    onSettings = {},
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("overlay_previous_line").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_next_line").assertIsDisplayed()
        composeRule.waitForIdle()
        // A screen capture came back blank here (PR #303's first run); the node's own image does not.
        saveUiEvidence("overlay-previous-and-next-buttons", composeRule.onNodeWithTag("learning_subtitle_overlay").captureToImage())
        composeRule.onNodeWithTag("overlay_previous_line").performClick()
        composeRule.onNodeWithTag("overlay_next_line").performClick()
        assertEquals(1, previous)
        assertEquals(1, nexts)
    }

    @Test
    fun theBoxKeepsPreviousAndNextWhileWaitingForTheNextCaption() {
        var previous = 0
        var nexts = 0
        composeRule.setContent {
            DualSubTheme {
                LearningSubtitleOverlay(
                    content =
                        LearningOverlayContent(
                            originalText = null,
                            translatedText = null,
                            statusText = "Waiting for the next caption…",
                            betweenLines = true,
                        ),
                    fontScale = 1f,
                    lineButtons = OverlayLineButtons(onPrevious = { previous++ }, onNext = { nexts++ }),
                    onSettings = {},
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("overlay_previous_line").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_next_line").assertIsDisplayed()
        composeRule.waitForIdle()
        saveUiEvidence("overlay-buttons-between-lines", composeRule.onNodeWithTag("learning_subtitle_overlay").captureToImage())
        composeRule.onNodeWithTag("overlay_previous_line").performClick()
        composeRule.onNodeWithTag("overlay_next_line").performClick()
        assertEquals(1, previous)
        assertEquals(1, nexts)
    }

    @Test
    fun aLongGapSaysWhenTheCaptionsReturn() {
        val state =
            DualSubUiState(
                activeVideoId = "dQw4w9WgXcQ",
                segments = listOf(SubtitleSegment(1, 4_780_000, 4_783_000, "Line")),
                captionGapEndMs = 4_897_000,
            )
        composeRule.setContent {
            DualSubTheme {
                LearningSubtitleOverlay(
                    content = learningOverlayContent(state)!!,
                    fontScale = 1f,
                    lineButtons = OverlayLineButtons(onPrevious = {}, onNext = {}),
                    onSettings = {},
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithText("No captions until 1:21:37").assertIsDisplayed()
        composeRule.waitForIdle()
        saveUiEvidence("overlay-long-caption-gap", composeRule.onNodeWithTag("learning_subtitle_overlay").captureToImage())
    }

    @Test
    fun theBoxShowsListeningPracticeDotsThatShowTheLineWhenTapped() {
        var reveals = 0
        composeRule.setContent {
            DualSubTheme {
                LearningSubtitleOverlay(
                    content =
                        LearningOverlayContent(
                            originalText = null,
                            translatedText = null,
                            statusText = null,
                            segment = SubtitleSegment(1, 1_000, 3_000, "So a change in leader in one member state can"),
                            hiddenLine = HiddenOverlayLine("• • • • • • • • • •") { reveals++ },
                        ),
                    fontScale = 1f,
                    isFullscreen = true,
                    onSettings = {},
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("overlay_hidden_line").assertIsDisplayed()
        composeRule.waitForIdle()
        saveUiEvidence("overlay-listening-practice-dots", composeRule.onNodeWithTag("learning_subtitle_overlay").captureToImage())
        composeRule.onNodeWithTag("overlay_hidden_line").performClick()
        assertEquals(1, reveals)
    }
}
