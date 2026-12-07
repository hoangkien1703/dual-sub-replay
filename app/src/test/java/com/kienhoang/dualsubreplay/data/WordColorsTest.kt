package com.kienhoang.dualsubreplay.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/** Word colors on both lines (spec docs/specs/2026-12-07-better-word-colors.md). */
class WordColorsTest {
    @Before
    fun loadEnglish() {
        assertTrue(EnglishMorphology.awaitReady())
        WordLinkStore.clear()
    }

    @After
    fun forgetLinks() = WordLinkStore.clear()

    private val example = "There are trends in food much as there are"
    private val exampleVi = "Có những xu hướng trong thực phẩm cũng như có"

    private fun parts(tokens: List<AnalyzedToken>): List<Pair<String, PartOfSpeech>> = tokens.map { it.text to it.partOfSpeech }

    @Test
    fun theOwnersExampleLineIsTaggedRight() {
        // The owner's screenshot, 2026-12-07: all nine English words were right, and must stay so.
        assertEquals(
            listOf(
                "There" to PartOfSpeech.PRONOUN,
                "are" to PartOfSpeech.VERB,
                "trends" to PartOfSpeech.NOUN,
                "in" to PartOfSpeech.PREPOSITION,
                "food" to PartOfSpeech.NOUN,
            ),
            parts(LanguageAwareTokenizer.tokenize(example, "en")).take(5),
        )
    }

    @Test
    fun matchedWordsColorWholeVietnameseWordsAndNothingIsGuessedByPosition() {
        val original = LanguageAwareTokenizer.tokenize(example, "en")
        val links = WordLinks(emptyMap()).plus(mapOf("trends" to "xu hướng", "food" to "thực phẩm", "in" to "trong"), first = false)

        val colored = parts(LanguageAwareTokenizer.alignAndTokenizeTranslation(exampleVi, original, "vi", links)).toMap()

        // Before: "xu" was a verb and "phẩm" an adverb, taken from the word at the same position.
        assertEquals(PartOfSpeech.NOUN, colored["xu"])
        assertEquals(PartOfSpeech.NOUN, colored["hướng"])
        assertEquals(PartOfSpeech.NOUN, colored["thực"])
        assertEquals(PartOfSpeech.NOUN, colored["phẩm"])
        assertEquals(PartOfSpeech.PREPOSITION, colored["trong"])
        // Grammar words from the Vietnamese word lists: "cũng như" is one conjunction, "những" has no counterpart.
        assertEquals(PartOfSpeech.CONJUNCTION, colored["cũng"])
        assertEquals(PartOfSpeech.CONJUNCTION, colored["như"])
        assertEquals(PartOfSpeech.UNALIGNED, colored["những"])
    }

    @Test
    fun withoutLinksUnknownWordsStayPlainAndTurnGrayOnceLinksArrive() {
        val original = LanguageAwareTokenizer.tokenize(example, "en")

        val before = parts(LanguageAwareTokenizer.alignAndTokenizeTranslation(exampleVi, original, "vi", links = null)).toMap()
        assertEquals(PartOfSpeech.OTHER, before["xu"])
        assertEquals(PartOfSpeech.OTHER, before["phẩm"])

        val after = parts(LanguageAwareTokenizer.alignAndTokenizeTranslation(exampleVi, original, "vi", WordLinks(emptyMap()))).toMap()
        assertEquals(PartOfSpeech.UNALIGNED, after["xu"])
    }

    @Test
    fun aOneLetterOriginalWordNeverColorsATranslatedWordThatContainsIt() {
        // Before: "I" matched every Vietnamese word with an "i" in it, so "đi" became a pronoun.
        val original = LanguageAwareTokenizer.tokenize("I want to go there", "en")

        val colored = parts(LanguageAwareTokenizer.alignAndTokenizeTranslation("Tôi muốn đi đến đó", original, "vi", links = null)).toMap()

        assertEquals(PartOfSpeech.VERB, colored["đi"]) // from the Vietnamese word list, not from "I"
        assertEquals(PartOfSpeech.PRONOUN, colored["Tôi"])
        val withAnA = LanguageAwareTokenizer.tokenize("It is a big day", "en")
        val day =
            parts(
                LanguageAwareTokenizer.alignAndTokenizeTranslation("Hôm nay là một ngày trọng đại", withAnA, "vi", links = null),
            ).toMap()
        assertEquals(PartOfSpeech.OTHER, day["nay"]) // contains "a", the article
    }

    @Test
    fun namesAndNumbersMatchTheSameWord() {
        val original = LanguageAwareTokenizer.tokenize("Both Cursor and OpenAI reached 31 points", "en")

        val colored =
            parts(
                LanguageAwareTokenizer.alignAndTokenizeTranslation("Cả Cursor và OpenAI đạt 31 điểm", original, "vi", links = null),
            ).toMap()

        assertEquals(PartOfSpeech.NOUN, colored["Cursor"])
        assertEquals(PartOfSpeech.NOUN, colored["OpenAI"])
        assertEquals(original.first { it.text == "31" }.partOfSpeech, colored["31"])
    }

    @Test
    fun aTranslationIntoEnglishUsesTheEnglishTagger() {
        val original = LanguageAwareTokenizer.tokenize("食べ物の流行がある", "ja")

        val colored = parts(LanguageAwareTokenizer.alignAndTokenizeTranslation("There are trends in food", original, "en", links = null))

        assertEquals(parts(LanguageAwareTokenizer.tokenize("There are trends in food", "en")), colored)
        assertEquals("trends" to PartOfSpeech.NOUN, colored[2])
    }

    @Test
    fun onlyLanguagesWithATaggerGetPartsOfSpeech() {
        assertTrue(LanguageAwareTokenizer.hasWordTagger("hello", "en-US"))
        assertTrue(LanguageAwareTokenizer.hasWordTagger("hola", "es"))
        assertTrue(LanguageAwareTokenizer.hasWordTagger("hallo", "de"))
        assertTrue(LanguageAwareTokenizer.hasWordTagger("食べる", "ja"))
        assertTrue(LanguageAwareTokenizer.hasWordTagger("你好", "zh-Hans"))
        assertFalse(LanguageAwareTokenizer.hasWordTagger("bonjour", "fr"))
        assertFalse(LanguageAwareTokenizer.hasWordTagger("안녕하세요", "ko"))
        assertFalse(LanguageAwareTokenizer.hasWordTagger("xin chào", "vi"))

        // Before: French and Korean words went through English word lists and came out as nouns.
        listOf("Je mange une pomme rouge" to "fr", "저는 사과를 먹어요" to "ko").forEach { (line, language) ->
            assertTrue(LanguageAwareTokenizer.tokenize(line, language).all { it.partOfSpeech == PartOfSpeech.OTHER })
        }
        // And a translation of such a line has nothing to take its colors from.
        val french = LanguageAwareTokenizer.tokenize("Je mange une pomme", "fr")
        assertTrue(
            LanguageAwareTokenizer
                .alignAndTokenizeTranslation("Tôi ăn một quả táo", french, "vi", WordLinks(emptyMap()))
                .all { it.partOfSpeech == PartOfSpeech.OTHER },
        )
    }

    @Test
    fun aPhraseMatchesWholeWordsOnly() {
        val text = "những xu hướng mới"
        val tokens = LanguageAwareTokenizer.tokenizeWordsWithOffsets(text)

        assertEquals(listOf(listOf(1, 2)), LanguageAwareTokenizer.phraseSpans(text, tokens, "Xu Hướng."))
        assertEquals(emptyList<List<Int>>(), LanguageAwareTokenizer.phraseSpans(text, tokens, "hướ"))
    }

    @Test
    fun aiLinksComeBeforeWordByWordTranslations() {
        WordLinkStore.add(listOf(exampleVi), mapOf("food" to "đồ ăn"))
        WordLinkStore.add(listOf(exampleVi), mapOf("food" to "thực phẩm"), fromAi = true)

        assertEquals(listOf("thực phẩm", "đồ ăn"), WordLinkStore.links(exampleVi)!!.phrasesFor("Food"))
    }

    @Test
    fun everyPairOfWordColorsIsEasyToTellApart() {
        // Pronoun and Noun were 11 apart (ΔE76 20.6 at worst) before 2026-12-07; now every pair is at least 28.
        val colors = PartOfSpeech.entries.filter { it != PartOfSpeech.OTHER }
        for (first in colors.indices) {
            for (second in first + 1 until colors.size) {
                val distance = deltaE76(colors[first].colorHex, colors[second].colorHex)
                assertTrue("${colors[first]} and ${colors[second]} are only $distance apart", distance >= 28.0)
            }
        }
    }

    private fun deltaE76(
        first: Long,
        second: Long,
    ): Double {
        val a = lab(first)
        val b = lab(second)
        return sqrt((a[0] - b[0]).pow(2) + (a[1] - b[1]).pow(2) + (a[2] - b[2]).pow(2))
    }

    private fun lab(argb: Long): DoubleArray {
        fun linear(channel: Long): Double {
            val c = (channel and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val r = linear(argb shr 16)
        val g = linear(argb shr 8)
        val b = linear(argb)
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883

        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
}
