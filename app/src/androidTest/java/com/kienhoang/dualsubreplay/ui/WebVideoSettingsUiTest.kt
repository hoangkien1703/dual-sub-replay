package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WebVideoSettingsUiTest {
    @get:Rule
    val compose = createComposeRule()
    private val preferences =
        InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val theme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
    private val panel = WebPanel()
    private lateinit var session: WebBrowserSession
    private var replayed = false
    private var opened = false
    private var pickedFile = false

    @After
    fun restoreTheme() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, theme).commit()
    }

    private fun show(withLine: Boolean) {
        val actions =
            ExploreActions(
                transcribe = { _, _ -> AiSubtitlePart("", emptyList()) },
                translate = { _, _, lines -> lines.map { "Xin chào!" } },
                selectWord = {},
            )
        val state = DualSubUiState(sourcePreference = "en", targetLanguage = "vi")
        val settings = WebVideoSettings({}, {}, { _, _ -> }, { opened = true })
        compose.setContent {
            DualSubTheme {
                val scope = rememberCoroutineScope()
                session =
                    androidx.compose.runtime.remember {
                        WebBrowserSession(actions, scope, "en", "vi") {}.apply {
                            onVideoState(true, 1200L, 5000L, false)
                            if (withLine) onSubtitlePayload("en", "WEBVTT\n\n00:00.000 --> 00:03.000\nHello!")
                        }
                    }
                Column(Modifier.fillMaxSize()) {
                    WebVideoArea(panel, session, state, StudyTransport({}, {}, { true }), { replayed = true }, {}, {}) {
                        Surface(Modifier.fillMaxSize()) {}
                    }
                }
                if (panel.tools) WebQuickSettings(panel, session, state, settings, addFile = { pickedFile = true })
            }
        }
    }

    @Test
    fun floatingPanelSeparatesReplayFromSettingsAndKeepsToolsInTheDialog() {
        show(true)
        compose.onNodeWithTag("web_video_panel").assertIsDisplayed()
        compose.onNodeWithTag("web_browser_video_bar").assertDoesNotExist()
        compose.onNodeWithTag("web_video_replay").performClick()
        compose.runOnIdle {
            assertTrue(replayed)
            assertEquals(WebLayout.FLOATING, panel.layout)
        }
        compose.onNodeWithTag("quick_language_settings").assertDoesNotExist()
        compose.onNodeWithTag("web_video_panel").performClick()
        compose.onNodeWithTag("source_language_picker").assertIsDisplayed()
        saveUiEvidence("explore-web-quick")
        compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
        compose.waitForIdle()
        saveUiEvidence("explore-web-quick-light")
        compose.onNodeWithTag("web_browser_sync_later").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(500L, session.subtitleOffsetMs) }
        compose.onNodeWithTag("web_layout_DOCKED").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(WebLayout.DOCKED, panel.layout) }
        compose.onNodeWithTag("web_video_panel").performClick()
        compose.onNodeWithTag("open_all_settings").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun captionsButtonKeepsFileImportReachableWithoutACue() {
        show(false)
        compose.onNodeWithTag("web_video_cc").performClick()
        compose.onNodeWithTag("web_browser_file_subtitles").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(pickedFile) }
    }
}
