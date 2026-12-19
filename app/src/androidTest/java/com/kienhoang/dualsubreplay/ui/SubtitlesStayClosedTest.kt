package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.content.res.Configuration
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.cancel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Closing the subtitles (fullscreen, or the box on a Short) keeps them closed until the bubble is tapped. */
class SubtitlesStayClosedTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun subtitlesClosedInFullscreenStayClosedUntilTheBubbleIsTapped() =
        onPlayer { model, page ->
            // Fullscreen shows the box; its X leaves the bubble.
            enterFullscreen(page.get())
            // The window under fullscreen keeps its own box; tap the one in fullscreen.
            val fullscreenBox = hasTestTag("learning_subtitle_overlay") and hasAnyAncestor(isDialog())
            compose.waitUntil(5000) { compose.onAllNodes(fullscreenBox).fetchSemanticsNodes().isNotEmpty() }
            // Tap the box's edge: a tap on a word opens the word card instead of the box's buttons.
            compose.onNode(fullscreenBox).performTouchInput { click(centerLeft.copy(x = 6f)) }
            compose.onNodeWithContentDescription("Hide dual subtitles").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlesClosedByUser && exists("show_subtitles") }
            compose.waitForIdle()
            saveUiEvidence("subtitles-closed-fullscreen-bubble")

            // Leaving fullscreen keeps the panel closed: only the bubble shows.
            exitFullscreen(page.get())
            compose.waitForIdle()
            assertFalse(model.state.value.subtitlePanelVisible)
            assertFalse(exists("subtitle_timeline"))
            compose.onNodeWithTag("show_subtitles").assertIsDisplayed()
            saveUiEvidence("subtitles-closed-portrait-bubble")

            // Going back into fullscreen keeps the box closed.
            enterFullscreen(page.get())
            compose.waitUntil(5000) { exists("show_subtitles") }
            assertFalse(exists("learning_subtitle_overlay"))
            exitFullscreen(page.get())

            // Another video keeps it closed too.
            instrumentation().runOnMainSync { model.onYouTubePageChanged("https://m.youtube.com/watch?v=bcdefghijkl") }
            compose.waitUntil(5000) { model.state.value.activeVideoId == "bcdefghijkl" }
            compose.waitForIdle()
            assertFalse(model.state.value.subtitlePanelVisible)
            assertTrue(model.state.value.subtitlesClosedByUser)

            // The bubble opens the panel again.
            compose.onNodeWithTag("show_subtitles").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlePanelVisible }
            assertFalse(model.state.value.subtitlesClosedByUser)
        }

    @Test
    fun aShortShowsTheBoxAndItsXOnlyHidesIt() =
        onPlayer { model, page ->
            // Open the Short in the page itself, so the page reports that video's playing time.
            val short = "https://m.youtube.com/shorts/cdefghijklm"
            instrumentation().runOnMainSync { page.get().loadUrl(short) }
            compose.waitUntil(15_000) { model.state.value.activeVideoId == "cdefghijklm" }
            compose.waitUntil(15_000) {
                val shown = model.state.value
                shown.activeVideoId == "cdefghijklm" && shown.segments.isNotEmpty() && exists("learning_subtitle_overlay")
            }
            // The box replaces the panel on Shorts.
            assertFalse(model.state.value.subtitlePanelVisible)
            assertFalse(exists("subtitle_timeline"))
            compose.waitForIdle()
            saveUiEvidence("shorts-box-instead-of-panel", compose.onRoot().captureToImage())

            // A tapped word's bar and handles wear the app's colors, not Material's light purple.
            val line = compose.onAllNodesWithText("One two three four five", useUnmergedTree = true)[0]
            line.performTouchInput { click(center) }
            compose.waitUntil(5000) { exists("phrase_action_bar") }
            val bar = compose.onNodeWithTag("phrase_action_bar").captureToImage().toPixelMap()
            assertNotColor("word tap bar", bar[16, bar.height / 2], lightColorScheme().surfaceContainerHighest)
            compose.waitForIdle()
            Thread.sleep(500)
            saveUiEvidence("shorts-box-word-tap-bar")
            compose.onNodeWithTag("phrase_close").performClick()
            compose.waitUntil(5000) { !exists("phrase_action_bar") }

            // X hides the box and leaves the bubble; the panel stays away and the setting stays on.
            compose.onNodeWithTag("learning_subtitle_overlay").performTouchInput { click(centerLeft.copy(x = 6f)) }
            compose.onNodeWithContentDescription("Hide dual subtitles").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlesClosedByUser && exists("show_subtitles") }
            assertFalse(model.state.value.subtitlePanelVisible)
            assertFalse(exists("learning_subtitle_overlay"))
            val preferences = instrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
            assertTrue(preferences.getBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true))
            // The bubble wears the app's colors (the logo's gradient), not Material's default purple.
            val bubble = compose.onNodeWithTag("show_subtitles").captureToImage().toPixelMap()
            val top = bubble[bubble.width / 2, bubble.height / 6]
            assertNotColor("bubble", top, lightColorScheme().primary)
            compose.waitForIdle()
            saveUiEvidence("shorts-box-closed-bubble", compose.onRoot().captureToImage())

            // The bubble brings the box back, not the panel.
            compose.onNodeWithTag("show_subtitles").performClick()
            compose.waitUntil(5000) { exists("learning_subtitle_overlay") }
            assertFalse(model.state.value.subtitlesClosedByUser)
            assertFalse(model.state.value.subtitlePanelVisible)
        }

    @Test
    fun closingTheSubtitlesKeepsAiLiveCaptionsForTheBubble() =
        onPlayer { model, _ ->
            // Owner asks 2026-12-12: X only hides; AI live captions keep listening and keep their sentences.
            val videoId = model.state.value.activeVideoId
            instrumentation().runOnMainSync { model.listenWithAi() }
            compose.waitUntil(5000) { model.state.value.picksLiveAudio() }
            compose.onNodeWithTag("subtitle_panel_close").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlesClosedByUser }
            assertTrue(LiveAudioCaptionBridge.replacesCaptions(videoId))
            compose.onNodeWithTag("show_subtitles").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlePanelVisible }
            assertTrue(LiveAudioCaptionBridge.replacesCaptions(videoId))
            assertTrue(model.state.value.picksLiveAudio())
        }

    @Test
    fun closingThePanelShrinksIntoTheFloatingBubble() =
        onPlayer { model, _ ->
            saveUiMotion("subtitle-panel-minimize-to-bubble", compose, durationMs = 720L) {
                compose.onNodeWithTag("subtitle_panel_close").performClick()
            }
            compose.waitUntil(5000) { model.state.value.subtitlesClosedByUser && exists("show_subtitles") }
            assertFalse(model.state.value.subtitlePanelVisible)
            compose.onNodeWithTag("show_subtitles").assertIsDisplayed()

            compose.onNodeWithTag("show_subtitles").performClick()
            compose.waitUntil(5000) { model.state.value.subtitlePanelVisible && exists("subtitle_timeline") }
            assertFalse(model.state.value.subtitlesClosedByUser)
        }

    @Test
    fun floatingBubbleStaysInsideScreenInRtlLayout() {
        val preferences = instrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
        val savedHorizontal = preferences.all[COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE] as? Float
        val savedVertical = preferences.all[COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE] as? Float
        preferences
            .edit()
            .remove(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE)
            .remove(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE)
            .commit()
        var tapped = false
        try {
            compose.setContent {
                DualSubTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Box(Modifier.size(360.dp, 640.dp).testTag("rtl_bubble_host")) {
                            MovableSubtitleFab(onClick = { tapped = true })
                        }
                    }
                }
            }
            compose.waitForIdle()
            val host = compose.onNodeWithTag("rtl_bubble_host").fetchSemanticsNode().boundsInRoot
            val fabNode = compose.onNodeWithTag("show_subtitles")
            fabNode.assertIsDisplayed()
            val fab = fabNode.fetchSemanticsNode().boundsInRoot
            assertTrue("RTL bubble left (${fab.left}) should be inside host (${host.left}..${host.right})", fab.left >= host.left)
            assertTrue("RTL bubble right (${fab.right}) should be inside host (${host.left}..${host.right})", fab.right <= host.right)
            assertTrue("RTL bubble top (${fab.top}) should be inside host (${host.top}..${host.bottom})", fab.top >= host.top)
            assertTrue("RTL bubble bottom (${fab.bottom}) should be inside host (${host.top}..${host.bottom})", fab.bottom <= host.bottom)
            saveUiEvidence("subtitles-closed-rtl-bubble")
            compose.onNodeWithTag("show_subtitles").performClick()
            compose.runOnIdle { assertTrue(tapped) }
        } finally {
            val editor = preferences.edit()
            if (savedHorizontal == null) {
                editor.remove(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE)
            } else {
                editor.putFloat(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE, savedHorizontal)
            }
            if (savedVertical == null) {
                editor.remove(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE)
            } else {
                editor.putFloat(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE, savedVertical)
            }
            editor.commit()
        }
    }

    private fun instrumentation() = InstrumentationRegistry.getInstrumentation()

    private fun assertNotColor(
        what: String,
        actual: Color,
        materialDefault: Color,
    ) {
        val red = abs(actual.red - materialDefault.red)
        val green = abs(actual.green - materialDefault.green)
        val blue = abs(actual.blue - materialDefault.blue)
        val distance = red + green + blue
        assertTrue("$what color $actual is Material's default $materialDefault", distance > 0.25f)
    }

    /** The player with an offline page, in portrait, the transcript panel chosen and a transcript loaded. */
    private fun onPlayer(check: (AppViewModel, AtomicReference<WebView>) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val application = instrumentation.targetContext.applicationContext as Application
        val preferences = application.getSharedPreferences("dual_sub_preferences", 0)
        val saved = preferences.all
        preferences
            .edit()
            .putBoolean("onboarding_completed", true)
            .putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
            .putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, true)
            .putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false)
            .putBoolean(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, true)
            .putBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true)
            .putString(PLAYER_EXPERIENCE_MODE_PREFERENCE, PlayerExperienceMode.TRANSCRIPT_PANEL.storageValue)
            .putString("last_browser_url", "https://m.youtube.com/watch?v=abcdefghijk")
            .putString("preferred_caption_language", "en")
            .putString("target_language", "en")
            .putString(ORIGINAL_VISIBILITY, CaptionVisibility.ALWAYS.name)
            .commit()
        lateinit var model: AppViewModel
        instrumentation.runOnMainSync { model = AppViewModel(application, LandscapeLiveCaptureTest.DelayedTranscript()) }
        val configuration = Configuration(application.resources.configuration)
        configuration.orientation = Configuration.ORIENTATION_PORTRAIT
        val page = AtomicReference<WebView>()
        try {
            compose.setContent {
                CompositionLocalProvider(
                    LocalConfiguration provides configuration,
                    LocalYouTubeRequestInterceptor provides { view, request ->
                        page.compareAndSet(null, view)
                        val html = if (request.isForMainFrame) LandscapeLiveCaptureTest.OFFLINE_PAGE else ""
                        WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray()))
                    },
                ) {
                    LearningPlayerRoot(model)
                }
            }
            compose.waitUntil(15_000) {
                val loaded = model.state.value
                loaded.segments.isNotEmpty() && loaded.subtitlePanelVisible
            }

            check(model, page)
        } finally {
            instrumentation.runOnMainSync {
                page.get()?.webChromeClient?.onHideCustomView()
                model.viewModelScope.cancel()
                youtubeFullscreenActive.value = false
                LiveAudioCaptionBridge.stop()
            }
            val editor = preferences.edit().clear()
            saved.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                }
            }
            editor.commit()
        }
    }

    private fun enterFullscreen(page: WebView) {
        compose.runOnIdle { page.webChromeClient!!.onShowCustomView(FrameLayout(page.context)) {} }
        compose.waitUntil(5000) { youtubeFullscreenActive.value }
    }

    private fun exitFullscreen(page: WebView) {
        compose.runOnIdle { page.webChromeClient!!.onHideCustomView() }
        compose.waitUntil(5000) { !youtubeFullscreenActive.value }
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
}
