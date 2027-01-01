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

    @Test
    fun aBusyWatchPageWithStarvedIdleStartupFillsInWithoutReloading() {
        showHtml { starvedIdleWatchHtml() }
        compose.waitUntil(30_000) {
            page.get() != null && javascript("document.querySelectorAll('ytm-mobile-topbar-renderer').length") == "1"
        }
        assertEquals(1, loads.get())
        assertTrue("Unexpected blank-page problem notes: ${notes()}", notes().isEmpty())
        val wakes = javascript("window.__dualSubShellWake ? window.__dualSubShellWake.wakes : 0").toInt()
        assertTrue("Expected idle wake script to advance both stages, got $wakes", wakes >= 2)
    }

    private fun notes(): List<String> =
        ProblemLog.entries.value
            .filter { it.area == ProblemArea.BLANK_PAGE }
            .map { it.code }

    private fun showPage(loadsWithoutFrames: Int) {
        showHtml { loadNumber -> pageHtml(frames = loadNumber > loadsWithoutFrames) }
    }

    private fun showHtml(htmlForLoad: (Int) -> String) {
        val controller = YouTubeWebController()
        compose.setContent {
            DualSubTheme {
                CompositionLocalProvider(
                    LocalYouTubeRequestInterceptor provides { view, request ->
                        page.set(view)
                        val html = if (request.isForMainFrame) htmlForLoad(loads.incrementAndGet()) else ""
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

    /**
     * Mirrors m.youtube.com's watch-page scheduler (issue #649): two sequential priority-0 stages
     * scheduled with `requestIdleCallback(..., { timeout: 3000 })`, starved by busy frames and
     * cancelled/restarted every 100 ms by higher-priority work. Without `WEB_SHELL_IDLE_WAKE_SCRIPT`
     * it stays on `.ghost-header` past the 5 s blank-page limit and triggers a reload.
     */
    private fun starvedIdleWatchHtml(): String =
        """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width"></head><body>
        <div id="app"><ytm-header id="header"><header class="ghost-header"></header></ytm-header></div>
        <video style="width:100%;height:200px"></video>
        <script>
        (function() {
          var stage = 0;
          var idleId = 0;
          var startedAt = performance.now();
          function spin() {
            if (stage < 2 && performance.now() - startedAt < 9000) {
              var until = performance.now() + 18;
              while (performance.now() < until) {}
              window.requestAnimationFrame(spin);
            }
          }
          function schedule() {
            if (stage >= 2 || idleId) return;
            idleId = window.requestIdleCallback(function() {
              idleId = 0;
              stage += 1;
              if (stage === 1) {
                schedule();
              } else if (stage === 2) {
                document.getElementById('header').innerHTML =
                  '<ytm-mobile-topbar-renderer>YouTube</ytm-mobile-topbar-renderer>';
              }
            }, { timeout: 3000 });
          }
          window.requestAnimationFrame(spin);
          schedule();
          var timer = window.setInterval(function() {
            if (stage >= 2 || performance.now() - startedAt >= 9000) {
              window.clearInterval(timer);
              return;
            }
            if (idleId) {
              window.cancelIdleCallback(idleId);
              idleId = 0;
              schedule();
            }
          }, 100);
        })();
        </script>
        </body></html>
        """.trimIndent()
}
