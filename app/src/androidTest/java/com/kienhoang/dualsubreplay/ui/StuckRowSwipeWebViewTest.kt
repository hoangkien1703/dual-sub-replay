package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val FEED_PAGE = "https://m.youtube.com/feed/you"
private const val SETTLE_MS = 1_500L

/**
 * Real touches on rows of made-up videos: one that scrolls, one the page keeps still, and one whose page scrolls it
 * straight back (owner report 2026-12-25). No live YouTube.
 */
class StuckRowSwipeWebViewTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val page = AtomicReference<WebView>()

    @Before fun clearLog() = ProblemLog.clear()

    @After fun clearLogAgain() = ProblemLog.clear()

    @Test
    fun aRowThatScrollsIsLeftToThePage() {
        showPage()
        swipeRow("own", fromPart = 0.85f, toPart = 0.2f)
        assertTrue("The row moved: ${left("own")}", left("own") < -80)
        assertEquals(emptyList<String>(), notes())
    }

    @Test
    fun rowsThatStayStillFollowTheFingerAndAreNoted() {
        assumeTrue(movesStuckRows())
        showPage()
        listOf("stuck" to "moved by our scroll; ", "paged" to "moved by our slide; ").forEach { (row, note) ->
            ProblemLog.clear()
            swipeRow(row, fromPart = 0.85f, toPart = 0.2f)
            val once = left(row)
            assertTrue("$row moved: $once", once < -80)
            assertTrue("$row noted: ${notes()}", notes().size == 1 && notes().single().startsWith(note))
            swipeRow(row, fromPart = 0.85f, toPart = 0.2f)
            assertTrue("$row went on from there: ${left(row)}", left(row) < once - 80)
            repeat(3) { swipeRow(row, fromPart = 0.2f, toPart = 0.85f) }
            assertEquals("$row stops at its first video", 0, left(row))
        }
        assertEquals("A swipe opens no video", "0", javascript("clicks"))
    }

    @Test
    fun scrollingThePageAndTapsStayAsTheyAre() {
        showPage()
        val (x, y) = middleOf("stuck")
        touch(x to y, x to y)
        compose.waitUntil(5_000) { javascript("clicks") == "1" }
        touch(x to y, x + 10f to y * 0.3f)
        Thread.sleep(SETTLE_MS)
        assertTrue("The page scrolled", javascript("Math.round(window.scrollY)").toInt() > 50)
        listOf("own", "stuck", "paged").forEach { assertEquals(it, 0, left(it)) }
        assertEquals("1", javascript("clicks"))
        assertEquals(emptyList<String>(), notes())
    }

    /** Nothing the app draws around or over the page may keep a sideways swipe from it. */
    @Test
    fun aRowScrollsInTheWholeApp() {
        val application = instrumentation.targetContext.applicationContext as Application
        val preferences = application.getSharedPreferences("dual_sub_preferences", 0)
        val saved = preferences.all
        preferences
            .edit()
            .putBoolean("onboarding_completed", true)
            .putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
            .putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, true)
            .putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false)
            .putString("last_browser_url", FEED_PAGE)
            .commit()
        lateinit var model: AppViewModel
        instrumentation.runOnMainSync { model = AppViewModel(application, LandscapeLiveCaptureTest.DelayedTranscript()) }
        try {
            show { LearningPlayerRoot(model) }
            swipeRow("own", fromPart = 0.85f, toPart = 0.2f)
            assertTrue("The row moved: ${left("own")}", left("own") < -80)
            assertEquals(emptyList<String>(), notes())
        } finally {
            instrumentation.runOnMainSync { model.viewModelScope.cancel() }
            val editor = preferences.edit().clear()
            saved.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                }
            }
            editor.commit()
        }
    }

    private fun showPage() {
        val controller = YouTubeWebController()
        show {
            DualSubTheme {
                SingleYouTubePage(
                    initialUrl = FEED_PAGE,
                    navigationRequestId = 0L,
                    controller = controller,
                    onPageChanged = {},
                    onPlaybackSecond = { _, _, _, _ -> },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(
                LocalYouTubeRequestInterceptor provides { view, request ->
                    page.compareAndSet(null, view)
                    val html = if (request.isForMainFrame) ROWS_PAGE else ""
                    WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray()))
                },
                content = content,
            )
        }
        compose.waitUntil(20_000) { page.get() != null && javascript("typeof clicks") == "\"number\"" }
        // The first frames and the app's own look at a new page.
        Thread.sleep(SETTLE_MS)
        compose.waitForIdle()
    }

    private fun swipeRow(
        row: String,
        fromPart: Float,
        toPart: Float,
    ) {
        val (_, y) = middleOf(row)
        val (start, width) = pageAcross()
        touch(start + width * fromPart to y, start + width * toPart to y + 6f)
        Thread.sleep(SETTLE_MS)
        compose.waitForIdle()
    }

    /** One finger down at [from], in steps to [to], and up; screen px. */
    private fun touch(
        from: Pair<Float, Float>,
        to: Pair<Float, Float>,
    ) {
        val down = SystemClock.uptimeMillis()
        send(down, MotionEvent.ACTION_DOWN, from)
        val steps = if (from == to) 0 else 20
        for (step in 1..steps) {
            Thread.sleep(16)
            val part = step / steps.toFloat()
            val x = from.first + (to.first - from.first) * part
            val y = from.second + (to.second - from.second) * part
            send(down, MotionEvent.ACTION_MOVE, x to y)
        }
        Thread.sleep(40)
        send(down, MotionEvent.ACTION_UP, to)
    }

    private fun send(
        down: Long,
        action: Int,
        at: Pair<Float, Float>,
    ) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.first, at.second, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.sendPointerSync(event)
        event.recycle()
    }

    private fun pageAcross(): Pair<Float, Float> {
        val spot = IntArray(2)
        instrumentation.runOnMainSync { page.get().getLocationOnScreen(spot) }
        return spot[0].toFloat() to page.get().width.toFloat()
    }

    private fun middleOf(row: String): Pair<Float, Float> {
        val spot = IntArray(2)
        val view = page.get()
        instrumentation.runOnMainSync { view.getLocationOnScreen(spot) }
        val density = view.resources.displayMetrics.density
        val middle = javascript("(function(){var b=document.getElementById('$row').getBoundingClientRect();return b.top+b.height/2})()")
        return spot[0] + view.width / 2f to spot[1] + middle.toFloat() * density
    }

    /** Where the row's first video starts, in the page's px; `0 +` turns JavaScript's "-0" into "0". */
    private fun left(row: String): Int = javascript("0 + Math.round(document.querySelector('#$row a').getBoundingClientRect().left)").toInt()

    private fun notes(): List<String> =
        ProblemLog.entries.value
            .filter { it.area == ProblemArea.ROW_SWIPE }
            .map { it.code }

    private fun javascript(script: String): String {
        val done = CountDownLatch(1)
        val result = AtomicReference<String>()
        instrumentation.runOnMainSync {
            page.get().evaluateJavascript(script) {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("WebView script did not complete", done.await(10, TimeUnit.SECONDS))
        return result.get()
    }

    private companion object {
        val ROWS_PAGE =
            """
            <!doctype html>
            <html><head><meta name="viewport" content="width=device-width"><style>
            html, body { margin: 0; overscroll-behavior-x: none; }
            .row { height: 110px; margin-bottom: 10px; }
            .strip { display: flex; height: 100%; }
            .strip a { flex: 0 0 160px; margin-right: 8px; background: #88a; }
            #own { overflow-x: auto; }
            #stuck, #paged { overflow-x: hidden; }
            </style></head><body>
            <ytm-mobile-topbar-renderer></ytm-mobile-topbar-renderer>
            <div id="rows"></div><div style="height:3000px"></div>
            <script>
            var clicks = 0;
            ['own', 'stuck', 'paged'].forEach(function(name) {
              var links = '';
              for (var i = 0; i < 12; i++) links += '<a href="/watch?v=madeupvid' + (10 + i) + '">' + i + '</a>';
              document.getElementById('rows').insertAdjacentHTML('beforeend',
                '<div class="row" id="' + name + '"><div class="strip">' + links + '</div></div>');
            });
            document.getElementById('paged').addEventListener('scroll', function(event) { event.target.scrollLeft = 0; });
            document.addEventListener('click', function(event) { clicks += 1; event.preventDefault(); });
            </script>
            </body></html>
            """.trimIndent()
    }
}
