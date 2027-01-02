package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.EnglishAffix
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.WordPart
import com.kienhoang.dualsubreplay.data.WordPartKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreDictionaryTest {
    @Test
    fun highlightsActualSpellingAndFindsTheFinalSuffix() {
        val root = EnglishAffix(WordPartKind.ROOT, "spect", listOf("spect", "spic"), "look", "nhìn", "inspect")
        val split = listOf(WordPart(root.kind, "spic", root))
        assertEquals(3..6, familyHighlight("conspicuous", root, split))
        assertEquals(2..6, familyHighlight("inspect", root, null))
        val suffix = root.copy(kind = WordPartKind.SUFFIX, forms = listOf("er"))
        assertEquals(6..7, familyHighlight("reporter", suffix, null))
        assertEquals(null, familyHighlight("reporter", root, null))
    }

    @Test
    fun examplesUseEnglishLinesOnlyAndMatchWholeWordsOnce() {
        val card = SavedWord("1", "port", null, "en", "fr", "port", "That PORT is busy.", "Le port.", null, 0, 0, false)
        val saved =
            listOf(
                card,
                card,
                card.copy(sentence = "We export cars."),
                card.copy(translated = true, sentence = "Le port.", translatedSentence = "A port!"),
                card.copy(thirdSentence = "Next port?", thirdLanguage = "en-US"),
            )
        assertEquals(listOf("That PORT is busy.", "A port!", "Next port?"), savedEnglishExamples("port", saved))
    }
}
