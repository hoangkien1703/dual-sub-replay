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
    fun onlyPlainWordsSpeakAutomaticallyAndPhrasesCanBeTranslated() {
        val phrase = parseWebWord("""{"text":"light through the trees"}""", 0f, 0f, true)!!
        assertFalse(phrase.speaksItself)
        assertTrue(phrase.automaticLookup)
        assertFalse(parseWebWord("""{"text":"code 123"}""", 0f, 0f, true)!!.automaticLookup)
    }

    @Test
    fun aBarThatReturnsAfterAScrollStaysQuiet() {
        val word = parseWebWord("""{"text":"lantern"}""", 0f, 0f, true)!!
        assertTrue(word.speaksItself)
        assertFalse(word.copy(again = true).speaksItself)
        assertTrue(word.copy(again = true).automaticLookup)
    }

    @Test
    fun aHeldWordKeepsItsSentenceForTheCard() =
        runTest {
            val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, _ -> null }, {})
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            val held = parseWebWord("""{"text":"lantern","line":"The lantern glows."}""", 0f, 0f, true)!!
            val card = session.articleSelection(held.text, held.line, "en", false)
            assertEquals("The lantern glows.", card.segment?.originalText)
            assertNull(card.videoId)
        }

    @Test
    fun phraseUsesReaderLanguagesAndPreservesCardContext() =
        runTest {
            val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, _ -> null }, {})
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            val phrase = session.articleSelection("les arbres", "Sous les arbres", "fr", false)
            assertTrue(phrase.isPhrase)
            assertEquals("fr", phrase.wordLanguage)
            assertEquals("vi", phrase.meaningLanguage)
            assertEquals(listOf(5, 9), phrase.parts.map { it.startIndex })
            val reverse = session.articleSelection("ánh trăng", "ánh trăng", "fr", true)
            assertEquals("vi", reverse.wordLanguage)
            assertEquals("fr", reverse.meaningLanguage)
            assertEquals("ánh trăng", reverse.segment?.translatedText)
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
