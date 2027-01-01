package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WebTextSelectionUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tapOnAnUnselectablePageUsesSubtitleBar() = exerciseSelection(longPress = false)

    @Test
    fun nativeLongPressUsesSubtitleBarAndPageActions() = exerciseSelection(longPress = true)

    @SuppressLint("SetJavaScriptEnabled")
    private fun exerciseSelection(longPress: Boolean) {
        val ready = CountDownLatch(1)
        lateinit var page: ReadingWebView
        val heard = mutableListOf<Pair<String, String>>()
        val selected = mutableListOf<Pair<String, String>>()
        val controller =
            PhraseSelectionController().apply {
                actions =
                    PhraseActions(
                        pronounceIn = { word, lang -> heard.add(word to lang) },
                        selectIn = { word, lang, _ -> selected.add(word to lang) },
                    )
            }
        val requests = mutableListOf<Triple<String, String, String>>()
        val actions =
            ExploreActions(
                { _, _ -> AiSubtitlePart("", emptyList()) },
                { _, _, _ -> error("Unexpected page translation") },
                {},
                translateText = { from, to, text ->
                    requests.add(Triple(from, to, text))
                    "Đèn lồng"
                },
            )
        compose.setContent {
            DualSubTheme {
                val scope = rememberCoroutineScope()
                val context = LocalContext.current
                val session = remember { WebBrowserSession(actions, scope, "en", "vi") {} }
                val view =
                    remember {
                        ReadingWebView(context).apply {
                            page = this
                            settings.javaScriptEnabled = true
                            webViewClient =
                                object : WebViewClient() {
                                    override fun onPageFinished(
                                        view: WebView,
                                        url: String,
                                    ) {
                                        view.evaluateJavascript(ENABLE_WEB_SELECTION) { ready.countDown() }
                                    }
                                }
                            loadDataWithBaseURL("https://example.org/test", PAGE, "text/html", "UTF-8", null)
                        }
                    }
                CompositionLocalProvider(LocalPhraseSelection provides controller) {
                    Box(Modifier.fillMaxSize()) {
                        AndroidView({ view }, Modifier.fillMaxSize())
                        WebTextSelection(view, session)
                    }
                }
            }
        }
        compose.waitForIdle()
        assertTrue("Page loaded", ready.await(20, TimeUnit.SECONDS))
        touchRenderedWord(page, longPress)
        compose.waitUntil(10000) { compose.onAllNodesWithTag("phrase_action_bar").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("phrase_copy").assertIsDisplayed()
        compose.onNodeWithTag("phrase_pronounce").assertIsDisplayed()
        compose.onNodeWithText("Đèn lồng").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(longPress, page.word?.bounds != null)
            assertEquals(listOf(Triple("en", "vi", "Lantern")), requests)
        }
        if (longPress) {
            val prefs = page.context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
            val original = prefs.getString(APP_COLOR_THEME_PREFERENCE, null)
            try {
                compose.runOnIdle { prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
                compose.waitForIdle()
                saveUiEvidence("explore-web-selection-light")
            } finally {
                compose.runOnIdle { prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, original).commit() }
            }
        } else {
            saveUiEvidence("explore-web-word")
        }
        compose.onNodeWithTag("phrase_pronounce").performClick()
        compose.onNodeWithTag("phrase_copy").performClick()
        compose.onNodeWithContentDescription("Copied").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("Lantern" to "en"), selected)
            assertEquals(selected, heard)
        }
        if (longPress) {
            compose.onNodeWithTag("phrase_all_actions").performClick()
            compose.onNodeWithTag("phrase_menu_share").assertExists()
            compose.onNodeWithTag("phrase_menu_select_all").assertExists()
            compose.onNodeWithTag("phrase_menu_dictionaries").assertExists()
            compose.onNodeWithTag("phrase_menu_pronounce").performClick()
        }
        compose.onNodeWithTag("phrase_close").performClick()
        compose.onNodeWithTag("phrase_action_bar").assertDoesNotExist()
    }

    // Android's GestureDetector schedules long presses against system uptime. Send a real
    // touchscreen tap after WebView has laid out the text, independently of the Compose clock.
    private fun touchRenderedWord(
        view: ReadingWebView,
        longPress: Boolean,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val measured = CountDownLatch(1)
        var response = ""
        instrumentation.runOnMainSync {
            view.evaluateJavascript(WORD_BOUNDS) {
                response = it.orEmpty()
                measured.countDown()
            }
        }
        assertTrue("WebView returned text bounds", measured.await(10, TimeUnit.SECONDS))
        val bounds = JSONObject(response)
        assertEquals(response, "Lantern", bounds.optString("word"))
        val point = IntArray(2)
        instrumentation.runOnMainSync {
            view.getLocationOnScreen(point)
            point[0] += (bounds.getDouble("x") * view.width).toInt()
            point[1] += (bounds.getDouble("y") * view.height).toInt()
        }
        closeSystemDialogs()
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            if (action == MotionEvent.ACTION_UP) Thread.sleep(if (longPress) ViewConfiguration.getLongPressTimeout() + 450L else 40L)
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point[0].toFloat(), point[1].toFloat(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
    }

    private companion object {
        const val WORD_BOUNDS = """(() => {
          const range = document.createRange();
          range.selectNodeContents(document.querySelector('p'));
          const box = range.getBoundingClientRect();
          const x = (box.left + box.width / 2) / visualViewport.width;
          const y = (box.top + box.height / 2) / visualViewport.height;
          const word = window.__linamiTextHit?.(x,y)?.text;
          window.CSS?.highlights?.delete('linami-word');
          return {x,y,word,box:box.toJSON(),width:innerWidth,height:innerHeight};
        })()"""

        const val PAGE = """<!DOCTYPE html><html lang="en"><head><meta name="viewport" content="width=device-width,initial-scale=1">
          <style>body{user-select:none;margin:0}p{margin:180px 0 0;text-align:center;font:32px serif;user-select:none!important}</style>
          </head><body><p>Lantern</p></body></html>"""
    }
}
