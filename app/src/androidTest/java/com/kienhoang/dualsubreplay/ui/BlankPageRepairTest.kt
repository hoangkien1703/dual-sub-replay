package com.kienhoang.dualsubreplay.ui

import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * An offline page built like m.youtube.com's: an empty shell that its script fills in on the first drawn
 * frame. Some loads get no frame, which leaves only the video on the live page. No live YouTube.
 */
class BlankPageRepairTest {
    @get:Rule val compose = createComposeRule()

    private val loads = AtomicInteger()
    private val page = AtomicReference<WebView>()

    @Before fun clearLog() = ProblemLog.clear()

    @After fun clearLogAgain() = ProblemLog.clear()

    @Test
    fun anEmptyPageIsLoadedOnceMoreAndFillsIn() {
        showPage(loadsWithoutFrames = 1)
        compose.waitUntil(60_000) { notes().size == 2 }
        assertEquals(2, loads.get())
        assertEquals("1", javascript("document.querySelectorAll('ytm-mobile-topbar-renderer').length"))
        assertTrue(notes().first(), notes().first().startsWith("empty page reloaded; frames 0, loaded yes, view shown yes"))
        assertEquals("page filled in after the reload", notes().last())
    }

    @Test
    fun aPageThatStaysEmptyIsNotReloadedAgainAndAgain() {
        showPage(loadsWithoutFrames = Int.MAX_VALUE)
        compose.waitUntil(60_000) { notes().size == 2 }
        assertTrue(notes().last(), notes().last().startsWith("still empty after a reload"))
        val settled = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        compose.waitUntil(20_000) { System.nanoTime() > settled }
        assertEquals(2, loads.get())
    }

    private fun notes(): List<String> =
        ProblemLog.entries.value
            .filter { it.area == ProblemArea.BLANK_PAGE }
            .map { it.code }

    private fun showPage(loadsWithoutFrames: Int) {
        val controller = YouTubeWebController()
        compose.setContent {
            DualSubTheme {
                CompositionLocalProvider(
                    LocalYouTubeRequestInterceptor provides { view, request ->
                        page.set(view)
                        val html =
                            if (request.isForMainFrame) {
                                pageHtml(frames = loads.incrementAndGet() > loadsWithoutFrames)
                            } else {
                                ""
                            }
                        WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray()))
                    },
                ) {
                    SingleYouTubePage(
                        initialUrl = "https://m.youtube.com/watch?v=abcdefghijk",
                        navigationRequestId = 0L,
                        controller = controller,
                        onPageChanged = {},
                        onPlaybackSecond = { _, _, _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    private fun javascript(script: String): String {
        val done = CountDownLatch(1)
        val result = AtomicReference<String>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            page.get().evaluateJavascript(script) {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("WebView script did not complete", done.await(10, TimeUnit.SECONDS))
        return result.get()
    }

    private fun pageHtml(frames: Boolean): String =
        """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width"></head><body>
        <script>if (!$frames) window.requestAnimationFrame = function() { return 1; };</script>
        <div id="app"><ytm-header id="header"><header class="ghost-header"></header></ytm-header></div>
        <video style="width:100%;height:200px"></video>
        <script>
        requestAnimationFrame(function() {
          document.getElementById('header').innerHTML = '<ytm-mobile-topbar-renderer>YouTube</ytm-mobile-topbar-renderer>';
        });
        </script>
        </body></html>
        """.trimIndent()
}
