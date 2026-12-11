package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTranscriptLinesTest {
    @Test
    fun wholeTurnFinalsAndInterimsShowEachWordOnce() {
        val lines = LiveTranscriptAssembler()
        assertEquals("Hello", lines.interim("Hello"))
        assertEquals("Hello there", lines.final("Hello there"))
        assertEquals("Hello there how", lines.interim("Hello there how"))
        assertEquals("Hello there how are", lines.interim("how are"))
        assertEquals("Hello there how are you", lines.final("Hello there how are you"))
    }

    @Test
    fun finalsThatComeInPiecesAreJoined() {
        val lines = LiveTranscriptAssembler()
        lines.final("Buenos días")
        assertEquals("Buenos días a todos", lines.final("a todos"))
        assertEquals("Buenos días a todos", lines.final("a todos"))
    }

    @Test
    fun aNewTurnStartsANewLine() {
        val lines = LiveTranscriptAssembler()
        lines.final("First turn.")
        lines.turnDone()
        assertEquals("First turn.", lines.line)
        assertEquals("Second", lines.interim("Second"))
    }

    @Test
    fun chineseAndJapaneseJoinWithoutSpaces() {
        assertEquals("今日はいい天気", joinSpoken("今日は", "いい天気"))
        assertEquals("你好世界", joinSpoken("你好", "世界"))
        assertEquals("hi there", joinSpoken("hi", "there"))
    }

    @Test
    fun aLongTurnShowsItsNewestSentences() {
        val text = "This is the first sentence. This is the second one. And this is the third."
        assertEquals("And this is the third.", lineTail(text, 30))
        assertEquals("words at the end", lineTail("many many many words at the end", 17))
    }

    @Test
    fun theScriptTellsSomeLanguages() {
        assertEquals("ko", scriptLanguage("안녕하세요"))
        assertEquals("ja", scriptLanguage("今日はいい天気"))
        assertEquals("zh", scriptLanguage("你好世界"))
        assertEquals("ru", scriptLanguage("Привет"))
        assertNull(scriptLanguage("Hola amigos"))
    }

    @Test
    fun nothingShowsBeforeAnyWords() {
        assertNull(LiveTranscriptAssembler().line)
    }
}
