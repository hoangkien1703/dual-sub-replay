package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideReplayPictureTest {
    @Test
    fun usesTheChosenLanguages() {
        assertEquals("ja" to "vi", cafeLanguages("ja", "vi"))
        assertEquals("pt" to "zh-tw", cafeLanguages("pt-BR", "zh-TW"))
    }

    @Test
    fun fallsBackToEnglishAndNeverShowsOneLanguageTwice() {
        assertEquals("en" to "vi", cafeLanguages("auto", "vi"))
        assertEquals("es" to "en", cafeLanguages(null, null))
        assertEquals("en" to "ko", cafeLanguages("ko", "ko"))
        assertEquals("en" to "fr", cafeLanguages("track:abc", "fr"))
    }

    @Test
    fun everyLanguageHasTheThreeLines() {
        CAFE_LINES.forEach { (language, lines) -> assertEquals(language, 3, lines.size) }
    }
}
