package com.kienhoang.dualsubreplay.playback

import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import android.view.View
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
            assertEquals("pause while paused: already paused, sound closed", problem)
        }
    }

    /**
     * Bluetooth earphones send Pause to continue while Android still tells them "playing", which it does as
     * long as sound output is open. A real sound in WebView: its output outlives the pause, and a press then
     * continues the video. Once the output closes, Pause leaves the video paused.
     */
    @Test
    fun aPauseKeyContinuesTheVideoWhileSoundIsStillOpen() {
        withPage(SOUND_PAGE, sessionPaused = false) { web, session ->
            waitUntil("the sound never opened") { soundIsOpen() && state(web) == PLAYS }
            Thread.sleep(2_000)
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("the first press", PAUSED, state(web))
            assertTrue("WebView closed its sound output at once", soundIsOpen())
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("the second press, right after the first", PLAYS, state(web))

            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("the third press", PAUSED, state(web))
            waitUntil("the sound output never closed") { !soundIsOpen() }
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("taken out of the ear later", PAUSED, state(web))
        }
    }

    /** The owner had to press twice (2026-12-24): a quick press to continue counted as an echo of the first. */
    @Test
    fun aQuickSecondPressContinuesButAnEchoOfTheFirstDoesNot() {
        var now = 0L
        val page = PAGE.replace("PAUSED_AT_FIRST", "false")
        withPage(page, sessionPaused = false, soundIsOpen = { true }, nowMs = { now }) { web, session ->
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            now += PRESS_ECHO_MS - 1
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("each earphone sent the same press", PAUSED, state(web))
            assertEquals("pause while paused: already paused, 0.4 s after the last press, sound open", problem)
            now += PRESS_ECHO_MS
            session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            assertEquals("a person pressed again", PLAYS, state(web))
            assertNull(problem)
        }
    }

    /** Removal and a deliberate second press can both send Pause. Preserve one-press resume in that case. */
    @Test
    fun theSamePauseKeyCanResumeUntilTheSoundGracePeriodEnds() {
        val page = PAGE.replace("PAUSED_AT_FIRST", "false")
        for ((delayAfterClose, expected) in listOf(2_000L to PLAYS, SOUND_CLOSING_MS to PAUSED)) {
            var now = 0L
            val sound = SoundOutput { now }
            sound.onOutputs(1)
            withPage(page, sessionPaused = false, soundIsOpen = sound::isOpen, nowMs = { now }) { web, session ->
                session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                assertEquals(PAUSED, state(web))

                now = 10_000L
                sound.onOutputs(0)
                now += delayAfterClose
                session.sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                assertEquals("Pause at $now ms", expected, state(web))
            }
        }
    }

    @Test
    fun oneButtonPausesAndResumesWithOnePressEachWhileSoundIsOpen() {
        val page = PAGE.replace("PAUSED_AT_FIRST", "false")
        for (key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)) {
            withPage(page, sessionPaused = false, soundIsOpen = { true }) { web, session ->
                session.sendKey(key)
                assertEquals(KeyEvent.keyCodeToString(key), PAUSED, state(web))
                session.sendKey(key)
                assertEquals(KeyEvent.keyCodeToString(key), PLAYS, state(web))
            }
        }
    }

    private fun press(
        key: Int,
        sessionPaused: Boolean,
        pagePaused: Boolean,
    ): String {
        val page = PAGE.replace("PAUSED_AT_FIRST", pagePaused.toString())
        var state = ""
        withPage(page, sessionPaused, soundIsOpen = { false }) { web, session ->
            session.sendKey(key)
            state = state(web)
        }
        return state
    }

    private fun soundIsOpen(): Boolean =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext
            .getSystemService(AudioManager::class.java)
            .activePlaybackConfigurations
            .isNotEmpty()

    private fun waitUntil(
        otherwise: String,
        done: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + 30_000
        while (!done()) {
            assertTrue(otherwise, System.currentTimeMillis() < end)
            Thread.sleep(200)
        }
    }

    private fun MediaSessionCompat.sendKey(key: Int) {
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        // Longer than Android waits for a second tap of a one-button headset.
        Thread.sleep(PRESS_SETTLE_MS)
    }

    private fun state(web: WebView): String {
        val answered = CountDownLatch(1)
        var state = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            web.evaluateJavascript("document.querySelector('video').paused ? '$PAUSED' : '$PLAYS'") {
                state = it.trim('"')
                answered.countDown()
            }
        }
        assertTrue(answered.await(20, TimeUnit.SECONDS))
        return state
    }

    private fun withPage(
        page: String,
        sessionPaused: Boolean,
        soundIsOpen: () -> Boolean = ::soundIsOpen,
        nowMs: () -> Long = SystemClock::elapsedRealtime,
        test: (WebView, MediaSessionCompat) -> Unit,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val loaded = CountDownLatch(1)
        problem = "not answered"
        lateinit var web: WebView
        lateinit var session: MediaSessionCompat
        lateinit var press: EarphonePress
        instrumentation.runOnMainSync {
            web = WebView(instrumentation.targetContext)
            web.settings.javaScriptEnabled = true
            web.settings.mediaPlaybackRequiresUserGesture = false
            web.webViewClient =
                object : WebViewClient() {
                    override fun onPageFinished(
                        view: WebView,
                        url: String,
                    ) = loaded.countDown()
                }
            web.loadDataWithBaseURL("https://m.youtube.com/watch?v=abcdefghijk", page, "text/html", "UTF-8", null)
            web.onResume()
            web.dispatchWindowVisibilityChanged(View.VISIBLE)
            val shown = WebVideoPlayback("abcdefghijk", "Video", sessionPaused, 10_000, 60_000, 1f)
            session =
                MediaSessionCompat(instrumentation.targetContext, "EarphoneButtonTest").apply {
                    setCallback(
                        EarphoneSessionCallback(
                            send = { command ->
                                web.evaluateJavascript(webVideoCommandScript(command)) {
                                    problem = earphoneProblem(press, webVideoAnswer(it), after = null)
                                }
                            },
                            soundIsOpen = soundIsOpen,
                            nowMs = nowMs,
                            onPress = { press = it },
                        ),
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
            test(web, session)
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

        /** A minute of a quiet tone, as a page video that really plays. */
        val SOUND_PAGE =
            """
            <html><body><script>
            const rate = 8000, length = rate * 60, data = new DataView(new ArrayBuffer(44 + length));
            const text = (at, value) => { for (let i = 0; i < 4; i++) data.setUint8(at + i, value.charCodeAt(i)); };
            text(0, 'RIFF'); data.setUint32(4, 36 + length, true); text(8, 'WAVE'); text(12, 'fmt ');
            data.setUint32(16, 16, true); data.setUint16(20, 1, true); data.setUint16(22, 1, true);
            data.setUint32(24, rate, true); data.setUint32(28, rate, true); data.setUint16(32, 1, true);
            data.setUint16(34, 8, true); text(36, 'data'); data.setUint32(40, length, true);
            for (let i = 0; i < length; i++) data.setUint8(44 + i, 128 + 20 * Math.sin(i / 3));
            const video = document.createElement('video');
            video.src = URL.createObjectURL(new Blob([data], { type: 'audio/wav' }));
            document.body.appendChild(video);
            video.play();
            </script></body></html>
            """.trimIndent()
    }
}
