package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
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
    private var translating = false
    private var bookmarked = false
    private var soughtMs = -1L

    @After
    fun restoreTheme() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, theme).commit()
    }

    private fun show(withLine: Boolean) {
        val actions =
            ExploreActions(
                transcribe = { _, _ -> AiSubtitlePart("", emptyList()) },
                translate = { _, _, lines -> lines.map { LINES[it] } },
                selectWord = {},
            )
        val state = DualSubUiState(sourcePreference = "en", targetLanguage = "vi")
        val settings = WebVideoSettings({}, {}, { _, _ -> }, { opened = true })
        compose.setContent {
            DualSubTheme {
                val scope = rememberCoroutineScope()
                session =
                    remember {
                        WebBrowserSession(actions, scope, "en", "vi") {}.apply {
                            onVideoState(true, 1200L, 60_000L, true)
                            if (withLine) onTextTrackCues("en", timedLines())
                        }
                    }
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    WebBrowserToolbar("example.com/watch", {}, {}, true, false, false, false, {}, {}, {}) {
                        WebPageMenu(session, { bookmarked }, { panel.tools = true }, { translating = true }, { bookmarked = true })
                    }
                    WebVideoArea(panel, session, state, StudyTransport({}, {}, { true }), { replayed = true }, {}, { soughtMs = it }) {
                        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black))
                        }
                    }
                }
                if (panel.tools) WebQuickSettings(panel, session, state, settings, addFile = { pickedFile = true })
            }
        }
    }

    /** One line every four seconds, three seconds long. */
    private fun timedLines(): String =
        LINES.keys.withIndex().joinToString(",", "[", "]") { (index, text) ->
            """{"s":${index * 4_000L},"e":${index * 4_000L + 3_000L},"t":"$text"}"""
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

    private fun light() {
        compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
        compose.waitForIdle()
    }

    @Test
    fun noBubbleShowsOverAVideoWithoutALineAndTheMenuHasTheSettings() {
        show(false)
        compose.onNodeWithTag("web_video_panel").assertDoesNotExist()
        compose.onNodeWithTag("web_video_cc").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(6_000L)
        compose.onNodeWithTag("web_page_menu_dot", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("web_page_menu").performClick()
        compose.onNodeWithTag("web_menu_translate").assertIsDisplayed()
        compose.onNodeWithTag("web_menu_bookmark").assertIsDisplayed()
        saveUiEvidence("explore-web-menu-no-subtitles")
        light()
        saveUiEvidence("explore-web-menu-no-subtitles-light")
        compose.onNodeWithTag("web_menu_subtitles").performClick()
        compose.onNodeWithTag("web_browser_file_subtitles").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(pickedFile) }
    }

    @Test
    fun menuOpensTranslateAndBookmarkAndShowsNoDotWithSubtitles() {
        show(true)
        compose.mainClock.advanceTimeBy(6_000L)
        compose.onNodeWithTag("web_page_menu_dot", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("web_page_menu").performClick()
        compose.onNodeWithTag("web_menu_bookmark").assertIsDisplayed()
        saveUiEvidence("explore-web-menu")
        compose.onNodeWithTag("web_menu_translate").performClick()
        compose.runOnIdle { assertTrue(translating) }
        compose.onNodeWithTag("web_page_menu").performClick()
        compose.onNodeWithTag("web_menu_bookmark").performClick()
        compose.runOnIdle { assertTrue(bookmarked) }
    }

    @Test
    fun listPlaysATappedLineAgainAndClosesToFloating() {
        show(true)
        compose.runOnIdle { panel.layout = WebLayout.LIST }
        compose.onNodeWithTag("explore_lines").assertIsDisplayed()
        saveUiEvidence("explore-web-list")
        light()
        saveUiEvidence("explore-web-list-light")
        compose.onNodeWithTag("explore_lines").onChildAt(2).performTouchInput { click(Offset(24.dp.toPx(), centerY)) }
        compose.runOnIdle { assertEquals(8_000L, soughtMs) }
        compose.onNodeWithTag("web_list_settings").performClick()
        compose.onNodeWithTag("quick_language_settings").assertIsDisplayed()
        compose.runOnIdle { panel.tools = false }
        compose.onNodeWithTag("web_list_close").performClick()
        compose.runOnIdle { assertEquals(WebLayout.FLOATING, panel.layout) }
        compose.onNodeWithTag("web_video_panel").assertIsDisplayed()
    }

    private companion object {
        val LINES =
            linkedMapOf(
                "Good morning. Is this seat taken?" to "Chào buổi sáng. Chỗ này có ai ngồi chưa?",
                "No, please sit down." to "Chưa, mời bạn ngồi.",
                "Thank you. Are you going to the city?" to "Cảm ơn. Bạn đang vào thành phố à?",
                "Yes, I work near the station." to "Vâng, tôi làm việc gần nhà ga.",
                "Then maybe you can help me." to "Vậy có lẽ bạn giúp được tôi.",
                "Of course. What do you need?" to "Tất nhiên rồi. Bạn cần gì?",
                "I am looking for a good bookshop." to "Tôi đang tìm một hiệu sách hay.",
                "There is one behind the market." to "Có một hiệu ở phía sau chợ.",
                "Is it far from here?" to "Nó có xa đây không?",
                "Only ten minutes on foot." to "Chỉ mười phút đi bộ thôi.",
            )
    }
}
