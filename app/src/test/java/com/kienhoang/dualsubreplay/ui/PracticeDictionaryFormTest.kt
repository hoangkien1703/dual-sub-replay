package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SpanishMorphology
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeDictionaryFormTest {
    private fun word(
        text: String,
        language: String = "es",
        sentence: String = "Hablo español todos los días.",
        baseForm: String? = null,
    ) = SavedWord(
        id = "id-$text",
        word = text,
        reading = null,
        wordLanguage = language,
        meaningLanguage = "en",
        meaning = "I speak",
        sentence = sentence,
        translatedSentence = "I speak Spanish every day.",
        videoId = "dQw4w9WgXcQ",
        startMs = 1_000,
        endMs = 3_000,
        translated = false,
        baseForm = baseForm,
    )

    @Test fun storedBaseFormIsUsedWhenDifferentFromWord() {
        assertEquals("hablar", resolvePracticeDictionaryForm(word("Hablo", baseForm = "hablar")))
        assertNull(resolvePracticeDictionaryForm(word("hablar", baseForm = "hablar")))
    }

    @Test fun legacySpanishSavedWordResolvesInfinitiveOffline() {
        SpanishMorphology.warmUp()
        assertTrue(SpanishMorphology.awaitReady())
        val legacy = word("Hablo", language = "es", sentence = "Hablo español todos los días.", baseForm = null)
        assertEquals("hablar", resolvePracticeDictionaryForm(legacy))
    }

    @Test fun phrasesDoNotShowSingleWordDictionaryForm() {
        val phrase = word("Hablo español", language = "es", baseForm = null)
        assertNull(resolvePracticeDictionaryForm(phrase))
    }

    @Test fun practiceSearchMatchesDictionaryForm() {
        val saved = word("Hablo", baseForm = "hablar")
        assertTrue(matchesPracticeSearch(saved, "hablar"))
        assertFalse(matchesPracticeSearch(saved, "comer"))
    }
}
