package com.kienhoang.dualsubreplay.ui

import android.Manifest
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Settings → Study tools → Play mode → Shadowing (owner pick 2026-12-08): the row under the transcript and a real turn. */
class ShadowingUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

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
        phase: () -> ShadowingPhase,
        allowed: () -> Boolean,
        onAllow: () -> Unit = {},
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
                        ShadowingStatusContent(phase(), allowed(), onAllow, onDone)
                    }
                }
            }
        }
    }

    private fun saveEvidence(name: String) = saveUiEvidence(name, composeRule.onNodeWithTag(PANEL).captureToImage())

    @Test
    fun theRowShowsTheTurnThenTheVoiceAndNothingBetweenTurns() {
        var phase by mutableStateOf(ShadowingPhase.LISTENING)
        var done = 0
        showPanel(phase = { phase }, allowed = { true }, onDone = { done++ })
        composeRule.onNodeWithText("Your turn: say the line").assertIsDisplayed()
        saveEvidence("shadowing-your-turn")
        composeRule.onNodeWithTag("shadowing_done").performClick()
        composeRule.runOnIdle { assertEquals(1, done) }

        phase = ShadowingPhase.PLAYING
        composeRule.onNodeWithText("Your voice").assertIsDisplayed()
        composeRule.onNodeWithTag("shadowing_done").assertDoesNotExist()
        saveEvidence("shadowing-your-voice")

        phase = ShadowingPhase.IDLE
        composeRule.onNodeWithTag("shadowing_status").assertDoesNotExist()
        composeRule.onNodeWithText("We begin to make a snowman.").assertIsDisplayed()
    }

    @Test
    fun withoutTheMicrophoneTheRowOffersAllow() {
        var asked = 0
        showPanel(phase = { ShadowingPhase.IDLE }, allowed = { false }, onAllow = { asked++ })
        composeRule.onNodeWithText("Shadowing needs the microphone").assertIsDisplayed()
        saveEvidence("shadowing-microphone-needed")
        composeRule.onNodeWithTag("shadowing_allow").performClick()
        composeRule.runOnIdle { assertEquals(1, asked) }
    }

    @Test
    fun theRowIsReadableOnTheLightTheme() {
        val preferences = context.getSharedPreferences("dual_sub_preferences", android.content.Context.MODE_PRIVATE)
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        try {
            showPanel(phase = { ShadowingPhase.LISTENING }, allowed = { true })
            composeRule.onNodeWithText("Your turn: say the line").assertIsDisplayed()
            saveEvidence("shadowing-your-turn-light")
        } finally {
            preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
        }
    }

    /** A real turn on the emulator's microphone: it listens, Done ends it, and the video is told to go on. */
    @Test
    fun aTurnListensAndEndsWhenTheLearnerIsDone() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val voice = ShadowingVoice(context)
        assertTrue(voice.permitted())
        val ended = CountDownLatch(1)
        instrumentation.runOnMainSync {
            assertTrue(voice.start(lineMs = 2_000) { ended.countDown() })
            assertEquals(ShadowingPhase.LISTENING, voice.phase)
        }
        Thread.sleep(700)
        voice.finishListening()
        assertTrue("The turn ends after Done", ended.await(10, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { assertEquals(ShadowingPhase.IDLE, voice.phase) }
    }

    /** Cancel (the learner played or sought) ends the turn without telling the video to go on. */
    @Test
    fun aCancelledTurnNeverTellsTheVideoToGoOn() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val voice = ShadowingVoice(context)
        val ended = CountDownLatch(1)
        instrumentation.runOnMainSync { voice.start(lineMs = 2_000) { ended.countDown() } }
        Thread.sleep(300)
        instrumentation.runOnMainSync { voice.cancel() }
        assertTrue("onEnd must not run after cancel", !ended.await(8, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { assertEquals(ShadowingPhase.IDLE, voice.phase) }
    }

    private companion object {
        const val PANEL = "shadowing_test_panel"
    }
}
