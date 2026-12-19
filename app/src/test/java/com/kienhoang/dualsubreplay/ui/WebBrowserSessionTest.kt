package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebBrowserSessionTest {
    private fun fakeActions(translate: (String, String, List<String>) -> List<String?> = { _, _, lines -> lines.map { "tr:$it" } }) =
        ExploreActions(
            transcribe = { _, _ -> AiSubtitlePart("", emptyList()) },
            translate = { src, tgt, lines -> translate(src, tgt, lines) },
            selectWord = {},
        )

    @Test
    fun attachesLocalSubtitleFileAndTranslatesWithoutAi() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 2_000L, durationMs = 30_000L, paused = false)

            val srt =
                """
                1
                00:00:01,000 --> 00:00:04,000
                Hello world
                """.trimIndent()
            val error = session.useSubtitleText(srt, "clip.en.srt")

            assertNull(error)
            assertEquals(WebSubtitleTier.FILE, session.tier)
            val overlay = session.currentOverlaySegment()
            assertEquals("Hello world", overlay?.originalText)
            assertEquals("tr:Hello world", overlay?.translatedText)
        }

    @Test
    fun rejectsPlainTextSubtitleFileWithoutTimestamps() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            val error = session.useSubtitleText("Just plain text without timestamps", "notes.txt")
            assertEquals(R.string.explore_file_no_times, error)
            assertEquals(WebSubtitleTier.NONE, session.tier)
        }

    @Test
    fun fileTierIsNotOverwrittenByIncomingTrackOrDomCaptions() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 1_500L, durationMs = 30_000L, paused = false)
            val srt = "1\n00:00:01,000 --> 00:00:03,000\nManual line"
            assertNull(session.useSubtitleText(srt, "movie.en.srt"))

            session.onSubtitlePayload("en", "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nPage track")
            session.onDomCaption("DOM line")
            assertEquals(WebSubtitleTier.FILE, session.tier)
            assertEquals("Manual line", session.currentOverlaySegment()?.originalText)

            session.clearFileSubtitles()
            assertEquals(WebSubtitleTier.NONE, session.tier)
        }

    @Test
    fun subtitleOffsetShiftsMatchingAndClampsToMaxRange() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 1_000L, durationMs = 60_000L, paused = false)
            val srt = "1\n00:00:02,000 --> 00:00:04,000\nDelayed line"
            assertNull(session.useSubtitleText(srt, "movie.en.srt"))

            assertNull(session.currentOverlaySegment())
            session.shiftSubtitleOffset(1_500L)
            assertEquals("Delayed line", session.currentOverlaySegment()?.originalText)

            session.shiftSubtitleOffset(100_000L)
            assertEquals(SUBTITLE_SYNC_MAX_MS, session.subtitleOffsetMs)
            session.resetSubtitleOffset()
            assertEquals(0L, session.subtitleOffsetMs)
        }

    @Test
    fun seekVideoScriptClampsNegativePositionsToZero() {
        assertTrue(webSeekVideoScript(-500L).contains("__dsrSeekVideo(0)"))
        assertTrue(webSeekVideoScript(12_345L).contains("__dsrSeekVideo(12345)"))
    }
}
