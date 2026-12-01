package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsLanguageTest {
    // Made-up lines in the style of a song; no real lyrics.
    private val english =
        listOf(
            "I walk along the river in the rain",
            "and you are the light that I know",
            "so tell me what you want from me",
            "all the stars are falling in my hands",
        )

    @Test
    fun englishLyricsAreNotNamedAfterAJapaneseGuess() {
        // Kien's screenshot (2026-12-01): an English song showed "Japanese (song lyrics)".
        assertEquals("en", lyricsLanguage(english, "ja"))
        assertEquals("en", lyricsLanguage(english, "en"))
    }

    @Test
    fun commonWordsTellLatinLanguagesApart() {
        val spanish = listOf("yo quiero que me mires", "en la noche de mi corazón", "por favor no te vayas", "como el mar y la luna")
        assertEquals("es", lyricsLanguage(spanish, "en"))
        assertEquals("es", lyricsLanguage(spanish, "ja"))
        val vietnamese = listOf("em có biết anh yêu em", "là những ngày không có ta", "người ơi cho tôi một lần")
        assertEquals("vi", lyricsLanguage(vietnamese, "en"))
    }

    @Test
    fun aFittingGuessStays() {
        assertEquals("ja", lyricsLanguage(listOf("雪が降る夜に", "君のことを思い出す"), "ja"))
        assertEquals("zh-TW", lyricsLanguage(listOf("我們一起走過的路"), "zh-TW"))
        // Too few common words to tell: a Latin-letter guess stays.
        assertEquals("fr", lyricsLanguage(listOf("Oh oh oh", "yeah"), "fr"))
        assertEquals("ja", lyricsLanguage(listOf("♪", "..."), "ja"))
    }

    @Test
    fun otherWritingSystemsNameTheirLanguage() {
        assertEquals("ja", lyricsLanguage(listOf("雪が降る夜に", "君のことを思い出す"), "en"))
        assertEquals("zh", lyricsLanguage(listOf("我们一起走过的路", "你是我的光"), "en"))
        assertEquals("ko", lyricsLanguage(listOf("너를 사랑해", "오늘 밤 my love"), "ja"))
        assertEquals("ru", lyricsLanguage(listOf("я люблю тебя"), "en"))
    }

    @Test
    fun fewCommonWordsSayNothing() {
        assertNull(commonWordLanguage(listOf("la la la")))
        assertEquals("en", commonWordLanguage(english))
    }
}
