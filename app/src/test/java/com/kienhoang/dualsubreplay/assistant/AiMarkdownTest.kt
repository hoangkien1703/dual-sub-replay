package com.kienhoang.dualsubreplay.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AiMarkdownTest {
    private fun styled(
        formatted: AiFormattedText,
        style: AiSpanStyle,
    ) = formatted.spans.filter { it.style == style }.map { formatted.text.substring(it.start, it.end) }

    @Test
    fun boldAndCodeLoseTheirMarkers() {
        val formatted = formatAiReply("**に** marks the `target` of an action.")
        assertEquals("に marks the target of an action.", formatted.text)
        assertEquals(listOf("に"), styled(formatted, AiSpanStyle.BOLD))
        assertEquals(listOf("target"), styled(formatted, AiSpanStyle.CODE))
    }

    @Test
    fun headingsAreBoldAndBulletsAreDots() {
        val formatted = formatAiReply("## Meaning\n- to take (a photo)\n* hard, tough\n\nDone.")
        assertEquals("Meaning\n• to take (a photo)\n• hard, tough\n\nDone.", formatted.text)
        assertEquals(listOf("Meaning"), styled(formatted, AiSpanStyle.BOLD))
    }

    @Test
    fun codeFencesKeepTheirLinesAsCode() {
        val formatted = formatAiReply("Example:\n```\n写真を撮る\n```\nEnd")
        assertEquals("Example:\n写真を撮る\nEnd", formatted.text)
        assertEquals(listOf("写真を撮る"), styled(formatted, AiSpanStyle.CODE))
    }

    /** Seen on the owner's phone 2026-12-24: answers showed "*to feel*" with its stars. */
    @Test
    fun italicLosesItsStars() {
        val formatted = formatAiReply("**感じる** means *to feel*. 「*気*」は*き*と読む。")
        assertEquals("感じる means to feel. 「気」はきと読む。", formatted.text)
        assertEquals(listOf("to feel", "気", "き"), styled(formatted, AiSpanStyle.ITALIC))
        assertEquals(listOf("感じる"), styled(formatted, AiSpanStyle.BOLD))
    }

    @Test
    fun boldAndItalicHoldEachOther() {
        val both = formatAiReply("***really***")
        assertEquals("really", both.text)
        assertEquals(listOf("really"), styled(both, AiSpanStyle.BOLD))
        assertEquals(listOf("really"), styled(both, AiSpanStyle.ITALIC))
        val inside = formatAiReply("- **気 (*ki*)** and **the word *ki*** too")
        assertEquals("• 気 (ki) and the word ki too", inside.text)
        assertEquals(listOf("ki", "ki"), styled(inside, AiSpanStyle.ITALIC))
        assertEquals(listOf("気 (ki)", "the word ki"), styled(inside, AiSpanStyle.BOLD))
        assertEquals("**not bold**", formatAiReply("`**not bold**`").text)
    }

    @Test
    fun starsThatAreNotItalicStay() {
        listOf("2 * 3 * 4", "2*3*4", "a * b", "*open", "5* hotel, 4* hotel", "f*** it").forEach {
            assertEquals(it, formatAiReply(it).text)
        }
    }

    @Test
    fun unclosedMarkersStayAsWritten() {
        assertEquals("2 ** 3 and a ` tick", formatAiReply("2 ** 3 and a ` tick").text)
        assertEquals("****", formatAiReply("****").text)
    }
}
