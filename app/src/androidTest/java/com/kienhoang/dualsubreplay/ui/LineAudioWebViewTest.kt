package com.kienhoang.dualsubreplay.ui

import android.media.MediaExtractor
import android.media.MediaFormat
import android.webkit.MimeTypeMap
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AudioLine
import com.kienhoang.dualsubreplay.data.LINE_AUDIO_DIRECTORY
import com.kienhoang.dualsubreplay.data.LinePcm
import com.kienhoang.dualsubreplay.data.audible
import com.kienhoang.dualsubreplay.data.audioLine
import com.kienhoang.dualsubreplay.data.cardAudioAuthority
import com.kienhoang.dualsubreplay.data.encodeM4a
import com.kienhoang.dualsubreplay.data.parseLinePcm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The Anki sentence clips (spec docs/specs/2026-11-09-anki-word-and-sentence-audio.md) on a real WebView and encoder. */
class LineAudioWebViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun aClipEncodesToAnM4aThatAndroidReadsBack() {
        val rate = 24_000
        val samples = ShortArray(rate) { (sin(2 * PI * 440 * it / rate) * 12_000).toInt().toShort() }
        val file = File(instrumentation.targetContext.cacheDir, "line-audio-test.m4a").apply { delete() }
        try {
            assertTrue(encodeM4a(LinePcm(rate, samples), file))
            // About 40 kbit/s: one second is a few kilobytes, far below the 48 KB of the samples.
            assertTrue(file.length() in 1_000..20_000)
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                assertEquals(1, extractor.trackCount)
                val format = extractor.getTrackFormat(0)
                assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, format.getString(MediaFormat.KEY_MIME))
                assertEquals(rate, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                assertTrue(abs(format.getLong(MediaFormat.KEY_DURATION) - 1_000_000) < 150_000)
            } finally {
                extractor.release()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun thePageRecorderKeepsThePlayedSoundOfThePageVideo() {
        var web: WebView? = null
        try {
            web = playingFixture(untilSecond = 3.5)
            val pcm = parseLinePcm(evaluate(web!!, webLineAudioClipScript(audioLine("abcdefghijk", 1_000, 2_000)!!)))
            assertNotNull("the page did not hold the line", pcm)
            val clip = pcm!!
            val seconds = clip.samples.size.toDouble() / clip.sampleRate
            assertEquals(1.65, seconds, 0.1)
            assertTrue("the clip is silent", clip.samples.maxOf { abs(it.toInt()) } > 1_000)
            // Another video's line is never cut from this video's sound.
            assertEquals(null, parseLinePcm(evaluate(web!!, webLineAudioClipScript(audioLine("zyxwvutsrqp", 1_000, 2_000)!!))))
            evaluate(web!!, webLineAudioScript(on = false, videoId = null))
            assertEquals("null", evaluate(web!!, webLineAudioClipScript(audioLine("abcdefghijk", 1_000, 2_000)!!)))
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aLinePausedHalfWayAndReplayedStillGivesItsClip() {
        var web: WebView? = null
        try {
            // The line 4.0-6.0 s plays half way, and the card is sent: the video pauses there...
            web = playingFixture(untilSecond = 5.0)
            evaluate(web!!, "document.querySelector('video').pause()")
            val line = audioLine("abcdefghijk", 4_000, 6_000)!!
            assertEquals("null", evaluate(web!!, webLineAudioClipScript(line)))
            // ...and the app replays the line from just before it (lion737, #81, 2026-11-12). The broken
            // first run is still kept, and must not hide the whole replayed one.
            evaluate(web!!, "(function() { const v = document.querySelector('video'); v.currentTime = 3.25; v.play(); })()")
            // The app asks once the line's tail has played (6.4 s).
            playTo(web!!, 6.4)
            val clip = clipOf(web!!, line)
            assertNotNull("the replayed line has no clip; kept runs ${runs(web!!)}", clip)
            assertEquals(2.65, clip!!.samples.size.toDouble() / clip.sampleRate, 0.1)
            assertTrue("the clip is silent", audible(clip))
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aLinePausedHalfWayAndResumedStillGivesItsClip() {
        var web: WebView? = null
        try {
            // The line 4.0-6.0 s pauses at 5.0 s and then resumes without replaying from the start.
            web = playingFixture(untilSecond = 5.0)
            evaluate(web!!, "document.querySelector('video').pause()")
            Thread.sleep(900)
            evaluate(web!!, "document.querySelector('video').play()")
            val line = audioLine("abcdefghijk", 4_000, 6_000)!!
            playTo(web!!, 6.8)
            val clip = clipOf(web!!, line)
            assertNotNull("the resumed line has no clip; kept runs ${runs(web!!)}", clip)
            assertEquals(2.65, clip!!.samples.size.toDouble() / clip.sampleRate, 0.12)
            assertTrue("the clip is silent", audible(clip))
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aLinePausedJustBeforeItsEndIsNotCutShort() {
        var web: WebView? = null
        try {
            // Pausing ~0.10 s before lineEnd (6.0 s) must not cut a short clip losing the end of the line.
            web = playingFixture(untilSecond = 5.88)
            evaluate(web!!, "document.querySelector('video').pause()")
            val pausedAt = evaluate(web!!, "document.querySelector('video').currentTime")?.toDoubleOrNull() ?: 6.0
            assumeTrue("the fixture paused too late ($pausedAt s)", pausedAt < 5.99)
            Thread.sleep(900)
            val line = audioLine("abcdefghijk", 4_000, 6_000)!!
            assertEquals("null", evaluate(web!!, webLineAudioClipScript(line)))
            // Resuming through the tail gives the full clip without exceeding windowEndMs.
            evaluate(web!!, "document.querySelector('video').play()")
            playTo(web!!, 6.8)
            val clip = clipOf(web!!, line)
            assertNotNull("the finished line has no clip; kept runs ${runs(web!!)}", clip)
            assertEquals(2.65, clip!!.samples.size.toDouble() / clip.sampleRate, 0.12)
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aLineReplayedAfterALongPauseStillGivesItsClip() {
        var web: WebView? = null
        try {
            // The line 4.0-6.0 s plays half way and the card is sent; the learner then stays paused
            // for over a minute, so the recorder's audio context rests (lion737, #81, 2026-11-14)...
            web = playingFixture(untilSecond = 5.0)
            evaluate(web!!, "document.querySelector('video').pause()")
            evaluate(web!!, "window.__dualSubLineAudio.rest()")
            assertTrue("the audio context did not rest", waitForContext(web!!, "suspended"))
            val line = audioLine("abcdefghijk", 4_000, 6_000)!!
            // ...and the replay starts 1.75 s before the line, with no check of the app in between:
            // the video's own play event has to wake the recorder.
            evaluate(web!!, "(function() { const v = document.querySelector('video'); v.currentTime = 2.25; v.play(); })()")
            assumeTrue("the fixture video did not play on", waitForVideo(web!!, 6.4))
            val clip = clipOf(web!!, line)
            assertNotNull("the replayed line has no clip; kept runs ${runs(web!!)}", clip)
            assertEquals(2.65, clip!!.samples.size.toDouble() / clip.sampleRate, 0.1)
            assertTrue("the clip is silent", audible(clip))
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aNewSourceInTheSameVideoElementIsStillRecorded() {
        var web: WebView? = null
        try {
            // An ad ends, or another video opens, in the same video element (#81, 2026-11-14): the
            // captured stream gains a new track and the old one only gives silence.
            web = playingFixture(untilSecond = 1.0)
            evaluate(web!!, "window.__newSource()")
            assumeTrue("the new source did not start", waitForVideo(web!!, 0.3, below = 0.9))
            playTo(web!!, 3.5)
            // Asked again as the app does: at 3.5 s the last 0.7 s block of the line's tail may still be
            // on its way, and the page answers null until it comes (CI, main 2b3e1fb, 2026-12-09).
            val clip = clipOf(web!!, audioLine("abcdefghijk", 2_000, 3_000)!!)
            assertNotNull("the new source's line has no clip; kept runs ${runs(web!!)}", clip)
            assertTrue("the new source's clip is silent", audible(clip!!))
        } finally {
            instrumentation.runOnMainSync { web?.destroy() }
        }
    }

    @Test
    fun aClipLentToAnkiDroidKeepsItsM4aName() {
        val context = instrumentation.targetContext
        val file = File(File(context.filesDir, LINE_AUDIO_DIRECTORY).apply { mkdirs() }, "abcdefghijk-1000-2000.m4a")
        try {
            file.writeBytes(ByteArray(16))
            val uri = FileProvider.getUriForFile(context, cardAudioAuthority(context), file)
            val type = context.contentResolver.getType(uri)
            // AnkiDroid names its copy after this type; Android's own table would say audio/mpeg, so .mp3.
            assertEquals("audio/mp4", type)
            assertEquals("m4a", MimeTypeMap.getSingleton().getExtensionFromMimeType(type))
        } finally {
            file.delete()
        }
    }

    /**
     * Opens the tone fixture in a WebView, runs the page recorder and waits until the video played to
     * [untilSecond]. It skips the test on an emulator without sound output, which never plays it.
     */
    private fun playingFixture(untilSecond: Double): WebView {
        val loaded = CountDownLatch(1)
        var web: WebView? = null
        instrumentation.runOnMainSync {
            web =
                WebView(instrumentation.targetContext).apply {
                    settings.javaScriptEnabled = true
                    // The fixture plays without a tap; in the app the learner's tap starts the video.
                    // The rule goes back on before the recorder starts: the stricter case, as off screen.
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient =
                        object : WebViewClient() {
                            override fun onPageFinished(
                                view: WebView,
                                url: String,
                            ) = loaded.countDown()
                        }
                    loadDataWithBaseURL("https://www.youtube.com/watch?v=abcdefghijk", FIXTURE, "text/html", "UTF-8", null)
                }
        }
        try {
            assertTrue(loaded.await(20, TimeUnit.SECONDS))
            assumeTrue("the fixture video did not start", waitForVideo(web!!, 0.3))
            instrumentation.runOnMainSync { web!!.settings.mediaPlaybackRequiresUserGesture = true }
            playTo(web!!, untilSecond)
            return web!!
        } catch (failure: Throwable) {
            instrumentation.runOnMainSync { web?.destroy() }
            throw failure
        }
    }

    /** Keeps the recorder on while the fixture plays to [second]; skips the test when it doesn't get there. */
    private fun playTo(
        web: WebView,
        second: Double,
    ) {
        var at = 0.0
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && at < second) {
            evaluate(web, webLineAudioScript(on = true, videoId = "abcdefghijk"))
            at = evaluate(web, "document.querySelector('video').currentTime")?.toDoubleOrNull() ?: 0.0
            Thread.sleep(300)
        }
        // An emulator without sound output never plays the fixture; there is nothing to record then.
        assumeTrue("the fixture video did not play (at $at s)", at >= second)
    }

    private fun waitForVideo(
        web: WebView,
        second: Double,
        below: Double = Double.MAX_VALUE,
    ): Boolean {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            val at = evaluate(web, "document.querySelector('video').currentTime")?.toDoubleOrNull() ?: 0.0
            if (at >= second && at < below) return true
            Thread.sleep(200)
        }
        return false
    }

    private fun waitForContext(
        web: WebView,
        wanted: String,
    ): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val state = evaluate(web, "JSON.parse(window.__dualSubLineAudio.ensure('abcdefghijk')).state")
            if (state == "\"$wanted\"") return true
            Thread.sleep(100)
        }
        return false
    }

    /**
     * [line]'s clip, asked for again as the app does until the page has it. The page's sound comes in
     * blocks of 0.7 s, so just after the line's tail played the last block is still on its way: the
     * page must answer null then, not a clip without its tail (2.34 s instead of 2.65 s, CI 2026-11-25).
     */
    private fun clipOf(
        web: WebView,
        line: AudioLine,
    ): LinePcm? {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            parseLinePcm(evaluate(web, webLineAudioClipScript(line)))?.let { return it }
            if (System.currentTimeMillis() > deadline) return null
            Thread.sleep(200)
        }
    }

    private fun runs(web: WebView): String? = evaluate(web, "window.__dualSubLineAudio ? window.__dualSubLineAudio.runs() : null")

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
        /** A watch page whose video plays a 10 s tone made in the page (a `blob:` address, as YouTube's own video is). */
        val FIXTURE =
            """
            <html><body><div id="movie_player"><video class="html5-main-video"></video></div><script>
            const tone = function() {
            const rate = 24000, seconds = 10, count = rate * seconds;
            const buffer = new ArrayBuffer(44 + count * 2), view = new DataView(buffer);
            const text = function(at, value) { for (let i = 0; i < value.length; i++) view.setUint8(at + i, value.charCodeAt(i)); };
            text(0, 'RIFF'); view.setUint32(4, 36 + count * 2, true); text(8, 'WAVEfmt ');
            view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
            view.setUint32(24, rate, true); view.setUint32(28, rate * 2, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
            text(36, 'data'); view.setUint32(40, count * 2, true);
            for (let i = 0; i < count; i++) view.setInt16(44 + i * 2, Math.round(Math.sin(2 * Math.PI * 440 * i / rate) * 12000), true);
            return URL.createObjectURL(new Blob([buffer], { type: 'audio/wav' }));
            };
            const video = document.querySelector('video');
            video.src = tone();
            video.play();
            // A new source in the same element, as when an ad ends.
            window.__newSource = function() { video.src = tone(); video.play(); };
            </script></body></html>
            """.trimIndent()
    }
}
