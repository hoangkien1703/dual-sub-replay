package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Reading burned-in subtitles (owner OK 2026-12-08, docs/specs/2026-12-08-read-text-on-the-video.md). */
class ScreenTextTest {
    // A 960 × 300 band, like the bottom 40 % of a 1280 × 720 video scaled to 960 wide.
    private val width = 960
    private val height = 300

    private fun line(
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        confidence: Float = 0.9f,
        language: String? = null,
    ) = OcrLine(text, left, top, right, bottom, confidence, language)

    @Test fun theRecognizerFollowsTheChosenLanguageThenTheTitle() {
        assertEquals(ScreenTextScript.JAPANESE, screenTextScriptFor("Funny clip", "ja"))
        assertEquals(ScreenTextScript.KOREAN, screenTextScriptFor("런닝맨 레전드", "auto"))
        assertEquals(ScreenTextScript.JAPANESE, screenTextScriptFor("ドラマ 第1話", "auto"))
        assertEquals(ScreenTextScript.CHINESE, screenTextScriptFor("甄嬛传 第1集", "auto"))
        assertEquals(ScreenTextScript.DEVANAGARI, screenTextScriptFor("हिंदी कहानी", "auto"))
        // An English title often hides a Chinese drama: the Chinese recognizer reads Latin too.
        assertEquals(ScreenTextScript.CHINESE, screenTextScriptFor("Eng Sub | Love story EP01", "auto"))
    }

    @Test fun theSubtitleIsTheBottomCentredLineNotTheCornerLogo() {
        val lines =
            listOf(
                line("iQIYI", 860, 20, 950, 60),
                line("我们走吧", 380, 220, 580, 270),
            )
        val picked = pickSubtitleLines(lines, width, height, ScreenTextScript.CHINESE)
        assertEquals(listOf("我们走吧"), picked.map { it.text })
    }

    @Test fun furiganaAndSmallGlossesOverTheLineAreLeftOut() {
        // Owner's phone test 2026-12-08: the small line over the subtitle was read in front of it.
        val gloss =
            listOf(
                line("ぜひ、最初から最後まで見てください。", 120, 220, 840, 262),
                line("さいしょ beginning さいご end", 240, 190, 680, 214),
            )
        assertEquals("ぜひ、最初から最後まで見てください。", joinSubtitleLines(pickSubtitleLines(gloss, width, height, ScreenTextScript.JAPANESE)))
        val furiganaOnTwoLines =
            listOf(
                line("今の気持ちはどうでしょうか?", 270, 250, 690, 292),
                line("いま きも", 280, 228, 440, 246),
                line("受験した方はいよいよ来週結果が発表されますね", 70, 165, 900, 207),
                line("じゅけん かた らいしゅう けっか はっぴょう", 70, 143, 880, 161),
            )
        assertEquals(
            "受験した方はいよいよ来週結果が発表されますね今の気持ちはどうでしょうか?",
            joinSubtitleLines(pickSubtitleLines(furiganaOnTwoLines, width, height, ScreenTextScript.JAPANESE)),
        )
    }

    @Test fun aTwoLineSubtitleIsJoinedTopToBottom() {
        val lines =
            listOf(
                line("and never came back.", 330, 240, 630, 280),
                line("He left in the morning", 310, 190, 650, 230),
            )
        val picked = pickSubtitleLines(lines, width, height, ScreenTextScript.LATIN)
        assertEquals("He left in the morning and never came back.", joinSubtitleLines(picked))
    }

    @Test fun aChineseSubtitleKeepsOnlyItsHanLineWhenEnglishSitsUnderIt() {
        val lines =
            listOf(
                line("你在干什么", 380, 170, 580, 215),
                line("What are you doing?", 340, 230, 620, 270),
            )
        val picked = pickSubtitleLines(lines, width, height, ScreenTextScript.CHINESE)
        assertEquals(listOf("你在干什么"), picked.map { it.text })
    }

    @Test fun noiseIsLeftOut() {
        val lines =
            listOf(
                // One letter, too small, unsure, and off to the side.
                line("I", 470, 230, 490, 270),
                line("tiny watermark", 400, 280, 560, 288),
                line("Blurry words", 400, 230, 560, 270, confidence = 0.2f),
                line("Side sign", 20, 200, 180, 260),
            )
        assertTrue(pickSubtitleLines(lines, width, height, ScreenTextScript.LATIN).isEmpty())
        assertNull(screenTextLine(lines, width, height, ScreenTextScript.LATIN, "en"))
    }

    @Test fun cjkLinesJoinWithoutASpace() {
        val lines = listOf(line("我们", 0, 0, 1, 1), line("走吧", 0, 2, 1, 3))
        assertEquals("我们走吧", joinSubtitleLines(lines))
    }

    @Test fun theLanguageComesFromTheScriptThenMlKitThenTheFallback() {
        assertEquals("zh", screenTextLanguage("我们走吧", ScreenTextScript.CHINESE, null, "en"))
        assertEquals("ja", screenTextLanguage("行きましょう", ScreenTextScript.JAPANESE, null, "en"))
        assertEquals("ja", screenTextLanguage("先生", ScreenTextScript.JAPANESE, null, "en"))
        assertEquals("ko", screenTextLanguage("가자", ScreenTextScript.KOREAN, null, "en"))
        assertEquals("hi", screenTextLanguage("चलो", ScreenTextScript.DEVANAGARI, null, "en"))
        assertEquals("es", screenTextLanguage("Vámonos", ScreenTextScript.CHINESE, "es", "en"))
        assertEquals("de", screenTextLanguage("Komm", ScreenTextScript.LATIN, "und", "de"))
        assertEquals("en", screenTextFallbackLanguage("auto"))
        assertEquals("pt", screenTextFallbackLanguage("pt-BR"))
    }

    @Test fun screenTextLinePicksTheLanguageOfThePickedLines() {
        val lines = listOf(line("¿Dónde estás?", 380, 220, 580, 270, language = "es"))
        assertEquals(ScreenTextLine("¿Dónde estás?", "es"), screenTextLine(lines, width, height, ScreenTextScript.CHINESE, "en"))
    }

    @Test fun similarityIgnoresSpacesPunctuationAndCase() {
        assertEquals(1.0, screenTextSimilarity("Hello, world!", "hello world"), 0.0001)
        assertTrue(screenTextSimilarity("我们走吧", "我们走吗") >= SCREEN_TEXT_SAME_LINE_SIMILARITY)
        assertTrue(screenTextSimilarity("Good morning", "See you later") < SCREEN_TEXT_SAME_LINE_SIMILARITY)
    }

    @Test fun theStabilizerKeepsALineThroughOcrNoiseAndClearsOnAnEmptyBand() {
        val stabilizer = ScreenTextStabilizer()
        assertTrue(stabilizer.accept(ScreenTextLine("He left in the morning", "en")))
        val first = stabilizer.revision
        // The same subtitle read slightly differently keeps its line and revision.
        assertFalse(stabilizer.accept(ScreenTextLine("He left in the mornlng", "en")))
        assertEquals(first, stabilizer.revision)
        assertEquals("He left in the morning", stabilizer.current?.text)
        // A new subtitle is a new revision.
        assertTrue(stabilizer.accept(ScreenTextLine("and never came back", "en")))
        assertTrue(stabilizer.revision > first)
        // An empty band clears it, once.
        assertTrue(stabilizer.accept(null))
        assertNull(stabilizer.current)
        assertFalse(stabilizer.accept(null))
    }

    @Test fun thePagesAnswerIsReadSafely() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val image = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg)
        val raw = "\"{\\\"w\\\":960,\\\"h\\\":300,\\\"t\\\":12.5,\\\"image\\\":\\\"$image\\\"}\""
        val frame = parseScreenTextFrame(raw)
        assertNotNull(frame)
        assertEquals(960, frame!!.width)
        assertEquals(300, frame.height)
        assertEquals(12_500L, frame.timeMs)
        assertTrue(frame.jpeg!!.contentEquals(jpeg))

        assertTrue(parseScreenTextFrame("\"{\\\"same\\\":true}\"")!!.same)
        assertTrue(parseScreenTextFrame("\"{\\\"unreadable\\\":true}\"")!!.unreadable)
        assertNull(parseScreenTextFrame(null))
        assertNull(parseScreenTextFrame("null"))
        assertNull(parseScreenTextFrame("\"{\\\"w\\\":960,\\\"h\\\":300,\\\"image\\\":\\\"data:image/png;base64,AA==\\\"}\""))
        assertNull(parseScreenTextFrame("\"not json\""))
    }
}
