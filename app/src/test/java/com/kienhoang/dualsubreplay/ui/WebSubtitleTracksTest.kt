package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.parseWebSubtitleDocument
import com.kienhoang.dualsubreplay.data.webVttClockMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WebSubtitleTracksTest {
    private val tracks = WebSubtitleTracks()

    private fun cue(
        startMs: Long,
        text: String,
        endMs: Long = startMs + 2_000L,
    ) = RawCaptionCue(startMs, endMs, text)

    private fun putFile(
        url: String,
        content: String,
        language: String? = "en",
    ) = tracks.put(language, parseWebSubtitleDocument(content), language, webTrackSource(url), webVttClockMs(content))

    private fun lines(language: String? = "en") = tracks.select(language, "vi")?.second.orEmpty()

    private fun texts(language: String? = "en") = lines(language).map { it.text }

    @Test
    fun twoPeopleSpeakingAtOnceDoNotWipeTheEarlierLines() {
        val both = listOf(cue(60_000L, "- Hi"), cue(60_000L, "- Hello"))
        val known = listOf(cue(0L, "Earlier")) + both
        assertSame(known, joinTrackParts(known, both))
        val next = joinTrackParts(known, both + cue(63_000L, "Later"))
        assertEquals(listOf("Earlier", "- Hi", "- Hello", "Later"), next.map { it.text })
    }

    @Test
    fun aLineCutInTwoWhereAPartEndsIsOneLine() {
        val first = listOf(cue(4_000L, "Long", endMs = 6_000L))
        val joined = joinTrackParts(first, listOf(cue(6_000L, "Long", endMs = 8_000L)))
        assertEquals(listOf(cue(4_000L, "Long", endMs = 8_000L)), joined)
        // A part that is sent again does not cut it short.
        assertSame(joined, joinTrackParts(joined, first))
        val again = listOf(cue(0L, "No.", endMs = 500L), cue(900L, "No.", endMs = 1_400L))
        assertEquals(again, joinTrackParts(emptyList(), again))
    }

    @Test
    fun seekingBackPutsEarlierPartsInFront() {
        tracks.put("en", listOf(cue(600_000L, "Ten minutes in")), "en")
        tracks.put("en", listOf(cue(1_000L, "The start")), "en")
        assertEquals(listOf("The start", "Ten minutes in"), texts())
    }

    @Test
    fun partsThatCountFromZeroUseTheirPlaceInTheStream() {
        fun part(
            ticks: Long,
            body: String,
        ) = "WEBVTT\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:$ticks\n\n$body"
        // The video begins with a part where nobody speaks.
        putFile("https://a.test/en/seg-0.vtt?token=1", part(900_000L, ""))
        assertNull(tracks.select("en", "vi"))
        putFile("https://a.test/en/seg-2.vtt?token=2", part(1_980_000L, "00:01.000 --> 00:03.000\nTwo"))
        putFile("https://a.test/en/seg-1.vtt?token=3", part(1_440_000L, "00:01.000 --> 00:03.000\nOne"))
        assertEquals(listOf(cue(7_000L, "One"), cue(13_000L, "Two")), lines())
    }

    @Test
    fun anEarlierPartMovesTheLinesAlreadyHere() {
        tracks.put("en", listOf(cue(1_000L, "Two")), "en", "s", clockMs = 16_000L)
        tracks.put("en", listOf(cue(1_000L, "One")), "en", "s", clockMs = 10_000L)
        assertEquals(listOf(cue(1_000L, "One"), cue(7_000L, "Two")), lines())
    }

    @Test
    fun partsWithTimesOfTheWholeVideoStayWhereTheyAre() {
        val head = "WEBVTT\r\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\r\n\r\n"
        putFile("https://a.test/1.vtt", head + "00:01.000 --> 00:03.000\r\nOne")
        putFile("https://a.test/2.vtt", head + "01:01.000 --> 01:03.000\r\nTwo")
        assertEquals(listOf(cue(1_000L, "One"), cue(61_000L, "Two")), lines())
        assertEquals(10_000L, webVttClockMs(head))
        assertNull(webVttClockMs("WEBVTT\n\n00:01.000 --> 00:03.000\nX-TIMESTAMP"))
    }

    @Test
    fun twoTracksLoadedSideBySideAreNotMixed() {
        fun part(
            seconds: Int,
            text: String,
        ) = "WEBVTT\n\n00:$seconds.000 --> 00:${seconds + 2}.000\n$text"
        putFile("https://a.test/x/1.vtt", part(10, "One"), language = null)
        putFile("https://a.test/y/1.vtt", part(10, "Uno"), language = null)
        putFile("https://a.test/x/2.vtt", part(20, "Two"), language = null)
        putFile("https://a.test/y/2.vtt", part(20, "Dos"), language = null)
        assertEquals(listOf("Uno", "Dos"), texts(null))
    }

    @Test
    fun aTrackWithSoundsWrittenOutStaysApart() {
        val plain = listOf(cue(1_000L, "Hello"), cue(9_000L, "Bye"))
        val sounds = listOf(cue(1_000L, "Hello"), cue(5_000L, "[door slams]"), cue(9_000L, "Bye"))
        tracks.put("en", sounds, "en", "player:captions:English CC:2")
        tracks.put("en", plain.map { it.copy(startMs = it.startMs + 100L) } + cue(5_100L, "Wait"), "en", "player:subtitles:English:1")
        assertEquals(listOf("Hello", "Wait", "Bye"), texts())
    }

    @Test
    fun theSameTrackFromAFileAndFromThePlayerIsOneList() {
        val whole = listOf(cue(1_000L, "One"), cue(5_000L, "Two"), cue(9_000L, "Three"))
        tracks.put("en", whole, "en", "https://a.test/en.vtt")
        val shown = lines()
        tracks.put("en", whole.take(2), "en", "player:subtitles:English:")
        assertSame(shown, lines())
    }

    @Test
    fun aSourceIsTheSameForAllPartsOfATrack() {
        val first = webTrackSource("https://a.test/v7/en/seg-1.vtt?sig=abc#t")
        assertEquals("https://a.test/v7/en/seg-#.vtt", first)
        assertEquals(first, webTrackSource("https://a.test/v7/en/seg-12.vtt?sig=def"))
        assertNotEquals(first, webTrackSource("https://a.test/v7/en-sdh/seg-1.vtt"))
    }
}
