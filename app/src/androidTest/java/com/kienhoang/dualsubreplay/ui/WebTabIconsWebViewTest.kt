package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline WebView test proving Explore's WebBrowserScreen captures a page's favicon via
 * WebChromeClient.onReceivedIcon, persists it under noBackupFilesDir, survives BackgroundMemory
 * trims by reloading from disk, and deletes it when pruned.
 */
class WebTabIconsWebViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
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
        val socket = startFaviconServer(syntheticPngLogo())

        val pageUrl = "http://127.0.0.1:${socket.localPort}/"
        val exploreActions =
            ExploreActions(
                transcribe = { _, _ -> AiSubtitlePart("en", emptyList()) },
                translate = { _, _, lines -> lines },
                selectWord = {},
            )
        compose.setContent {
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
        val html =
            "<!doctype html><html><head><title>Local Site</title>" +
                "<link rel=\"icon\" type=\"image/png\" href=\"/logo.png\">" +
                "</head><body>Hello</body></html>"
        val payload = if (isIcon) iconBytes else html.toByteArray()
        val header =
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${payload.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(payload)
        out.flush()
    }

    private fun syntheticPngLogo(): ByteArray {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(66, 133, 244)
        canvas.drawCircle(16f, 16f, 14f, paint)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }
}
