package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.kienhoang.dualsubreplay.translation.onWifi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The first YouTube page after the welcome pages (owner report, 2026-12-15: it loads a bit longer on the first open
 * after install). The setup pages show no web page, so when setup ends everything starts cold at once: the phone's web
 * engine (the first web view in the app's life is the slow one), the connection to YouTube, and YouTube's own scripts
 * and styles. While the person reads the setup pages, this gets them ready:
 * - it starts the web engine, on any network;
 * - on Wi-Fi it also opens YouTube's home page once in a hidden web view that is never shown, so the connection, the
 *   shared web cache and YouTube's first cookies are ready when the real page opens. Not on mobile data, where it
 *   would cost the person a second download of the page.
 * It waits for the app-open animation and a little more, so it never makes the welcome animations stutter. The hidden
 * page is closed once it has loaded, after WARM_UP_PAGE_MAX_MS at most, or as soon as setup ends.
 */

/** How long after the app-open animation the warm-up starts (the welcome logo intro plays first). */
internal const val WARM_UP_START_DELAY_MS = 2_500L

/** The longest the hidden page may load; a slow network shouldn't keep it around. */
internal const val WARM_UP_PAGE_MAX_MS = 20_000L

/** After the hidden page has loaded, it stays this long so the scripts it starts can fetch their files too. */
internal const val WARM_UP_SETTLE_MS = 2_000L

/** Put on the setup pages: gets the YouTube page ready to open quickly when setup ends. */
@Composable
internal fun WarmUpYouTubeDuringSetup() {
    val context = LocalContext.current
    LaunchedEffect(context) {
        snapshotFlow { AppOpenMotion.finished }.first { it }
        delay(WARM_UP_START_DELAY_MS)
        if (!context.onWifi()) {
            // Starting the engine downloads nothing.
            runCatching { WebSettings.getDefaultUserAgent(context) }
            return@LaunchedEffect
        }
        val page = runCatching { hiddenYouTubePage(context) }.getOrNull() ?: return@LaunchedEffect
        try {
            withTimeoutOrNull(WARM_UP_PAGE_MAX_MS) {
                page.loaded.await()
                delay(WARM_UP_SETTLE_MS)
            }
        } finally {
            page.webView.destroySafely()
        }
    }
}

private class HiddenPage(
    val webView: WebView,
    val loaded: CompletableDeferred<Unit>,
)

/** YouTube's home page in a web view that is never put on screen, with the same settings as the real page. */
@SuppressLint("SetJavaScriptEnabled")
private fun hiddenYouTubePage(context: Context): HiddenPage {
    val loaded = CompletableDeferred<Unit>()
    val webView =
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.applyEmbeddedSecurityPolicy()
            settings.mediaPlaybackRequiresUserGesture = true
            settings.setSupportMultipleWindows(false)
            webViewClient =
                object : WebViewClient() {
                    override fun onPageFinished(
                        view: WebView,
                        url: String?,
                    ) {
                        loaded.complete(Unit)
                    }
                }
            loadUrl(YOUTUBE_HOME_URL)
        }
    return HiddenPage(webView, loaded)
}
