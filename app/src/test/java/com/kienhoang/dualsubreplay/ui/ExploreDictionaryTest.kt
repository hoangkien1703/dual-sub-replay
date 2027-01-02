package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SavedWord
import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreDictionaryTest {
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
