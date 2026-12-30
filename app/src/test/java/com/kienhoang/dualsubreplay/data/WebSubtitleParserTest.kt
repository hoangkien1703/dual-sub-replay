package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSubtitleParserTest {
    @Test
    fun parsesWebVttCuesAndStripsTags() {
        val vtt =
            """
            WEBVTT

            00:00:01.000 --> 00:00:03.500
            <i>Ciao</i> mondo!

            00:05.000 --> 00:07.250
            Seconda riga
            con a capo
            """.trimIndent()
        val cues = parseWebSubtitleDocument(vtt)
        assertEquals(2, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("Ciao mondo!", cues[0].text)
        assertEquals(5_000L, cues[1].startMs)
        assertEquals(7_250L, cues[1].endMs)
        assertEquals("Seconda riga con a capo", cues[1].text)
    }

    @Test
    fun parsesSrtCues() {
        val srt =
            """
            1
            00:01:02,500 --> 00:01:05,000
            Hello &amp; welcome
            """.trimIndent()
        val cues = parseWebSubtitleDocument(srt)
        assertEquals(1, cues.size)
        assertEquals(62_500L, cues[0].startMs)
        assertEquals(65_000L, cues[0].endMs)
        assertEquals("Hello & welcome", cues[0].text)
    }

    @Test
    fun parsesTtmlCuesWithClockAndSecondUnits() {
        val ttml =
            """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="00:00:02.000" end="00:00:04.500">Buongiorno<br/>a tutti</p>
                  <p begin="10.5s" dur="2.5s">Secondo blocco</p>
                </div>
              </body>
            </tt>
            """.trimIndent()
        val cues = parseWebSubtitleDocument(ttml)
        assertEquals(2, cues.size)
        assertEquals(2_000L, cues[0].startMs)
        assertEquals(4_500L, cues[0].endMs)
        assertEquals("Buongiorno a tutti", cues[0].text)
        assertEquals(10_500L, cues[1].startMs)
        assertEquals(13_000L, cues[1].endMs)
        assertEquals("Secondo blocco", cues[1].text)
    }

    @Test
    fun ignoresPreviewImagesButKeepsDialogueInMixedVtt() {
        val previews = "WEBVTT\n\n00:00.000 --> 00:02.000\nthumbnails/sprite_0.webp#xywh=1120,0,160,90"
        assertTrue(parseWebSubtitleDocument(previews).isEmpty())
        val mixed = previews + "\n\n00:02.000 --> 00:04.000\nUse the #xywh tag."
        assertEquals(listOf("Use the #xywh tag."), parseWebSubtitleDocument(mixed).map { it.text })
    }

    @Test
    fun readsStyledAssDialogueInTimeOrderAndSkipsGraphicsAndComments() {
        val ass =
            """
            [Script Info]
            Title: Example
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Comment: 0,0:00:00.00,0:00:04.00,Default,,0,0,0,,Ignore
            Dialogue: 0,0:01:03.20,0:01:05.00,Default,,0,0,0,,{\p1}m 0 0 l 4 4{\p0}
            Dialogue: 0,0:01:03.20,0:01:05.00,Default,,0,0,0,,Good\hday!
            Dialogue: 0,0:01:00.05,0:01:02.90,Default,,0,0,0,,{\i1}Hi,{\i0}\Nthere!
            Dialogue: 0,bad,0:00:01.00,Default,,0,0,0,,Bad time
            Dialogue: 0,0:00:02.00,0:00:01.00,Default,,0,0,0,,Backwards
            [Fonts]
            Dialogue: 0,0:00:04.00,0:00:05.00,Default,,0,0,0,,Outside events
            """.trimIndent()
        assertEquals(
            listOf(RawCaptionCue(60_050, 62_900, "Hi, there!"), RawCaptionCue(63_200, 65_000, "Good day!")),
            parseWebSubtitleDocument(ass),
        )
    }

    @Test
    fun followsSsaColumnsAndPreservesCommas() {
        val ssa =
            """
            [Events]
            Format: Marked, End, Start, Style, Text
            Dialogue: Marked=0,0:00:03.40,0:00:01.02,Default,One,\ntwo, three
            Dialogue: Marked=0,0:00:05.00
            """.trimIndent()
        assertEquals(listOf(RawCaptionCue(1_020, 3_400, "One, two, three")), parseWebSubtitleDocument(ssa))
    }

    @Test
    fun detectsSubtitleUrlsAndContentTypes() {
        assertTrue(isSubtitleResource("https://cdn.example.com/tracks/it.vtt?token=1"))
        assertTrue(isSubtitleResource("https://cdn.example.com/sub.srt"))
        assertTrue(isSubtitleResource("https://cdn.example.com/sub.ttml"))
        assertTrue(isSubtitleResource("https://cdn.example.com/api/captions", "text/vtt; charset=utf-8"))
        assertTrue(isSubtitleResource("https://cdn.example.com/api/captions", "application/ttml+xml"))
        assertTrue(isSubtitleResource("https://cdn.example.com/dialogue.ASS?lang=en"))
        assertTrue(isSubtitleResource("https://cdn.example.com/dialogue.ssa"))
        assertTrue(isSubtitleResource("https://cdn.example.com/track", "text/x-ssa; charset=utf-8"))
        assertFalse(isSubtitleResource("https://cdn.example.com/video.mp4", "video/mp4"))
    }
}
