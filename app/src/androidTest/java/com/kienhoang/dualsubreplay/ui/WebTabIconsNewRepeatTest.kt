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
@org.junit.runner.RunWith(org.junit.runners.Parameterized::class)
class WebTabIconsNewRepeatTest(private val round: Int) {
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

    @Test
    fun webBrowserCapturesFaviconCachesToDiskReloadsAfterMemoryTrimAndPrunes() {
        val socket = startFaviconServer(pngLogo(SMALL_LOGO_PX))

        val pageUrl = "http://127.0.0.1:${socket.localPort}/"
        showBrowser(pageUrl)

        val expectedFile = File(WebTabIcons.iconDir(context), webTabIconFileName("127.0.0.1"))
        compose.waitUntil(20_000L) {
            WebTabIcons.cached("127.0.0.1") != null && expectedFile.isFile && expectedFile.length() > 0L
        }
        assertFalse("Cached filename must not expose raw host", expectedFile.name.contains("127.0.0.1"))

        BackgroundMemory.releaseAll()
        assertNull("BackgroundMemory must free RAM cache", WebTabIcons.cached("127.0.0.1"))

        val reloaded = runBlocking { WebTabIcons.loadFromDisk(context, "127.0.0.1") }
        assertNotNull("Icon must reload from local disk after memory trim", reloaded)
        assertNotNull(WebTabIcons.cached("127.0.0.1"))

        WebTabIcons.pruneSync(context, emptySet())
        assertFalse("Pruning closed tabs must remove cached disk icon", expectedFile.exists())
        val remaining = WebTabIcons.iconDir(context).listFiles()
        assertTrue(remaining.isNullOrEmpty())
    }

    @Test
    fun movingToASiteWithASmallerLogoShowsThatSitesOwnLogo() {
        val page = openSiteWithLargeLogo()
        page.open("https://small.example/", sites())

        waitForLogo("small.example", SMALL_LOGO_PX)

        BackgroundMemory.releaseAll()
        val saved = runBlocking { WebTabIcons.loadFromDisk(context, "small.example") }
        assertEquals("The saved copy must be the new site's logo too", SMALL_LOGO_PX, saved?.image?.width)
        val left = runBlocking { WebTabIcons.loadFromDisk(context, LOCAL_HOST) }
        assertEquals("The site that was left keeps its own logo", LARGE_LOGO_PX, left?.image?.width)
    }

    @Test
    fun movingToASiteWithoutALogoKeepsTheGlobe() {
        val page = openSiteWithLargeLogo()
        page.open("https://plain.example/", sites())
        compose.waitUntil(20_000L) { compose.runOnUiThread { page.url == "https://plain.example/" && page.progress == 100 } }

        // Icons are filed one after another, so once the next site's logo is in, plain.example's turn has passed.
        page.open("https://small.example/", sites())
        compose.waitUntil(20_000L) { WebTabIcons.cached("small.example") != null }

        assertNull("A site without a logo must not get the last site's", WebTabIcons.cached("plain.example"))
        assertFalse(File(WebTabIcons.iconDir(context), webTabIconFileName("plain.example")).exists())
    }

    @Test
    fun aLogoThatArrivesWhileTheNextSiteIsLoadingStaysWithItsOwnSite() {
        val page = openSiteWithLargeLogo()
        val logoAsked = CountDownLatch(1)
        val sendLogo = CountDownLatch(1)
        val nextPageAsked = CountDownLatch(1)
        val sendNextPage = CountDownLatch(1)
        val sites =
            sites() +
                mapOf(
                    "https://slow.example/" to { htmlReply("/logo.png") },
                    "https://slow.example/logo.png" to {
                        WebResourceResponse("image/png", null, HeldStream(pngLogo(SMALL_LOGO_PX), sendLogo, logoAsked))
                    },
                    // Holds the whole answer, not only its body: once WebView has the headers it may switch to
                    // the next page, and that cancels the logo the page before it is still loading.
                    "https://next.example/" to {
                        nextPageAsked.countDown()
                        sendNextPage.await(30, TimeUnit.SECONDS)
                        htmlReply(null)
                    },
                )
        try {
            page.open("https://slow.example/", sites)
            assertTrue("The page must ask for its logo", logoAsked.await(20, TimeUnit.SECONDS))
            page.open("https://next.example/", sites)
            assertTrue("The next site must be loading", nextPageAsked.await(20, TimeUnit.SECONDS))
            sendLogo.countDown()

            waitForLogo("slow.example", SMALL_LOGO_PX)
            assertNull("The next site must not get the logo of the one before", WebTabIcons.cached("next.example"))
        } finally {
            sendLogo.countDown()
            sendNextPage.countDown()
        }
    }

    @Test
    fun aLogoThatArrivesAfterTheNextSiteOpenedIsNotGivenToIt() {
        val page = openSiteWithLargeLogo()
        val logoAsked = CountDownLatch(1)
        val sendLogo = CountDownLatch(1)
        val restOfNextPage = CountDownLatch(1)
        val sites =
            sites() +
                mapOf(
                    "https://slow.example/" to { htmlReply("/logo.png") },
                    "https://slow.example/logo.png" to {
                        WebResourceResponse("image/png", null, HeldStream(pngLogo(SMALL_LOGO_PX), sendLogo, logoAsked))
                    },
                    "https://next.example/" to {
                        WebResourceResponse("text/html", "utf-8", HeldStream(html(null).toByteArray(), restOfNextPage))
                    },
                )
        try {
            page.open("https://slow.example/", sites)
            assertTrue("The page must ask for its logo", logoAsked.await(20, TimeUnit.SECONDS))
            page.open("https://next.example/", sites)
            compose.waitUntil(20_000L) {
                compose.runOnUiThread { page.copyBackForwardList().currentItem?.url == "https://next.example/" }
            }
            sendLogo.countDown()
            // WebView may drop a logo this late. If it delivers it, that happens while the next page still loads.
            runCatching { compose.waitUntil(LATE_LOGO_MS) { WebTabIcons.cached("slow.example") != null } }
            assertNull("The next site must not get the logo of the one before", WebTabIcons.cached("next.example"))
            restOfNextPage.countDown()
            compose.waitUntil(20_000L) { compose.runOnUiThread { page.progress == 100 } }

            page.open("https://small.example/", sites)
            waitForLogo("small.example", SMALL_LOGO_PX)
            assertNull("The next site must not get the logo of the one before", WebTabIcons.cached("next.example"))
        } finally {
            sendLogo.countDown()
            restOfNextPage.countDown()
        }
    }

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
        webViewClient = OfflineSites(browser, sites)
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
    ) : WebViewClient() {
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
        ) = browser.onPageStarted(view, url, favicon)

        override fun onPageFinished(
            view: WebView,
            url: String?,
        ) = browser.onPageFinished(view, url)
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

    companion object {
        @JvmStatic
        @org.junit.runners.Parameterized.Parameters(name = "{0}")
        fun rounds() = (1..30).toList()

        const val LOCAL_HOST = "127.0.0.1"
        const val SMALL_LOGO_PX = 32
        const val LARGE_LOGO_PX = 64
        const val LATE_LOGO_MS = 2_000L
    }
}
