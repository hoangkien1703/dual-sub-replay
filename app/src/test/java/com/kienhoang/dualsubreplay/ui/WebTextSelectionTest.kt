package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class WebTextSelectionTest {
    @Test
    fun onlySingleWordsCanUseTapPronunciation() {
        val phrase = """{"text":"two words","lang":"en"}"""
        assertNull(parseWebWord(phrase, 3f, 6f, false))
        assertEquals("two words", parseWebWord(phrase, 3f, 6f, true)?.text)
        assertNull(parseWebWord("""{"text":"${"x".repeat(401)}"}""", 0f, 0f, true))
        assertNull(parseWebWord("null", 0f, 0f, false))
        assertEquals("nghiêng", parseWebWord("""{"text":"nghiêng","translated":true}""", 0f, 0f, false)?.text)
    }

    @Test
    fun numbersWaitForTheSpeaker() {
        fun tapped(text: String) = parseWebWord("""{"text":"$text"}""", 0f, 0f, false)!!.speaksItself
        assertTrue(tapped("lantern"))
        assertFalse(tapped("482913"))
        assertFalse(tapped("AB12"))
    }

    @Test
    fun translatedSelectionReversesTheWordCardLanguages() =
        runTest {
            var selected: LearningWordSelection? = null
            val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, _ -> null }, { selected = it })
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            session.onArticleWordTap("trăng", "ánh trăng", "en", true)
            assertEquals("vi", selected?.wordLanguage)
            assertEquals("en", selected?.meaningLanguage)
            assertEquals("ánh trăng", selected?.segment?.translatedText)
            assertFalse(session.bilingualReadEnabled)
            session.chooseSourceLanguage("fr")
            assertEquals("fr", session.resolvedReaderLanguage("en"))
        }
}
