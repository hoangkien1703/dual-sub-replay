package com.kienhoang.dualsubreplay.ui

import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * GIF comments on an offline copy of m.youtube.com's comment sheet (spec
 * docs/specs/2026-12-08-comment-gifs.md): the page writes YouTube's "not supported" text, and
 * the app's script puts the GIF from the comment reply in its place, in the right comment.
 */
class CommentGifsWebViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun eachGifReplacesTheNotSupportedTextOfItsOwnComment() {
        val web = page()
        try {
            evaluate(web, "loadComments()")
            assertTrue("two GIFs shown", waitFor(web, "document.querySelectorAll('img[$COMMENT_GIF_ATTRIBUTE]').length === 2"))
            assertEquals(
                "\"https://i.ytimg.com/c_exp/first.webp?size=320|https://i.ytimg.com/c_exp/reply.webp?size=480\"",
                evaluate(
                    web,
                    "[...document.querySelectorAll('.comment')].map(c => (c.querySelector('img') || {}).src || '').filter(Boolean).join('|')",
                ),
            )
            // The pictures loaded, YouTube's text is hidden, and a comment without a GIF is unchanged.
            assertTrue(
                waitFor(web, "[...document.querySelectorAll('img[$COMMENT_GIF_ATTRIBUTE]')].every(i => i.complete && i.naturalWidth > 0)"),
            )
            assertEquals("\"none,none\"", evaluate(web, "[...document.querySelectorAll('.message')].map(m => m.style.display).join(',')"))
            assertEquals("true", evaluate(web, "!document.querySelector('.plain').innerHTML.includes('img')"))

            // The sheet is drawn again (closed and opened): the GIFs come back.
            evaluate(web, "drawComments()")
            assertTrue("GIFs shown again", waitFor(web, "document.querySelectorAll('img[$COMMENT_GIF_ATTRIBUTE]').length === 2"))
        } finally {
            instrumentation.runOnMainSync { web.destroy() }
        }
    }

    private fun page(): WebView {
        val loaded = CountDownLatch(1)
        var web: WebView? = null
        instrumentation.runOnMainSync {
            web =
                WebView(instrumentation.targetContext).apply {
                    settings.javaScriptEnabled = true
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                        WebViewCompat.addDocumentStartJavaScript(this, WEB_COMMENT_GIFS_SCRIPT, setOf("https://m.youtube.com"))
                    }
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView,
                                request: WebResourceRequest,
                            ): WebResourceResponse? {
                                val url = request.url
                                return when {
                                    url.host == "i.ytimg.com" -> response("image/png", Base64.decode(PIXEL, Base64.DEFAULT))
                                    url.path == "/youtubei/v1/next" -> response("application/json", REPLY.toByteArray())
                                    url.host == "m.youtube.com" && url.path == "/watch" -> response("text/html", FIXTURE.toByteArray())
                                    else -> response("text/plain", ByteArray(0))
                                }
                            }

                            override fun onPageFinished(
                                view: WebView,
                                url: String,
                            ) {
                                view.evaluateJavascript(WEB_COMMENT_GIFS_SCRIPT, null)
                                loaded.countDown()
                            }
                        }
                    loadUrl("https://m.youtube.com/watch?v=abcdefghijk")
                }
        }
        assertTrue(loaded.await(20, TimeUnit.SECONDS))
        return web!!
    }

    private fun response(
        type: String,
        body: ByteArray,
    ) = WebResourceResponse(type, "UTF-8", ByteArrayInputStream(body))

    private fun waitFor(
        web: WebView,
        condition: String,
    ): Boolean {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (evaluate(web, "!!($condition)") == "true") return true
            Thread.sleep(100)
        }
        return false
    }

    private fun evaluate(
        web: WebView,
        script: String,
    ): String? {
        val done = CountDownLatch(1)
        var result: String? = null
        instrumentation.runOnMainSync {
            web.evaluateJavascript(script) {
                result = it
                done.countDown()
            }
        }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        return result
    }

    private companion object {
        const val PIXEL = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
        const val NOT_SUPPORTED = "GIFs are not supported on this device"

        /** The comment sheet as m.youtube.com draws it, after its own `/youtubei/v1/next` request. */
        val FIXTURE =
            """
            <html><body><div id="sheet"></div><script>
            window.drawComments = function() {
              document.getElementById('sheet').innerHTML =
                '<div class="thread"><div class="comment"><span>@firstperson</span><span>9 hours ago</span>' +
                '<p>Me when I can finally post GIFs here.</p><p><i class="message">$NOT_SUPPORTED</i></p></div>' +
                '<div class="replies"><div class="comment"><span>@replier</span><p><i class="message">$NOT_SUPPORTED</i></p></div></div></div>' +
                '<div class="thread"><div class="comment plain"><span>@another</span><p>No GIF here</p></div></div>';
            };
            window.loadComments = function() {
              return fetch('/youtubei/v1/next?prettyPrint=false', { method: 'POST', body: '{}' })
                .then(function(reply) { return reply.json(); })
                .then(function() { window.drawComments(); });
            };
            </script></body></html>
            """.trimIndent()

        private fun surface(
            key: String,
            name: String,
            width: Int,
        ) = """{"entityKey":"$key","payload":{"commentSurfaceEntityPayload":{"key":"$key","imageAttachmentViewModel":""" +
            """{"commentImageAttachmentViewModel":{"image":{"sources":[""" +
            """{"url":"https://i.ytimg.com/c_exp/$name.webp?size=$width","width":$width,"height":$width},""" +
            """{"url":"https://i.ytimg.com/c_exp/$name.webp?size=480","width":480,"height":480},""" +
            """{"url":"http://i.ytimg.com/c_exp/$name.webp?plain","width":320,"height":320},""" +
            """{"url":"https://example.com/$name.webp","width":330,"height":330}]},""" +
            """"unavailableText":"$NOT_SUPPORTED","rendererContext":{"accessibilityContext":{"label":"GIF"}}}}}}}"""

        private fun comment(
            key: String,
            author: String,
            text: String,
        ) = """{"entityKey":"$key","payload":{"commentEntityPayload":{"key":"$key","author":{"displayName":"$author"},""" +
            """"properties":{"content":{"content":"$text"}}}}}"""

        /** The reply's GIFs come in another order than the comments, as entity updates do. */
        val REPLY =
            """{"onResponseReceivedEndpoints":[{"items":[""" +
                """{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentKey":"c1","commentSurfaceKey":"s1"}}}},""" +
                """{"commentViewModel":{"commentKey":"c2","commentSurfaceKey":"s2"}}]}],""" +
                """"frameworkUpdates":{"entityBatchUpdate":{"mutations":[""" +
                comment("c2", "@replier", "") + "," + surface("s2", "reply", 200) + "," +
                comment("c3", "@another", "No GIF here") + "," +
                comment("c1", "@firstperson", "Me when I can finally post GIFs here.") + "," + surface("s1", "first", 320) +
                "]}}}"
    }
}
