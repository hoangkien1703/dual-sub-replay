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

    // Made-up prose, like a novel's page.
    private val chapter =
        "The keeper walked down to the harbor with a lamp in her hand. It was late, and the boats were quiet. " +
            "She knew that the storm would be here for the morning."

    @Test
    fun aPagesProseBeatsTheLanguageOfItsMenus() {
        // Kien, 2027-01-01: an Indonesian voice read an English chapter.
        for (menus in listOf("id", "vi", "ja", "ms", "da")) {
            assertEquals(menus, "en", pageTextLanguage("lamp", "A lamp.", chapter, menus))
            assertEquals(menus, "en", pageTextLanguage("Chapter 7: The Quiet Harbor", "Chapter 7: The Quiet Harbor", chapter, menus))
        }
        val indonesian = "Aku berjalan ke pelabuhan dengan lampu dan kamu tidak ada di sana. Ini malam yang sunyi untuk kita."
        assertEquals("id", pageTextLanguage("lampu", "", indonesian, "en"))
        assertEquals("id", pageTextLanguage("lampu", "", indonesian, "id"))
    }

    @Test
    fun aPageKeepsItsLanguageWhenTheTextCannotTell() {
        assertEquals("id", pageTextLanguage("lampu", "lampu", "", "id"))
        // Danish, Malay and Afrikaans have no word list, and share short words with others.
        val danish = "Han gik ned til havnen med en lampe i hånden. Det var sent, og der var ingen på vejen. En båd lå for enden af broen."
        assertEquals("da", pageTextLanguage("lampe", danish, danish, "da"))
        val malay = "Dia berjalan ke pelabuhan dengan lampu dan tidak ada orang di situ. Ini malam yang sunyi untuk itu."
        assertEquals("ms", pageTextLanguage("lampu", malay, malay, "ms"))
        val afrikaans = "Hy het met die lamp na die hawe gestap en dit is laat. Die bote van die dorp is stil op die water."
        assertEquals("af", pageTextLanguage("lamp", afrikaans, afrikaans, "af"))
    }

    @Test
    fun aForeignWordOrQuoteKeepsItsOwnLanguage() {
        assertEquals("ko", pageTextLanguage("바다", "The word 바다 means sea.", chapter, "en"))
        assertEquals("zh", pageTextLanguage("港口", "港口", chapter, "en"))
        assertEquals("ja", pageTextLanguage("港", "港 is read みなと.", "$chapter みなと", "en"))
        assertEquals("ja", pageTextLanguage("港", "港の明かり", "夜の港は静かだった。", "ja"))
        val quote = "El barco de la noche no es para los que se van, y yo lo sé."
        assertEquals("es", pageTextLanguage("barco", quote, chapter, "en"))
    }
}
