package com.kienhoang.dualsubreplay.playback

import android.os.Handler
import android.os.Looper
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Real earphone key presses through Android's media session to an offline page that behaves like
 * YouTube's. The app looks at the page once a second (every five off screen), so the session can still
 * show the state from before the last tap; a press must work then too.
 */
class EarphoneButtonTest {
    /** The problem log's line for the last press; a press that worked must not leave one. */
    @Volatile
    private var problem: String? = "not answered"

    @Test
    fun aPressWorksWhileTheSessionStillShowsPlaying() {
        PLAY_KEYS.forEach { key ->
            assertEquals(KeyEvent.keyCodeToString(key), PLAYS, press(key, sessionPaused = false, pagePaused = true))
            assertNull(KeyEvent.keyCodeToString(key), problem)
        }
    }

    @Test
    fun aPressWorksWhileTheSessionStillShowsPaused() {
        PAUSE_KEYS.forEach { key ->
            assertEquals(KeyEvent.keyCodeToString(key), PAUSED, press(key, sessionPaused = true, pagePaused = false))
            assertNull(KeyEvent.keyCodeToString(key), problem)
        }
    }

    @Test
    fun aPressWorksWhenTheSessionIsRight() {
        PLAY_KEYS.forEach { key ->
            assertEquals(KeyEvent.keyCodeToString(key), PLAYS, press(key, sessionPaused = true, pagePaused = true))
            assertNull(KeyEvent.keyCodeToString(key), problem)
        }
        PAUSE_KEYS.forEach { key ->
            assertEquals(KeyEvent.keyCodeToString(key), PAUSED, press(key, sessionPaused = false, pagePaused = false))
            assertNull(KeyEvent.keyCodeToString(key), problem)
        }
    }

    /** Many earphones send Pause when they are taken out of the ear: that must never start a paused video. */
    @Test
    fun pauseNeverStartsAPausedVideo() {
        listOf(true, false).forEach { sessionPaused ->
            assertEquals(PAUSED, press(KeyEvent.KEYCODE_MEDIA_PAUSE, sessionPaused, pagePaused = true))
            assertEquals("pause while paused: already paused", problem)
        }
    }

    private fun press(
        key: Int,
        sessionPaused: Boolean,
        pagePaused: Boolean,
    ): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val loaded = CountDownLatch(1)
        problem = "not answered"
        lateinit var web: WebView
        lateinit var session: MediaSessionCompat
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
            val page = PAGE.replace("PAUSED_AT_FIRST", pagePaused.toString())
            web.loadDataWithBaseURL("https://m.youtube.com/watch?v=abcdefghijk", page, "text/html", "UTF-8", null)
            val shown = WebVideoPlayback("abcdefghijk", "Video", sessionPaused, 10_000, 60_000, 1f)
            session =
                MediaSessionCompat(instrumentation.targetContext, "EarphoneButtonTest").apply {
                    setCallback(
                        EarphoneSessionCallback({ command ->
                            web.evaluateJavascript(webVideoCommandScript(command)) {
                                problem = earphoneProblem(command, webVideoAnswer(it), after = null)
                            }
                        }),
                        Handler(Looper.getMainLooper()),
                    )
                    setPlaybackState(
                        PlaybackStateCompat
                            .Builder()
                            .setActions(sessionActions(shown))
                            .setState(sessionPlaybackState(shown), shown.positionMs, 1f)
                            .build(),
                    )
                    isActive = true
                }
        }
        try {
            assertTrue(loaded.await(20, TimeUnit.SECONDS))
            session.controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            session.controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            // Longer than Android waits for a second tap of a one-button headset.
            Thread.sleep(PRESS_SETTLE_MS)
            val answered = CountDownLatch(1)
            var state = ""
            instrumentation.runOnMainSync {
                web.evaluateJavascript("video.paused ? '$PAUSED' : '$PLAYS'") {
                    state = it.trim('"')
                    answered.countDown()
                }
            }
            assertTrue(answered.await(20, TimeUnit.SECONDS))
            return state
        } finally {
            instrumentation.runOnMainSync {
                session.release()
                web.destroy()
            }
        }
    }

    private companion object {
        const val PLAYS = "plays"
        const val PAUSED = "paused"
        const val PRESS_SETTLE_MS = 700L

        /** One-button headsets send the last two for both play and pause. */
        val PLAY_KEYS = listOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)
        val PAUSE_KEYS = listOf(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)

        val PAGE =
            """
            <html><body><script>
            const video = document.createElement('video');
            let paused = PAUSED_AT_FIRST;
            Object.defineProperties(video, {
              paused: { get: () => paused }, ended: { get: () => false }, readyState: { get: () => 4 }
            });
            video.pause = function() { paused = true; };
            video.play = function() { paused = false; return Promise.resolve(); };
            document.body.appendChild(video);
            </script></body></html>
            """.trimIndent()
    }
}
