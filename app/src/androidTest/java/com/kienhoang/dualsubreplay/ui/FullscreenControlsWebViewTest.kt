package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A made-up full-screen page with the names YouTube's mobile player uses, and its two rules: any finger movement hides
 * the buttons, and a tap turns them the other way (owner report 2026-12-26). No live YouTube.
 */
class FullscreenControlsWebViewTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var page: WebView

    @SuppressLint("SetJavaScriptEnabled")
    @Before
    fun openPage() {
        val loaded = CountDownLatch(1)
        compose.setContent {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        page = this
                        settings.javaScriptEnabled = true
                        webViewClient =
                            object : WebViewClient() {
                                override fun onPageFinished(
                                    view: WebView,
                                    url: String?,
                                ) = loaded.countDown()
                            }
                        loadDataWithBaseURL("https://m.youtube.com/watch?v=abcdefghijk", PAGE, "text/html", "utf-8", null)
                    }
                },
            )
        }
        compose.waitForIdle()
        assertTrue("The page loaded", loaded.await(20, TimeUnit.SECONDS))
    }

    @Test
    fun theBoxMakesRoomExactlyWhileTheButtonsShow() {
        assertEquals("The old player's classes say shown, the buttons are hidden", "false", controlsVisible())
        javascript("show(true)")
        assertEquals("true", controlsVisible())
        javascript("show(false)")
        assertEquals("false", controlsVisible())

        // Shorts and other pages have only the old player.
        javascript("document.getElementById('player-control-overlay').remove()")
        assertEquals("true", controlsVisible())
        javascript("document.getElementById('movie_player').classList.add('ytp-autohide')")
        assertEquals("false", controlsVisible())
    }

    @Test
    fun aTapThatSlidesALittleHidesTheButtonsForGood() {
        assertEquals("YouTube alone brings them back", "true", tapSliding(3))

        assertEquals("true", javascript(WEB_FULLSCREEN_TAP_SCRIPT))
        assertEquals("false", tapSliding(0))
        assertEquals("false", tapSliding(3))
        assertEquals("A long pull still reaches YouTube", "1", movesSeen("background", 3, 60))
        assertEquals("So does one on a button", "2", movesSeen("button", 3, 60))
        javascript("full = null")
        assertEquals("So does every one outside full screen", "2", movesSeen("background", 3, 60))
    }

    private fun controlsVisible(): String? {
        javascript(WEB_PLAYBACK_SNAPSHOT_INSTALL_SCRIPT)
        return javascript("JSON.parse(window['$PLAYBACK_SNAPSHOT_FN_KEY']()).controlsVisible")
    }

    /** Whether the buttons show after a tap that began with them shown. */
    private fun tapSliding(px: Int): String? {
        javascript("show(true)")
        return javascript("touch('background', [$px]); document.getElementById('background').click(); shown()")
    }

    private fun movesSeen(
        target: String,
        vararg px: Int,
    ) = javascript("moves = 0; touch('$target', [${px.joinToString()}]); moves")

    private fun javascript(script: String): String? {
        val done = CountDownLatch(1)
        var result: String? = null
        instrumentation.runOnMainSync {
            page.evaluateJavascript(script) {
                result = it
                done.countDown()
            }
        }
        assertTrue("The page answered", done.await(10, TimeUnit.SECONDS))
        return result
    }

    private companion object {
        const val PAGE = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width"></head><body>
              <div id="movie_player" class="html5-video-player"><video></video></div>
              <div id="player-control-overlay" class="new-controls">
                <div id="background" class="player-controls-background" style="height:200px"></div>
                <button id="button">Settings</button>
              </div>
              <script>
              var moves = 0;
              var full = document.body;
              Object.defineProperty(document, 'fullscreenElement', { get: function() { return full; } });
              var overlay = document.getElementById('player-control-overlay');
              function shown() { return overlay.classList.contains('fadein'); }
              function show(on) { overlay.classList.toggle('fadein', on); }
              overlay.addEventListener('touchmove', function() { moves += 1; show(false); });
              document.getElementById('background').addEventListener('click', function() { show(!shown()); });
              function touch(id, slides) {
                var target = document.getElementById(id);
                var send = function(type, y) {
                  var finger = new Touch({ identifier: 1, target: target, clientX: 50, clientY: 50 + y });
                  target.dispatchEvent(new TouchEvent(type, {
                    bubbles: true, cancelable: true, changedTouches: [finger], touches: type === 'touchend' ? [] : [finger]
                  }));
                };
                send('touchstart', 0);
                slides.forEach(function(y) { send('touchmove', y); });
                send('touchend', 0);
              }
              </script>
            </body></html>
        """
    }
}
