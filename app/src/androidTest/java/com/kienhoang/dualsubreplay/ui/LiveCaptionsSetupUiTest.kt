package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiSavedKey
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Start live captions without a Gemini key (owner picks 2026-12-14, docs/specs/2026-12-14-live-captions-on-this-phone.md):
 * the box asks which language the phone should hear. Offline: the emulator has no Google speech service,
 * so the box says the phone can't hear it, and offers Gemini when there is a key.
 */
class LiveCaptionsSetupUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = studyPreferences(context)
    private val videoId = "yjsAuMiLc_A"

    @After
    fun reset() {
        LiveAudioCaptionBridge.clearAsk()
        preferences
            .edit()
            .remove(LIVE_CAPTIONS_ENGINE_PREFERENCE)
            .remove(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE)
            .commit()
    }

    @Test
    fun withoutAKeyTheBoxAsksForTheSpokenLanguageGuessedFromTheTitle() {
        val started = mutableListOf<LiveCaptionsEngine>()
        showHost(geminiKey = false) { _, engine, _ -> started += engine }
        LiveAudioCaptionBridge.ask(LiveCaptionsAsk(videoId, language = null, title = "東京の夜景ライブ"))
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("live_device_setup")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Live captions on this phone").assertIsDisplayed()
        // The title is written in Japanese, so the box starts on Japanese.
        composeRule.onNodeWithText("Japanese").assertIsDisplayed()
        waitForTheCheck()
        assertEquals(emptyList<LiveCaptionsEngine>(), started)
        saveUiEvidence("live-captions-setup-box")
    }

    @Test
    fun aPhoneThatCantHearItOffersGeminiWithAKey() {
        preferences.edit().putString(LIVE_CAPTIONS_ENGINE_PREFERENCE, LiveCaptionsEngineChoice.DEVICE.key).commit()
        val started = mutableListOf<LiveCaptionsEngine>()
        showHost(geminiKey = true) { _, engine, _ -> started += engine }
        LiveAudioCaptionBridge.ask(LiveCaptionsAsk(videoId, language = null, title = "News"))
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("live_device_setup")).fetchSemanticsNodes().isNotEmpty() }
        waitForTheCheck()
        val unavailable = composeRule.onAllNodes(hasTestTag("live_device_unavailable")).fetchSemanticsNodes().isNotEmpty()
        if (unavailable) {
            composeRule.onNodeWithTag("live_device_use_gemini").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals(listOf(LiveCaptionsEngine.GEMINI), started)
            assertNull(LiveAudioCaptionBridge.ask.value)
        }
    }

    @Test
    fun withAKeyAutomaticStartsGeminiWithoutABox() {
        val started = mutableListOf<LiveCaptionsEngine>()
        showHost(geminiKey = true) { _, engine, _ -> started += engine }
        LiveAudioCaptionBridge.ask(LiveCaptionsAsk(videoId, language = "ja", title = null))
        composeRule.waitUntil(5_000) { started.isNotEmpty() }
        assertEquals(listOf(LiveCaptionsEngine.GEMINI), started)
        composeRule.onNodeWithTag("live_device_setup").assertDoesNotExist()
    }

    @Test
    fun theSettingsSectionPicksWhoWritesThem() {
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxWidth().systemBarsPadding().testTag(SECTION), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(16.dp)) { LiveCaptionsSettingsSection() }
                }
            }
        }
        composeRule.onNodeWithText("Write captions with").assertIsDisplayed()
        composeRule.onNodeWithTag("live_captions_engine_device").performClick()
        composeRule.waitUntil(5_000) { preferences.getString(LIVE_CAPTIONS_ENGINE_PREFERENCE, null) == "device" }
        composeRule.onNodeWithTag("live_device_language").assertIsDisplayed()
        saveUiEvidence("settings-live-captions", composeRule.onNodeWithTag(SECTION).captureToImage())
        composeRule.onNodeWithTag("live_captions_engine_gemini").performClick()
        composeRule.waitUntil(5_000) { preferences.getString(LIVE_CAPTIONS_ENGINE_PREFERENCE, null) == "gemini" }
        composeRule.onNodeWithTag("live_device_language").assertDoesNotExist()
    }

    private fun showHost(
        geminiKey: Boolean,
        start: (String, LiveCaptionsEngine, String?) -> Unit,
    ) {
        val keys = if (geminiKey) mapOf(AiProvider.GEMINI to listOf(AiSavedKey("test", "1234"))) else emptyMap()
        val assistant = MutableStateFlow(AiAssistantUiState(keys = keys))
        composeRule.setContent {
            DualSubTheme { LiveCaptionsSetupHost(assistant, start) }
        }
    }

    /** The phone's answer about the language came: anything but "Checking this phone…". */
    private fun waitForTheCheck() {
        composeRule.waitUntil(15_000) {
            composeRule
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Checking this phone…"),
                ).fetchSemanticsNodes()
                .isEmpty()
        }
    }

    private companion object {
        const val SECTION = "live_captions_settings_test"
    }
}
