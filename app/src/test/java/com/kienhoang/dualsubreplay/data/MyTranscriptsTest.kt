package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MyTranscriptsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun lrcLyricsKeepTheirOwnTimes() {
        val parsed = parseMyTranscript("[ar:Someone]\n[00:12.50] First line\n[00:15.00]Second line\n", durationMs = 200_000)!!
        assertEquals(MyTranscriptFormat.LRC, parsed.format)
        assertEquals(listOf("First line", "Second line"), parsed.cues.map { it.text })
        assertEquals(12_500L, parsed.cues[0].startMs)
        assertEquals(15_000L, parsed.cues[0].endMs)
    }

    @Test
    fun srtSubtitlesKeepTheirTimesAndDropNumbersAndTags() {
        val srt = "\uFEFF1\r\n00:00:01,000 --> 00:00:03,500\r\n<i>Hello</i>\r\nthere\r\n\r\n2\r\n00:01:02,250 --> 00:01:04,000\r\nAgain\r\n"
        val parsed = parseMyTranscript(srt, durationMs = null)!!
        assertEquals(MyTranscriptFormat.SUBTITLES, parsed.format)
        assertEquals(listOf("Hello there", "Again"), parsed.cues.map { it.text })
        assertEquals(1_000L, parsed.cues[0].startMs)
        assertEquals(3_500L, parsed.cues[0].endMs)
        assertEquals(62_250L, parsed.cues[1].startMs)
    }

    @Test
    fun styleCodesInAnSrtFileAreNotShownAsWords() {
        val srt = "1\n00:00:01,000 --> 00:00:03,500\n{\\an8}{\\fad(200,200)}Hello {there}\n\n2\n00:00:04,000 --> 00:00:05,000\n{\\an8}\n"
        assertEquals(listOf("Hello {there}"), parseMyTranscript(srt, durationMs = null)!!.cues.map { it.text })
        assertEquals(listOf("Hello {there}"), parseWebSubtitleDocument(srt).map { it.text })
    }

    @Test
    fun webVttWithShortTimesAndCueSettingsIsRead() {
        val vtt = "WEBVTT\n\nNOTE made by hand\n\n00:05.000 --> 00:07.000 align:start\nShort form\n"
        val parsed = parseMyTranscript(vtt, durationMs = 60_000)!!
        assertEquals(MyTranscriptFormat.SUBTITLES, parsed.format)
        assertEquals(listOf("Short form"), parsed.cues.map { it.text })
        assertEquals(5_000L, parsed.cues[0].startMs)
        assertEquals(7_000L, parsed.cues[0].endMs)
    }

    @Test
    fun plainLinesAreSpreadOverTheWholeVideoByLength() {
        val parsed = parseMyTranscript("Oh\n\nThis is a much longer line of the song\nEnd", durationMs = 60_000)!!
        assertEquals(MyTranscriptFormat.PLAIN, parsed.format)
        val cues = parsed.cues
        assertEquals(3, cues.size)
        assertEquals(0L, cues.first().startMs)
        assertEquals(60_000L, cues.last().endMs)
        // One after another, and the long line stays up longest.
        assertEquals(cues[0].endMs, cues[1].startMs)
        assertEquals(cues[1].endMs, cues[2].startMs)
        assertTrue(cues[1].endMs - cues[1].startMs > cues[0].endMs - cues[0].startMs)
    }

    @Test
    fun plainLinesWithoutAKnownLengthLastFourSecondsEach() {
        val cues = parseMyTranscript("One\nTwo", durationMs = null)!!.cues
        assertEquals(listOf(0L to 4_000L, 4_000L to 8_000L), cues.map { it.startMs to it.endMs })
    }

    @Test
    fun textWithNoLinesGivesNothing() {
        assertNull(parseMyTranscript("  \n\n ", durationMs = 10_000))
        assertNull(parseMyTranscript("1\n00:00:01,000 --> 00:00:02,000\n\n", durationMs = 10_000))
    }

    @Test
    fun subtitleTimesReadEveryForm() {
        assertEquals(3_723_500L, subtitleTimeMs("01:02:03,500"))
        assertEquals(123_500L, subtitleTimeMs("02:03.5"))
        assertEquals(3_723_000L, subtitleTimeMs("1:02:03"))
        assertNull(subtitleTimeMs("12"))
    }

    @Test
    fun theStoreKeepsTheTextTheLinesAndTheShiftPerVideo() {
        val store = MyTranscriptStore(folder.newFolder("my-transcripts"))
        val videoId = "dQw4w9WgXcQ"
        val text = "[00:10.00] Never\n[00:12.00] Gonna"
        val cues = parseMyTranscript(text, null)!!.cues
        store.write(AiSubtitleTrack(videoId, "en", mapOf(0L to cues), complete = true), text)
        assertTrue(store.has(videoId))
        assertEquals(text, store.text(videoId))
        assertEquals(listOf(10_000L, 12_000L), store.read(videoId)!!.cues().map { it.startMs })

        store.setShift(videoId, -1_500)
        assertEquals(-1_500L, store.shiftMs(videoId))
        assertEquals(listOf(8_500L, 10_500L), store.read(videoId)!!.cues().map { it.startMs })

        // New lines start from their own times again.
        store.write(AiSubtitleTrack(videoId, "en", mapOf(0L to cues), complete = true), text)
        assertEquals(0L, store.shiftMs(videoId))

        store.remove(videoId)
        assertFalse(store.has(videoId))
        assertNull(store.read(videoId))
        assertNull(store.text(videoId))
    }

    @Test
    fun theStoreIgnoresAnythingButAYouTubeVideoId() {
        val store = MyTranscriptStore(folder.newFolder("ids"))
        assertNull(store.text("../escape"))
        assertFalse(store.has("BV1xx411c7mD"))
        assertTrue(isYouTubeVideoId("dQw4w9WgXcQ"))
        assertFalse(isYouTubeVideoId(null))
    }

    @Test
    fun aShiftMovesLinesAndDropsThoseThatEndBeforeTheStart() {
        val track =
            AiSubtitleTrack(
                "dQw4w9WgXcQ",
                "en",
                mapOf(
                    0L to
                        listOf(
                            RawCaptionCue(0, 1_000, "gone"),
                            RawCaptionCue(1_000, 3_000, "cut"),
                            RawCaptionCue(5_000, 6_000, "kept"),
                        ),
                ),
            )
        val earlier = shiftedTrack(track, -2_000).cues()
        assertEquals(listOf("cut", "kept"), earlier.map { it.text })
        assertEquals(0L, earlier[0].startMs)
        assertEquals(1_000L, earlier[0].endMs)
        assertEquals(3_000L, earlier[1].startMs)
        assertEquals(MAX_MY_TRANSCRIPT_SHIFT_MS, clampMyTranscriptShift(500_000))
    }

    @Test
    fun tappedLinesBecomeLrcAndUntappedOnesShareTheRest() {
        val lrc = tappedTranscriptLrc(listOf("A", "B", "C", "D"), listOf(2_000, 65_430), durationMs = 125_430)
        val lines = lrc.lines()
        assertEquals("[00:02.00] A", lines[0])
        assertEquals("[01:05.43] B", lines[1])
        val cues = parseMyTranscript(lrc, null)!!.cues
        assertEquals(listOf("A", "B", "C", "D"), cues.map { it.text })
        assertTrue(cues[2].startMs > 65_430)
        assertTrue(cues[3].startMs > cues[2].startMs)
        assertTrue(cues[3].startMs < 125_430)
    }

    @Test
    fun lrcTimesUseMinutesSecondsAndHundredths() {
        assertEquals("[00:00.00]", lrcTime(-5))
        assertEquals("[01:02.50]", lrcTime(62_500))
        assertEquals("[61:01.99]", lrcTime(3_661_999))
    }

    @Test
    fun aTapBetweenTwoReportsAddsTheTimeSinceTheLastOne() {
        assertEquals(10_500L, estimatedPositionMs(10_000, paused = false, playbackRate = 1f, reportedAtMs = 1_000, nowMs = 1_500))
        assertEquals(11_000L, estimatedPositionMs(10_000, paused = false, playbackRate = 2f, reportedAtMs = 1_000, nowMs = 1_500))
        assertEquals(10_000L, estimatedPositionMs(10_000, paused = true, playbackRate = 1f, reportedAtMs = 1_000, nowMs = 9_000))
        // A report long ago adds at most 2 s, so a stalled page doesn't throw the time far ahead.
        assertEquals(12_000L, estimatedPositionMs(10_000, paused = false, playbackRate = 1f, reportedAtMs = 0, nowMs = 60_000))
    }

    @Test
    fun theLinesToTapAreEveryLineInOrder() {
        assertEquals(listOf("One", "Two"), myTranscriptLines("One\n\n  Two  \n"))
        assertEquals(listOf("Hi"), myTranscriptLines("1\n00:00:01,000 --> 00:00:02,000\nHi\n"))
    }
}
