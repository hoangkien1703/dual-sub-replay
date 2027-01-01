package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * YouTube moves from page to page without loading a new one (history.pushState). "Open" in Browse the web's YouTube bar
 * must still open the video on screen, not the page the tab first loaded. Offline: every request gets an empty page.
 */
class WebBrowserOpenInYouTubeTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var composeRoot: View

    @Test
    fun openTakesTheVideoThatYouTubeMovedToWithoutLoadingAPage() {
        val pages = CopyOnWriteArrayList<String>()
        val opened = mutableListOf<String>()
        showBrowser(onPage = { pages += it }, onOpen = { opened += it })
        val page = compose.runOnIdle { checkNotNull(findWebView(composeRoot)) }
        compose.runOnUiThread {
            page.webViewClient = OfflinePages(page.webViewClient)
            page.loadUrl(HOME)
        }
        compose.waitUntil(20_000L) { compose.runOnUiThread { page.url == HOME && page.progress == 100 } }

        compose.runOnUiThread { page.evaluateJavascript("history.pushState({}, '', '/watch?v=dQw4w9WgXcQ')", null) }
        compose.waitUntil(20_000L) { "https://m.youtube.com/watch?v=dQw4w9WgXcQ" in pages }
        compose.onNodeWithTag("web_youtube_prompt_open").performClick()

        compose.runOnIdle { assertEquals(listOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ"), opened) }
    }

    private fun showBrowser(
        onPage: (String) -> Unit,
        onOpen: (String) -> Unit,
    ) {
        val exploreActions =
            ExploreActions(
                transcribe = { _, _ -> AiSubtitlePart("en", emptyList()) },
                translate = { _, _, lines -> lines },
                selectWord = {},
            )
        compose.setContent {
            composeRoot = LocalView.current.rootView
            DualSubTheme {
                WebBrowserScreen(
                    // Nothing answers here, so the test never reaches the internet.
                    initialUrl = "http://127.0.0.1:9/",
                    navigationRequestId = 1L,
                    state = DualSubUiState(),
                    exploreActions = exploreActions,
                    account = MAIN_TAB_ACCOUNT,
                    onPageChanged = onPage,
                    onPageTitle = { _, _ -> },
                    settings = WebVideoSettings({}, {}, { _, _ -> }, {}),
                    onOpenInMainYouTube = { url, _, _ -> onOpen(url) },
                )
            }
        }
    }

    private fun findWebView(view: View): WebView? =
        when (view) {
            is WebView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
            else -> null
        }

    /** The browser's own client stays in charge; only the answers are made up. */
    private class OfflinePages(
        private val browser: WebViewClient,
    ) : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ) = WebResourceResponse("text/html", "utf-8", "<!doctype html><title>YouTube</title><body>Hello</body>".byteInputStream())

        override fun onPageStarted(
            view: WebView,
            url: String?,
            favicon: Bitmap?,
        ) = browser.onPageStarted(view, url, favicon)

        override fun doUpdateVisitedHistory(
            view: WebView,
            url: String?,
            isReload: Boolean,
        ) = browser.doUpdateVisitedHistory(view, url, isReload)

        override fun onPageFinished(
            view: WebView,
            url: String?,
        ) = browser.onPageFinished(view, url)
    }

    private companion object {
        const val HOME = "https://m.youtube.com/"
    }
}
