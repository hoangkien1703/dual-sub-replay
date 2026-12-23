package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * YouTube's player loads its caption part a while after a new video asks for it. Asking again on every
 * page poll piled work onto the page (docs/specs/2026-12-23-video-open-lag.md).
 */
class LateCaptionsTest {
    @Test
    fun captionsThatLoadLateAreAskedForOnlyAFewTimes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val loaded = CountDownLatch(1)
        lateinit var page: WebView
        instrumentation.runOnMainSync {
            page = WebView(instrumentation.targetContext)
            page.settings.javaScriptEnabled = true
            page.webViewClient =
                object : WebViewClient() {
                    override fun onPageFinished(
                        view: WebView,
                        url: String?,
                    ) {
                        loaded.countDown()
                    }
                }
            page.loadDataWithBaseURL("https://m.youtube.com/watch?v=abcdefghijk", LATE_CAPTIONS_FIXTURE, "text/html", "UTF-8", null)
        }
        try {
            assertTrue(loaded.await(10, TimeUnit.SECONDS))
            assertEquals("true", run(page, webLiveCaptionConfigurationScript(true)))
            val giveUpAt = System.currentTimeMillis() + 15_000
            while (run(page, CAPTIONS_ON) != "true" && System.currentTimeMillis() < giveUpAt) {
                run(page, WEB_PLAYBACK_SNAPSHOT_SCRIPT)
                Thread.sleep(100)
            }
            assertEquals("Captions never came on", "true", run(page, CAPTIONS_ON))
            val loads = run(page, "window.loads").toInt()
            assertTrue("Asked for the caption part $loads times", loads <= 5)
            assertEquals("The button switches captions on and off, so one press", "1", run(page, "window.presses"))

            // The next video on the same page starts over at once.
            run(page, "history.pushState({}, '', '/watch?v=bcdefghijkl'); player.active = {}; true")
            run(page, WEB_PLAYBACK_SNAPSHOT_SCRIPT)
            assertEquals("true", run(page, CAPTIONS_ON))
        } finally {
            instrumentation.runOnMainSync { page.destroySafely() }
        }
    }

    private fun run(
        page: WebView,
        script: String,
    ): String {
        val done = CountDownLatch(1)
        val result = AtomicReference("")
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            page.evaluateJavascript(script) {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("The page did not answer", done.await(10, TimeUnit.SECONDS))
        return result.get()
    }
}

private const val CAPTIONS_ON = "!!document.getElementById('movie_player').active.languageCode"

/** A player whose caption part works only 2.5 seconds after it was first asked for. */
private val LATE_CAPTIONS_FIXTURE =
    """
    <html><body><div id="movie_player"><video></video>
    <button class="ytmClosedCaptioningButtonButton" aria-label="Captions" aria-pressed="false"></button></div><script>
      window.loads = 0;
      window.presses = 0;
      let readyAt = Infinity;
      const ready = function() { return performance.now() >= readyAt; };
      const tracks = [{languageCode: 'en', kind: 'asr', vssId: 'a.en'}];
      var player = document.getElementById('movie_player');
      player.active = {};
      document.querySelector('button').addEventListener('click', function() { window.presses++; });
      player.loadModule = function() {
        window.loads++;
        if (readyAt === Infinity) readyAt = performance.now() + 2500;
      };
      player.getOption = function(module, option) {
        return ready() ? (option === 'track' ? player.active : tracks) : undefined;
      };
      player.setOption = function(module, option, track) { if (ready()) player.active = track; };
      window.ytInitialPlayerResponse = {captions: {playerCaptionsTracklistRenderer: {captionTracks: tracks}}};
    </script></body></html>
    """.trimIndent()
