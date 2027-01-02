package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/** Settings → Study tools → Play mode → Shadowing (owner pick 2026-12-08): the row under the transcript while the video waits. */
class ShadowingUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val segments =
        listOf(
            "It was the first snowfall of the year." to "Đó là trận tuyết đầu tiên của năm.",
            "We begin to make a snowman." to "Chúng tôi bắt đầu đắp người tuyết.",
            "My little brother brings a carrot." to "Em trai tôi mang tới một củ cà rốt.",
        ).mapIndexed { index, (original, translated) ->
            SubtitleSegment(index.toLong(), index * 3_000L, index * 3_000L + 2_800L, original, translated)
        }

    private val state =
        DualSubUiState(
            activeVideoId = "shadowing_test",
            segments = segments,
            currentIndex = 1,
            playbackPaused = true,
            studyPlayMode = StudyPlayMode.SHADOWING,
            resolvedSourceLanguage = "en",
            wordLearningEnabled = false,
        )

    private fun showPanel(
        waiting: () -> Boolean,
        onDone: () -> Unit = {},
    ) {
        composeRule.setContent {
            DualSubTheme {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(480.dp).testTag(PANEL),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().weight(1f)) { SubtitleTimeline(state, onWordClick = {}, onReplay = {}) }
                        ShadowingStatusContent(waiting(), onDone, onPractice = {})
                    }
                }
            }
        }
    }

    private fun saveEvidence(name: String) = saveUiEvidence(name, composeRule.onNodeWithTag(PANEL).captureToImage())

    @Test
    fun theRowShowsTheTurnWithDoneAndNothingBetweenTurns() {
        var waiting by mutableStateOf(true)
        var done = 0
        showPanel(waiting = { waiting }, onDone = { done++ })
        composeRule.onNodeWithText("Your turn: say the line").assertIsDisplayed()
        saveEvidence("shadowing-your-turn")
        composeRule.onNodeWithTag("shadowing_done").performClick()
        composeRule.runOnIdle { assertEquals(1, done) }

        waiting = false
        composeRule.onNodeWithTag("shadowing_status").assertDoesNotExist()
        composeRule.onNodeWithText("We begin to make a snowman.").assertIsDisplayed()
    }

    @Test
    fun theRowIsReadableOnTheLightTheme() {
        val preferences = context.getSharedPreferences("dual_sub_preferences", android.content.Context.MODE_PRIVATE)
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        try {
            showPanel(waiting = { true })
            composeRule.onNodeWithText("Your turn: say the line").assertIsDisplayed()
            saveEvidence("shadowing-your-turn-light")
        } finally {
            preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
        }
    }

    @Test
    fun practiceOpensBeforeAnyPermissionRequestAndDismissesWithoutRecording() {
        val turn = ShadowingTurn().apply { start("We begin to make a snowman.") {} }
        composeRule.setContent { DualSubTheme { ShadowingStatusBar(turn) } }
        composeRule.onNodeWithTag("voice_input").performClick()
        composeRule.onNodeWithText("We begin to make a snowman.").assertIsDisplayed()
        composeRule.onNodeWithText("Record").assertIsDisplayed()
        composeRule.onNodeWithText("Play my voice").assertDoesNotExist()
        saveUiEvidence("shadowing-practice")
        composeRule.onNodeWithTag(DIALOG_CLOSE_TAG).performClick()
        composeRule.runOnIdle { assertFalse(turn.waiting) }
    }

    @Test
    fun theMicrophoneIsOptional() {
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_CONFIGURATIONS)
        val microphone = info.reqFeatures.orEmpty().single { it.name == "android.hardware.microphone" }
        assertFalse(microphone.flags and android.content.pm.FeatureInfo.FLAG_REQUIRED != 0)
    }

    private companion object {
        const val PANEL = "shadowing_test_panel"
    }
}
