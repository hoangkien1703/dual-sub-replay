package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * An offline page that opens dialogs the way m.youtube.com does (seen 2026-12-25): the box and the dim layer
 * in one `dialog-container`, the video paused, the page locked, and only the box's own X undoing it all.
 */
class CloseAppPopupWebViewTest {
    @Test
    fun theAppPopupIsClosedByItsOwnButtonAndTheVideoPlaysOn() =
        onPage { page ->
            assertEquals("\"open,paused,locked\"", page.run("open(message(APP)); look()"))
            page.run("closeDialog()")

            page.run(WEB_CLOSE_APP_POPUP_SCRIPT)
            page.run("open(message(APP))")
            assertEquals("\"closed,playing,free\"", page.run("look()"))
            assertEquals("Pressed once", "1", page.run("presses"))

            // The next video's pop-up goes too, and installing twice changes nothing.
            page.run(WEB_CLOSE_APP_POPUP_SCRIPT)
            page.run("open(message('<a href=\"vnd.youtube:abc\">Mở</a>'))")
            assertEquals("\"closed,playing,free\"", page.run("look()"))
            assertEquals("2", page.run("presses"))
        }

    @Test
    fun aPopupAlreadyOpenOrFilledInLaterIsClosedToo() =
        onPage { page ->
            page.run("open(message(APP))")
            page.run(WEB_CLOSE_APP_POPUP_SCRIPT)
            assertEquals("\"closed,playing,free\"", page.run("look()"))

            page.run("open('')")
            assertEquals("\"open,paused,locked\"", page.run("look()"))
            page.run("fill(message(APP))")
            assertEquals("\"closed,playing,free\"", page.run("look()"))
        }

    @Test
    fun everyOtherBoxStaysOpen() =
        onPage { page ->
            page.run(WEB_CLOSE_APP_POPUP_SCRIPT)
            listOf(
                // Tapping Like while signed out: the app link beside Cancel and Sign in.
                "'<yt-dialog-view-model>' + APP + '<button>Cancel</button><button>Sign in</button></yt-dialog-view-model>'",
                // The same kind of box with another message, such as the one about ad blockers.
                "message('<a href=\"https://support.google.com/youtube\">Learn more</a>')",
                "message('<button>Allow ads</button>')",
                "message(APP + '<a href=\"https://accounts.google.com/\">Sign in</a>')",
                "message(APP + '<button>Settings</button>')",
                "message('')",
                "message(APP).replace('enforcementMessageViewModelDismissButton', 'other')",
            ).forEach { box ->
                page.run("open($box)")
                assertEquals(box, "\"open,paused,locked\"", page.run("look()"))
                page.run("closeDialog()")
            }
            assertEquals("0", page.run("presses"))
        }

    @Test
    fun aCloseButtonThatDoesNotWorkIsLeftAfterAFewPresses() =
        onPage { page ->
            page.run(WEB_CLOSE_APP_POPUP_SCRIPT)
            page.run("stuck = true; open(message(APP))")
            Thread.sleep(4_000)
            assertEquals("$APP_POPUP_MAX_PRESSES", page.run("presses"))
            assertEquals("The person still sees it", "\"open,paused,locked\"", page.run("look()"))
        }

    @Test
    fun otherSitesAreLeftAlone() =
        onPage("https://example.com/watch") { page ->
            assertEquals("false", page.run(WEB_CLOSE_APP_POPUP_SCRIPT))
            page.run("open(message(APP))")
            assertEquals("\"open,paused,locked\"", page.run("look()"))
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
    }

    private fun onPage(
        address: String = "https://m.youtube.com/watch?v=abcdefghijk",
        check: (Page) -> Unit,
    ) {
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
            web.loadDataWithBaseURL(address, PAGE, "text/html", "UTF-8", null)
        }
        try {
            assertTrue(loaded.await(20, TimeUnit.SECONDS))
            check(Page(web))
        } finally {
            instrumentation.runOnMainSync { web.destroy() }
        }
    }

    private companion object {
        val PAGE =
            """
            <html><body><div id="app">page</div><script>
            const APP = '<a href="intent://m.youtube.com/watch?v=abcdefghijk#Intent;' +
              'package=com.google.android.youtube;scheme=vnd.youtube;end;">Watch</a>';
            let presses = 0, playing = true, stuck = false;
            function message(buttons) {
              return '<yt-enforcement-message-view-model><div class="enforcementMessageViewModelDismissButton">' +
                '<button onclick="presses += 1; if (!stuck) closeDialog();">X</button></div>' +
                '<div class="enforcementMessageViewModelButtons">' + buttons + '</div></yt-enforcement-message-view-model>';
            }
            function fill(box) { document.querySelector('#dialog-container dialog').innerHTML = box; }
            function open(box) {
              const container = document.createElement('div');
              container.id = 'dialog-container';
              container.innerHTML = '<dialog open></dialog><ytw-scrim><button></button></ytw-scrim>';
              document.body.appendChild(container);
              fill(box);
              playing = false;
              document.body.style.position = 'fixed';
              document.getElementById('app').inert = true;
            }
            function closeDialog() {
              document.getElementById('dialog-container').remove();
              playing = true;
              document.body.style.position = '';
              document.getElementById('app').inert = false;
            }
            function look() {
              const locked = document.body.style.position === 'fixed' || document.getElementById('app').inert;
              return [document.getElementById('dialog-container') ? 'open' : 'closed',
                playing ? 'playing' : 'paused', locked ? 'locked' : 'free'].join(',');
            }
            </script></body></html>
            """.trimIndent()
    }
}
