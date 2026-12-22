package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.playback.AdHold
import com.kienhoang.dualsubreplay.playback.WebVideoCommand
import com.kienhoang.dualsubreplay.playback.webVideoCommandScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * An offline page that behaves like YouTube around an ad: one video element, the ad's own source and
 * clock, and the player's `ad-showing` class. No live YouTube and no real ad.
 */
class AdPlaybackWebViewTest {
    @Test
    fun theSubtitlesWaitForAnAdInTheMiddleAndNothingTouchesIt() =
        onPage { page ->
            val hold = AdHold()
            var now = 0L

            fun holds(script: String = ""): Boolean {
                val snapshot = page.snapshot(script)
                now += 100
                return hold.holds(VIDEO, snapshot.adState(), now)
            }

            assertFalse(holds("playSource(600, 60);"))
            assertTrue(holds("player.classList.add('ad-showing'); playSource(15, 0.5);"))
            assertEquals(0.5f, page.snapshot().currentSecond!!, 0.01f)
            SEEKS.forEach { page.run(it) }
            assertEquals("The ad was not moved", 0.5f, page.snapshot().currentSecond!!, 0.01f)
            assertEquals("The ad was not paused", "0", page.run("pauses"))
            assertTrue(holds("video._time = 14.9;"))
            // The class goes off a moment before the video is back.
            assertTrue(holds("player.classList.remove('ad-showing');"))
            assertFalse(holds("playSource(600, 60.1);"))
            page.run(webReplayScript(9f))
            assertEquals(9f, page.snapshot().currentSecond!!, 0.01f)
        }

    @Test
    fun aClassLeftOverTheMainVideoIsNotAnAd() =
        onPage { page ->
            page.run("player.classList.add('ad-interrupting');")
            assertTrue("An ad has its own length", page.snapshot("playSource(30, 3);").adShowing)
            assertFalse("The page's own video plays", page.snapshot("playSource(600.4, 3);").adShowing)
            assertTrue("Another video's length says nothing", page.snapshot("response.videoDetails.videoId = 'zzzzzzzzzzz';").adShowing)
        }

    private class Page(
        private val web: WebView,
    ) {
        fun run(script: String): String {
            val done = CountDownLatch(1)
            var result = ""
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                web.evaluateJavascript(script) {
                    result = it
                    done.countDown()
                }
            }
            assertTrue(done.await(20, TimeUnit.SECONDS))
            return result
        }

        fun snapshot(before: String = ""): WebPlaybackSnapshot =
            requireNotNull(parseWebPlaybackSnapshot(run(before + "\n" + WEB_PLAYBACK_SNAPSHOT_SCRIPT)))
    }

    private fun onPage(check: (Page) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val loaded = CountDownLatch(1)
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = WebView(instrumentation.targetContext)
            web.settings.javaScriptEnabled = true
            web.webViewClient =
                object : WebViewClient() {
                    override fun onPageFinished(
                        view: WebView,
                        url: String,
                    ) = loaded.countDown()
                }
            web.loadDataWithBaseURL("https://m.youtube.com/watch?v=$VIDEO", PAGE, "text/html", "UTF-8", null)
        }
        try {
            assertTrue(loaded.await(20, TimeUnit.SECONDS))
            check(Page(web))
        } finally {
            instrumentation.runOnMainSync { web.destroy() }
        }
    }

    private companion object {
        const val VIDEO = "abcdefghijk"

        val SEEKS =
            listOf(
                webReplayScript(9f),
                webSeekPausedScript(9f),
                webVideoCommandScript(WebVideoCommand.SeekTo(9_000)),
            )

        val PAGE =
            """
            <html><body><div id="movie_player" class="html5-video-player"></div><script>
            const response = { videoDetails: { videoId: '$VIDEO', lengthSeconds: '600' } };
            window.ytInitialPlayerResponse = response;
            const player = document.getElementById('movie_player');
            const video = document.createElement('video');
            let pauses = 0;
            video._time = 0; video._duration = 600; video._source = 'blob:0';
            Object.defineProperties(video, {
              currentTime: { get: () => video._time, set: (value) => { video._time = value; } },
              duration: { get: () => video._duration }, currentSrc: { get: () => video._source },
              paused: { get: () => false }, readyState: { get: () => 4 }, seeking: { get: () => false }
            });
            video.pause = function() { pauses += 1; };
            video.play = function() { return Promise.resolve(); };
            video.requestVideoFrameCallback = function() {};
            player.appendChild(video);
            let sources = 0;
            function playSource(duration, time) {
              sources += 1;
              video._source = 'blob:' + sources; video._duration = duration; video._time = time;
              video.dispatchEvent(new Event('emptied'));
              video.dispatchEvent(new Event('loadstart'));
              video.dispatchEvent(new Event('playing'));
            }
            </script></body></html>
            """.trimIndent()
    }
}
