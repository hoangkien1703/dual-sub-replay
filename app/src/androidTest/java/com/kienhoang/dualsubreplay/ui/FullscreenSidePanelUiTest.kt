package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.app.UiAutomation
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.CaptionProvider
import com.kienhoang.dualsubreplay.data.CaptionTrackResult
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Fullscreen with the subtitle box off keeps the panel beside the video (owner pick 2026-12-30). The whole player on
 * an offline page, held sideways; a drawn picture stands in for the video.
 */
class FullscreenSidePanelUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun thePanelStaysBesideTheFullscreenVideoAndItsXGivesTheWholeScreenBack() =
        onPlayer { model, page ->
            lateinit var video: StandInVideo
            compose.runOnIdle {
                video = StandInVideo(page.context)
                page.webChromeClient!!.onShowCustomView(video) {}
            }
            compose.waitUntil(5000) { youtubeFullscreenActive.value && inFullscreen("subtitle_timeline") && video.width > 0 }
            closeFullscreenNotice()
            compose.waitForIdle()
            assertEquals("Only one panel", 1, compose.onAllNodesWithTag("subtitle_timeline").fetchSemanticsNodes().size)
            val screenWidth = video.rootView.width
            val frame = video.parent
            assertEquals("The video's share", DEFAULT_LANDSCAPE_VIDEO_FRACTION, video.width / screenWidth.toFloat(), 0.03f)
            waitForPageCaptions(page, video, shown = false)
            saveUiEvidence("fullscreen-side-panel-open")

            compose.onNode(hasTestTag("subtitle_panel_close") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5000) { model.state.value.subtitlesClosedByUser && inFullscreen("show_subtitles") }
            compose.waitUntil(5000) { video.width == screenWidth }
            waitForPageCaptions(page, video, shown = true)
            saveUiEvidence("fullscreen-side-panel-closed")

            compose.onNode(hasTestTag("show_subtitles") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5000) { inFullscreen("subtitle_timeline") && video.width < screenWidth }
            assertSame("The video keeps its place, so it isn't interrupted", frame, video.parent)

            compose.runOnIdle { page.webChromeClient!!.onHideCustomView() }
            compose.waitUntil(5000) { !youtubeFullscreenActive.value && !inFullscreen("subtitle_timeline") }
            compose.waitForIdle()
            assertEquals("Back in the window", 1, compose.onAllNodesWithTag("subtitle_timeline").fetchSemanticsNodes().size)
        }

    private fun inFullscreen(tag: String) =
        compose.onAllNodes(hasTestTag(tag) and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()

    /** Waits for the app to show or hide the page's captions, then draws them on the stand-in as YouTube would. */
    private fun waitForPageCaptions(
        page: WebView,
        video: StandInVideo,
        shown: Boolean,
    ) {
        val expected = if (shown) "\"visible\"" else "\"hidden\""
        compose.waitUntil(10_000) {
            javascript(page, "getComputedStyle(document.querySelector('.ytp-caption-segment')).visibility") == expected
        }
        compose.runOnIdle {
            video.captions = shown
            video.invalidate()
        }
        compose.waitForIdle()
    }

    private fun onPlayer(check: (AppViewModel, WebView) -> Unit) {
        val application = instrumentation.targetContext.applicationContext as Application
        val preferences = application.getSharedPreferences("dual_sub_preferences", 0)
        val saved = preferences.all
        choosePanelWithoutTheBox(preferences)
        val page = AtomicReference<WebView>()
        lateinit var model: AppViewModel
        try {
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
            compose.waitUntil(15_000) {
                val configuration = compose.activity.resources.configuration
                configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            instrumentation.runOnMainSync { model = AppViewModel(application, GardenTranscript()) }
            compose.setContent {
                CompositionLocalProvider(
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
            addTranslations(model)
            javascript(page.get(), "video._time = 7; true")
            compose.waitUntil(10_000) { model.playbackCursor.value.currentIndex == 2 }
            check(model, page.get())
        } finally {
            instrumentation.runOnMainSync {
                page.get()?.webChromeClient?.onHideCustomView()
                model.viewModelScope.cancel()
                youtubeFullscreenActive.value = false
            }
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            restore(preferences, saved)
        }
    }

    private fun choosePanelWithoutTheBox(preferences: SharedPreferences) {
        preferences
            .edit()
            .putBoolean("onboarding_completed", true)
            .putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
            .putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, true)
            .putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false)
            .putBoolean(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, false)
            .putBoolean(AUTO_OVERLAY_LANDSCAPE_PREFERENCE, false)
            .putBoolean("landscape_split_enabled", true)
            .remove(LANDSCAPE_VIDEO_FRACTION_PREFERENCE)
            .remove(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE)
            .remove(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE)
            .putString(PLAYER_EXPERIENCE_MODE_PREFERENCE, PlayerExperienceMode.TRANSCRIPT_PANEL.storageValue)
            .putString("last_browser_url", "https://m.youtube.com/watch?v=abcdefghijk")
            .putString("preferred_caption_language", "en")
            .putString("target_language", "en")
            .putString(ORIGINAL_VISIBILITY, CaptionVisibility.ALWAYS.name)
            .commit()
    }

    private fun restore(
        preferences: SharedPreferences,
        saved: Map<String, *>,
    ) {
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

    /** The second line without asking a translator, so the test stays offline. */
    private fun addTranslations(model: AppViewModel) {
        val field = AppViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }

        @Suppress("UNCHECKED_CAST")
        val state = field.get(model) as MutableStateFlow<DualSubUiState>
        val current = state.value
        val lines = current.segments.map { it.copy(translatedText = LINES.toMap()[it.originalText]) }
        state.value = current.copy(targetLanguage = "vi", segments = lines)
    }

    private fun javascript(
        page: WebView,
        script: String,
    ): String? {
        val done = CountDownLatch(1)
        val result = AtomicReference<String>()
        instrumentation.runOnMainSync {
            page.evaluateJavascript(script) {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("The page answered", done.await(5, TimeUnit.SECONDS))
        return result.get()
    }

    private class GardenTranscript : CaptionProvider {
        override suspend fun fetch(
            videoId: String,
            preferredLanguages: List<String>,
            learningLanguage: String?,
            preferredTrack: String?,
        ): CaptionTrackResult =
            CaptionTrackResult(
                languageCode = "en",
                isGenerated = false,
                cues = LINES.mapIndexed { index, (line, _) -> RawCaptionCue(index * 3_000L, (index + 1) * 3_000L, line) },
            )
    }

    /** Hills at sunset in a 16:9 picture on black, fitted into its space as YouTube fits a video. */
    private class StandInVideo(
        context: Context,
    ) : View(context) {
        var captions = false
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val w = minOf(width.toFloat(), height * 16f / 9f)
            val h = w * 9f / 16f
            canvas.drawColor(Color.BLACK)
            canvas.translate((width - w) / 2, (height - h) / 2)
            canvas.clipRect(0f, 0f, w, h)
            val sky = LinearGradient(0f, 0f, 0f, h, Color.rgb(52, 84, 140), Color.rgb(250, 190, 130), Shader.TileMode.CLAMP)
            paint.shader = sky
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            paint.color = Color.rgb(255, 236, 190)
            canvas.drawCircle(w * 0.68f, h * 0.45f, h * 0.09f, paint)
            paint.color = Color.rgb(70, 100, 90)
            canvas.drawOval(-w * 0.2f, h * 0.55f, w * 0.75f, h * 1.6f, paint)
            paint.color = Color.rgb(40, 70, 62)
            canvas.drawOval(w * 0.35f, h * 0.66f, w * 1.3f, h * 1.7f, paint)
            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = h * 0.035f
            canvas.drawText("Test picture in place of a video", w * 0.03f, h * 0.07f, paint)
            if (captions) drawCaptions(canvas, w, h)
        }

        private fun drawCaptions(
            canvas: Canvas,
            w: Float,
            h: Float,
        ) {
            val line = LINES[2].first
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = h * 0.055f
            val half = paint.measureText(line) / 2 + h * 0.02f
            paint.color = Color.argb(190, 8, 8, 8)
            canvas.drawRect(w / 2 - half, h * 0.84f, w / 2 + half, h * 0.92f, paint)
            paint.color = Color.WHITE
            canvas.drawText(line, w / 2, h * 0.897f, paint)
        }
    }

    private companion object {
        val LINES =
            listOf(
                "We planted the first seeds in March." to "Chúng tôi gieo những hạt đầu tiên vào tháng Ba.",
                "At first, nothing happened." to "Lúc đầu, chẳng có gì xảy ra.",
                "Then one morning, the garden was green." to "Rồi một buổi sáng, khu vườn đã xanh.",
                "My neighbour could not believe it." to "Hàng xóm của tôi không thể tin được.",
                "Now we share the vegetables every week." to "Giờ chúng tôi chia rau với nhau mỗi tuần.",
                "Next year we want to grow flowers." to "Năm sau chúng tôi muốn trồng hoa.",
            )
    }
}
