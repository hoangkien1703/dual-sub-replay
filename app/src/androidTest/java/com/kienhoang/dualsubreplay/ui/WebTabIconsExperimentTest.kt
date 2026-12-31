package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline WebView test proving Explore's WebBrowserScreen captures a page's favicon via
 * WebChromeClient.onReceivedIcon, persists it under noBackupFilesDir, survives BackgroundMemory
 * trims by reloading from disk, and deletes it when pruned. Also proves that a tab which moves on
 * to another site never files the site it left's logo under the new one.
 */
class WebTabIconsExperimentTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var composeRoot: View
    private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)

    @Before
    fun resetIcons() {
        WebTabIcons.clear(context)
    }

    @After
    fun cleanUp() {
        running.set(false)
        runCatching { server?.close() }
        WebTabIcons.clear(context)
    }


    private val log = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val bad = java.util.concurrent.ConcurrentLinkedQueue<String>()

    @Before
    fun catchCrashes() {
        Thread.setDefaultUncaughtExceptionHandler { t, e -> bad.add("${t.name}:$e@${e.stackTrace.take(4)}") }
    }

    private fun poll(ms: Long, done: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (done()) return true
            Thread.sleep(5)
        }
        return done()
    }

    /** mode A: body of next held. B: whole answer of next held. C: logo and next released together. D: like B, no wait for next's request. */
    private fun rounds(mode: String, count: Int) {
        val page = openSiteWithLargeLogo()
        var ok = 0
        var lost = 0
        var wrong = 0
        var notAsked = 0
        var nextNotAsked = 0
        var startedBeforeLogo = 0
        var lostStarted = 0
        var urlIsNext = 0
        for (i in 0 until count) {
            if (bad.isNotEmpty()) break
            log.clear()
            val logoAsked = CountDownLatch(1)
            val nextAsked = CountDownLatch(1)
            val sendLogo = CountDownLatch(1)
            val sendNext = CountDownLatch(1)
            val slow = "https://slow$i.example/"
            val next = "https://next$i.example/"
            val sites =
                sites() +
                    mapOf(
                        slow to { htmlReply("/logo.png") },
                        slow + "logo.png" to {
                            WebResourceResponse("image/png", null, HeldStream(pngLogo(SMALL_LOGO_PX), sendLogo, logoAsked))
                        },
                        next to {
                            nextAsked.countDown()
                            if (mode == "A" || mode == "C") {
                                WebResourceResponse("text/html", "utf-8", HeldStream(html(null).toByteArray(), sendNext))
                            } else {
                                sendNext.await(30, TimeUnit.SECONDS)
                                htmlReply(null)
                            }
                        },
                    )
            page.open(slow, sites)
            if (!logoAsked.await(10, TimeUnit.SECONDS)) notAsked++
            page.open(next, sites)
            if (mode == "B" && !nextAsked.await(5, TimeUnit.SECONDS)) nextNotAsked++
            if (mode == "C") {
                nextAsked.await(5, TimeUnit.SECONDS)
                if (i % 2 == 0) sendNext.countDown()
                Thread.sleep((i % 7).toLong())
            }
            sendLogo.countDown()
            if (mode == "C") sendNext.countDown()
            val got = poll(3_000L) { WebTabIcons.cached("slow$i.example") != null || (mode == "C" && log.contains("F$next")) }
            val started = log.contains("S$next")
            if (compose.runOnUiThread { page.url } == next) urlIsNext++
            if (got && WebTabIcons.cached("slow$i.example") != null) {
                ok++
                if (started) startedBeforeLogo++
            } else {
                lost++
                if (started) lostStarted++
            }
            sendNext.countDown()
            poll(5_000L) { log.contains("F$next") }
            Thread.sleep(60)
            if (WebTabIcons.cached("next$i.example") != null) wrong++
        }
        throw AssertionError(
            "EXP $mode bad=${bad.firstOrNull()?.take(250)} n=$count ok=$ok lost=$lost WRONG=$wrong logoNotAsked=$notAsked nextNotAsked=$nextNotAsked " +
                "okButNextStarted=$startedBeforeLogo lostAndNextStarted=$lostStarted urlIsNext=$urlIsNext wv=" +
                WebView.getCurrentWebViewPackage()?.versionName,
        )
    }

    @Test fun modeA1() = rounds("A", 40)

    @Test fun modeB1() = rounds("B", 80)

    @Test fun modeC1() = rounds("C", 80)

    @Test fun modeC2() = rounds("C", 80)

    private fun openSiteWithLargeLogo(): WebView {
        val socket = startFaviconServer(pngLogo(LARGE_LOGO_PX))
        showBrowser("http://$LOCAL_HOST:${socket.localPort}/")
        waitForLogo(LOCAL_HOST, LARGE_LOGO_PX)
        return compose.runOnUiThread { checkNotNull(findWebView(composeRoot)) }
    }

    private fun waitForLogo(
        host: String,
        width: Int,
    ) = compose.waitUntil(20_000L) { WebTabIcons.cached(host)?.image?.width == width }

    private fun findWebView(view: View): WebView? =
        when (view) {
            is WebView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
            else -> null
        }

    /** Loads [url] with the browser's own client still in charge and every request answered from [sites]. */
    private fun WebView.open(
        url: String,
        sites: Map<String, () -> WebResourceResponse>,
    ) = compose.runOnUiThread {
        val current = webViewClient
        val browser = if (current is OfflineSites) current.browser else current
        webViewClient = OfflineSites(browser, sites, log, bad)
        loadUrl(url)
    }

    private fun sites(): Map<String, () -> WebResourceResponse> =
        mapOf(
            "https://small.example/" to { htmlReply("/logo.png") },
            "https://small.example/logo.png" to {
                WebResourceResponse("image/png", null, pngLogo(SMALL_LOGO_PX).inputStream())
            },
            "https://plain.example/" to { htmlReply(null) },
        )

    private fun htmlReply(icon: String?) = WebResourceResponse("text/html", "utf-8", html(icon).byteInputStream())

    private fun html(icon: String?): String {
        val link = icon?.let { "<link rel=\"icon\" type=\"image/png\" href=\"$it\">" }.orEmpty()
        return "<!doctype html><html><head><title>Local Site</title>$link</head><body>Hello</body></html>"
    }

    private class OfflineSites(
        val browser: WebViewClient,
        private val sites: Map<String, () -> WebResourceResponse>,
        private val log: java.util.Queue<String>,
        private val bad: java.util.Queue<String>,
    ) : WebViewClient() {
        override fun onRenderProcessGone(
            view: WebView,
            detail: android.webkit.RenderProcessGoneDetail,
        ): Boolean {
            bad.add("rendererGone crashed=${detail.didCrash()} after ${log.toList()}")
            return true
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse =
            sites[request.url.toString()]?.invoke()
                ?: WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArray(0).inputStream())

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean = browser.shouldOverrideUrlLoading(view, request)

        override fun onPageStarted(
            view: WebView,
            url: String?,
            favicon: Bitmap?,
        ) {
            browser.onPageStarted(view, url, favicon)
            log.add("S$url")
        }

        override fun onPageFinished(
            view: WebView,
            url: String?,
        ) {
            browser.onPageFinished(view, url)
            log.add("F$url")
        }
    }

    /** A reply whose body waits for [release]; [asked] opens when the page starts reading it. */
    private class HeldStream(
        bytes: ByteArray,
        private val release: CountDownLatch,
        private val asked: CountDownLatch? = null,
    ) : InputStream() {
        private val body = bytes.inputStream()

        override fun read(): Int {
            hold()
            return body.read()
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            hold()
            return body.read(buffer, offset, length)
        }

        private fun hold() {
            asked?.countDown()
            release.await(30, TimeUnit.SECONDS)
        }
    }

    private fun showBrowser(pageUrl: String) {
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
                    initialUrl = pageUrl,
                    navigationRequestId = 1L,
                    state = DualSubUiState(),
                    exploreActions = exploreActions,
                    account = MAIN_TAB_ACCOUNT,
                    onPageChanged = {},
                    onPageTitle = { _, _ -> },
                    settings = WebVideoSettings({}, {}, { _, _ -> }, {}),
                )
            }
        }
    }

    private fun startFaviconServer(iconBytes: ByteArray): ServerSocket {
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = socket
        running.set(true)
        val worker =
            Thread {
                while (running.get()) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    runCatching { client.use { serveFaviconRequest(it, iconBytes) } }
                }
            }
        worker.isDaemon = true
        worker.start()
        return socket
    }

    private fun serveFaviconRequest(
        socket: Socket,
        iconBytes: ByteArray,
    ) {
        val reader = socket.getInputStream().bufferedReader()
        val requestLine = reader.readLine().orEmpty()
        while (true) {
            val line = reader.readLine()
            if (line.isNullOrEmpty()) break
        }
        val out = socket.getOutputStream()
        val isIcon = requestLine.startsWith("GET /logo.png")
        val contentType = if (isIcon) "image/png" else "text/html; charset=utf-8"
        val payload = if (isIcon) iconBytes else html("/logo.png").toByteArray()
        val header =
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${payload.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(payload)
        out.flush()
    }

    private fun pngLogo(size: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(66, 133, 244)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2f, paint)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    private companion object {
        const val LOCAL_HOST = "127.0.0.1"
        const val SMALL_LOGO_PX = 32
        const val LARGE_LOGO_PX = 64
    }
}
