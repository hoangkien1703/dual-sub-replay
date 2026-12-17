package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionariesTest {
    private val pealim = Dictionary("Pealim", "https://www.pealim.com/search/?q={word}", "he")
    private val linguee = Dictionary("Linguee", "https://www.linguee.com/english-german/search?query={word}", "de")

    @Test
    fun everyLanguageGetsWiktionaryAndItsOwnBuiltInsFirst() {
        val japanese = dictionariesFor("ja", emptyList()).map { it.name }
        assertEquals(listOf("Jisho", "Wiktionary"), japanese)
        // A language without a built-in one still gets Wiktionary.
        assertEquals(listOf("Wiktionary"), dictionariesFor("vi", emptyList()).map { it.name })
        assertEquals(listOf("Wiktionary"), dictionariesFor(null, listOf(pealim)).map { it.name })
    }

    @Test
    fun ownDictionariesShowOnlyForTheirLanguage() {
        val own = listOf(pealim, linguee)
        assertEquals(listOf("Pealim", "Wiktionary", "Pealim"), dictionariesFor("he", own).map { it.name })
        assertTrue(dictionariesFor("he", own).last().own)
        assertEquals(listOf("DWDS", "Wiktionary", "Linguee"), dictionariesFor("de-DE", own).map { it.name })
        assertEquals(listOf("Cambridge", "Wiktionary"), dictionariesFor("en", own).map { it.name })
    }

    @Test
    fun oldAndRegionalCodesMeetTheirLanguage() {
        assertEquals("he", dictionaryLanguage("iw"))
        assertEquals("zh", dictionaryLanguage("zh-Hans"))
        assertEquals("pt", dictionaryLanguage("pt_BR"))
        assertEquals("id", dictionaryLanguage("in"))
        assertNull(dictionaryLanguage(""))
        assertNull(dictionaryLanguage(null))
        assertNull(dictionaryLanguage("12"))
        assertEquals(listOf("Pealim", "Wiktionary", "Pealim"), dictionariesFor("iw", listOf(pealim)).map { it.name })
    }

    @Test
    fun theWordGoesInEncodedWithSpacesAsPercent20() {
        assertEquals("https://jisho.org/search/%E7%8C%AB", dictionaryPage("https://jisho.org/search/{word}", "猫"))
        assertEquals(
            "https://www.spanishdict.com/translate/buenos%20d%C3%ADas",
            dictionaryPage("https://www.spanishdict.com/translate/{word}", " buenos días "),
        )
        assertEquals("https://example.com/?q=a%26b%3Dc", dictionaryPage("https://example.com/?q={word}", "a&b=c"))
        assertNull(dictionaryPage("https://jisho.org/search/{word}", "  "))
    }

    @Test
    fun onlyWebAddressesWithAPlaceForTheWordAreAccepted() {
        assertTrue(isDictionaryAddress("https://www.pealim.com/search/?q={word}"))
        assertTrue(isDictionaryAddress("http://example.com/{word}"))
        assertFalse(isDictionaryAddress("https://www.pealim.com/search/"))
        assertFalse(isDictionaryAddress("javascript:alert('{word}')"))
        assertFalse(isDictionaryAddress("intent://{word}#Intent;scheme=http;end"))
        assertFalse(isDictionaryAddress("file:///sdcard/{word}"))
        assertFalse(isDictionaryAddress("https://{word}.example.com/"))
        assertFalse(isDictionaryAddress("https:///{word}"))
        assertFalse(isDictionaryAddress("https://example.com/a b/{word}"))
        assertFalse(isDictionaryAddress("https://example.com/" + "a".repeat(MAX_DICTIONARY_ADDRESS) + "{word}"))
    }

    @Test
    fun aNewDictionarySaysWhatIsMissing() {
        assertEquals(NewDictionaryProblem.NO_NAME, newDictionaryProblem(" ", "https://a.com/{word}", "he", emptyList()))
        assertEquals(NewDictionaryProblem.NO_WORD_PLACE, newDictionaryProblem("A", "https://a.com/search?q=", "he", emptyList()))
        assertEquals(NewDictionaryProblem.NOT_AN_ADDRESS, newDictionaryProblem("A", "a.com/{word}", "he", emptyList()))
        assertEquals(NewDictionaryProblem.NOT_AN_ADDRESS, newDictionaryProblem("A", "pealim", "he", emptyList()))
        assertNull(newDictionaryProblem("Pealim", " https://www.pealim.com/search/?q={word} ", "he", emptyList()))
    }

    @Test
    fun theListStopsBeforeItOutgrowsABackup() {
        val address = "https://example.com/" + "a".repeat(200) + "?q={word}"
        val full = (1..20).map { Dictionary("Dictionary $it", address, "en") }
        val stored = full.takeWhile { encodeOwnDictionaries(full.take(full.indexOf(it) + 1)).length <= 3_900 }
        assertEquals(NewDictionaryProblem.NO_ROOM, newDictionaryProblem("One more", address, "en", stored))
        assertTrue(encodeOwnDictionaries(stored).length <= 3_900)
    }

    @Test
    fun ownDictionariesSurviveAStoreAndRead() {
        val own = listOf(pealim, linguee)
        assertEquals(own, parseOwnDictionaries(encodeOwnDictionaries(own)))
    }

    @Test
    fun brokenOrUnsafeStoredEntriesAreLeftOut() {
        assertEquals(emptyList<Dictionary>(), parseOwnDictionaries(null))
        assertEquals(emptyList<Dictionary>(), parseOwnDictionaries("not json"))
        val stored =
            """[{"name":"Pealim","address":"https://www.pealim.com/search/?q={word}","language":"iw"},
               {"name":"Bad","address":"javascript:{word}","language":"he"},
               {"name":"","address":"https://a.com/{word}","language":"he"},
               {"name":"No language","address":"https://a.com/{word}"},
               42]"""
        assertEquals(listOf(pealim), parseOwnDictionaries(stored))
    }

    @Test
    fun theChooserShowsTheSiteUnderEachName() {
        assertEquals("www.pealim.com", dictionarySite("https://www.pealim.com/search/?q={word}"))
        assertEquals("en.dict.naver.com", dictionarySite("https://en.dict.naver.com/#/search?query={word}"))
    }

    @Test
    fun builtInDictionariesCanBeHiddenPerLanguageAndRestored() {
        val hidden = setOf(HiddenDictionary("he", "Pealim"), HiddenDictionary("he", "Wiktionary"))
        assertEquals(emptyList<String>(), dictionariesFor("he", emptyList(), hidden).map { it.name })
        assertTrue(hasHiddenBuiltIns("he", hidden))
        // Hiding Wiktionary in Hebrew keeps it in other languages and when no language is known.
        assertEquals(listOf("Cambridge", "Wiktionary"), dictionariesFor("en", emptyList(), hidden).map { it.name })
        assertFalse(hasHiddenBuiltIns("en", hidden))
        assertEquals(listOf("Wiktionary"), dictionariesFor(null, emptyList(), hidden).map { it.name })
        assertFalse(hasHiddenBuiltIns(null, hidden))
        // Replacing a removed built-in with a learner-added one shows only the learner's version.
        val customPealim = Dictionary("Pealim", "https://www.pealim.com/search/?q={word}&lang=pt", "he")
        val shown = dictionariesFor("iw", listOf(customPealim), hidden)
        assertEquals(listOf(customPealim), shown)
    }

    @Test
    fun hiddenDictionariesSurviveAStoreAndReadAndDropBrokenEntries() {
        val hidden = setOf(HiddenDictionary("he", "Pealim"), HiddenDictionary("en", "Wiktionary"))
        assertEquals(hidden, parseHiddenDictionaries(encodeHiddenDictionaries(hidden)))
        assertEquals(emptySet<HiddenDictionary>(), parseHiddenDictionaries(null))
        assertEquals(emptySet<HiddenDictionary>(), parseHiddenDictionaries("not json"))
        val stored =
            """[{"language":"iw","name":"Pealim"},
               {"language":"","name":"Wiktionary"},
               {"language":"en","name":""},
               42]"""
        assertEquals(setOf(HiddenDictionary("he", "Pealim")), parseHiddenDictionaries(stored))
    }
}
