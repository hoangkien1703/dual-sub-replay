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

/** A made-up video page with YouTube's element names and layers: which one is on top where bar and list meet. */
class SearchListOnTopWebViewTest {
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
    fun theSearchListCoversTheBarOnlyWhileSearchIsOpen() {
        setMode("searching")
        assertEquals("YouTube's own page has the bar on top", "\"bar\"", onTop())

        assertEquals("true", javascript(WEB_SEARCH_ON_TOP_SCRIPT))
        assertEquals("\"list\"", onTop())

        setMode("watch")
        assertEquals("The bar is back once search closes", "\"bar\"", onTop())
        assertEquals("\"4\"", javascript("getComputedStyle(document.getElementById('header-bar')).zIndex"))

        javascript(WEB_SEARCH_ON_TOP_SCRIPT)
        assertEquals("1", javascript("document.querySelectorAll('#$YOUTUBE_SEARCH_ON_TOP_STYLE_ID').length"))
    }

    private fun setMode(mode: String) = javascript("document.querySelector('.mobile-topbar-header').dataset.mode = '$mode'")

    private fun onTop() = javascript("document.elementFromPoint(20, 60).id")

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
            <!doctype html><html><head><meta name="viewport" content="width=device-width"><style>
              #header-bar { position: fixed; top: 0; left: 0; right: 0; height: 40px; z-index: 4; }
              #list { position: fixed; top: 40px; left: 0; right: 0; height: 100px; z-index: 2010; background: white; }
              #bar { position: fixed; top: 50px; left: 0; right: 0; height: 30px; z-index: 20; background: gray; }
            </style></head><body>
              <ytm-mobile-topbar-renderer id="header-bar">
                <header class="mobile-topbar-header" data-mode="watch"><div id="list">past searches</div></header>
              </ytm-mobile-topbar-renderer>
              <ytm-related-chip-cloud-renderer id="bar">All</ytm-related-chip-cloud-renderer>
            </body></html>
        """
    }
}
