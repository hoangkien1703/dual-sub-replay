package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.GermanMorphology
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.WordLinks
import com.kienhoang.dualsubreplay.data.germanGrammar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lighting up the words that carry a selection in the other line (spec docs/specs/2026-12-08-linked-word-glow.md). */
class LinkedWordsTest {
    private val original = "There are trends in food much as there are"
    private val translation = "Có những xu hướng trong thực phẩm cũng như có"

    @Before
    fun loadEnglish() = assertTrue(EnglishMorphology.awaitReady())

    private fun originalTokens(text: String = original) = subtitleWordTokens(text, "en")

    private fun translationTokens(text: String = translation) = subtitleWordTokens(text, "vi", originalTokens())

    private fun tapOriginal(
        word: String,
        text: String = original,
    ): LinkedTap {
        val start = text.indexOf(word)
        return LinkedTap(
            Any(),
            1,
            translated = false,
            line = text,
            lineTokens = originalTokens(text),
            start = start,
            end =
                start + word.length,
        )
    }

    private fun tapTranslation(
        word: String,
        text: String = translation,
    ): LinkedTap {
        val start = text.indexOf(word)
        return LinkedTap(
            Any(),
            1,
            translated = true,
            line = text,
            lineTokens = translationTokens(text),
            start = start,
            end =
                start + word.length,
        )
    }

    private fun words(
        text: String,
        spans: List<IntRange>,
    ) = spans.map { text.substring(it.first, it.last + 1) }

    private fun noLinks(translation: String): WordLinks? = null

    @Test
    fun anOriginalWordLightsUpTheBarsTranslationInTheTranslationLine() {
        val spans = linkedSpans(tapOriginal("food"), listOf("Thực phẩm"), translation, translationTokens(), "vi", ::noLinks)
        assertEquals(listOf("thực phẩm"), words(translation, spans))
    }

    @Test
    fun aTranslationWordLightsUpTheOriginalWordItTranslatesBackTo() {
        val spans = linkedSpans(tapTranslation("xu hướng"), listOf("trends"), original, originalTokens(), "en", ::noLinks)
        assertEquals(listOf("trends"), words(original, spans))
    }

    @Test
    fun nothingLightsUpWhenTheAnswerIsMissingOrFoundTwice() {
        // "there" is twice in the original line, and "dinner" is not in it at all.
        assertEquals(emptyList<IntRange>(), linkedSpans(tapTranslation("có"), listOf("there"), original, originalTokens(), "en", ::noLinks))
        assertEquals(
            emptyList<IntRange>(),
            linkedSpans(tapOriginal("food"), listOf("bữa tối"), translation, translationTokens(), "vi", ::noLinks),
        )
        assertEquals(
            emptyList<IntRange>(),
            linkedSpans(tapOriginal("food"), emptyList(), translation, translationTokens(), "vi", ::noLinks),
        )
    }

    @Test
    fun aPartOfTheWordNeverLightsUp() {
        // "hướng" alone is inside "xu hướng", but only whole words of the answer count.
        val spans = linkedSpans(tapOriginal("trends"), listOf("ướng"), translation, translationTokens(), "vi", ::noLinks)
        assertEquals(emptyList<IntRange>(), spans)
    }

    @Test
    fun anAnswerWithSeveralMeaningsLightsUpTheOneInTheLine() {
        val spans = linkedSpans(tapOriginal("trends"), listOf("khuynh hướng, xu hướng"), translation, translationTokens(), "vi", ::noLinks)
        assertEquals(listOf("xu hướng"), words(translation, spans))
    }

    @Test
    fun linksWinOverTheBarsAnswer() {
        val links = WordLinks(mapOf("much as" to listOf("cũng như"), "food" to listOf("thực phẩm")))
        val spans = linkedSpans(tapOriginal("food"), listOf("trong"), translation, translationTokens(), "vi") { links }
        assertEquals(listOf("thực phẩm"), words(translation, spans))
    }

    @Test
    fun aTranslationSyllableLightsUpTheOriginalWordLinkedToItsWord() {
        val links = WordLinks(mapOf("trends" to listOf("xu hướng")))
        val spans = linkedSpans(tapTranslation("hướng"), emptyList(), original, originalTokens(), "en") { links }
        assertEquals(listOf("trends"), words(original, spans))
    }

    @Test
    fun anEnglishAnswerMayDropItsLeadingToOrArticle() {
        val line = "Let us eat cake now"
        val tokens = subtitleWordTokens(line, "en")
        val tap = LinkedTap(Any(), 1, translated = true, line = "ケーキを食べたい", lineTokens = emptyList(), start = 3, end = 6)
        assertEquals(listOf("eat"), words(line, linkedSpans(tap, listOf("to eat"), line, tokens, "en", ::noLinks)))
        assertEquals(listOf("cake"), words(line, linkedSpans(tap, listOf("a cake"), line, tokens, "en", ::noLinks)))
    }

    @Test
    fun aOneWordAnswerMatchesTheDictionaryFormOfOneWord() {
        val line = "ケーキを食べた"
        val tokens =
            listOf(
                AnalyzedToken("ケーキ", 0, 3, PartOfSpeech.NOUN, baseForm = "ケーキ"),
                AnalyzedToken("を", 3, 4, PartOfSpeech.PARTICLE, baseForm = "を"),
                AnalyzedToken("食べ", 4, 6, PartOfSpeech.VERB, baseForm = "食べる"),
                AnalyzedToken("た", 6, 7, PartOfSpeech.PARTICLE, baseForm = "た"),
            )
        val tap = tapOriginal("food")
        assertEquals(listOf("食べ"), words(line, linkedSpans(tap, listOf("食べる"), line, tokens, "ja", ::noLinks)))
    }

    @Test
    fun theBarsAnswersSplitIntoTheirParts() {
        assertEquals(listOf("xu hướng, trào lưu", "xu hướng", "trào lưu"), meaningAnswers(listOf("xu hướng, trào lưu", " ", "Xu hướng")))
    }

    @Test
    fun bothPartsOfAGermanSplitVerbLightUpTogether() {
        assertTrue(GermanMorphology.awaitGrammarReady())
        val line = "Ich stehe morgen früh auf."
        val matches = germanGrammar(GermanMorphology.sentence(line)!!)
        val verb = line.indexOf("stehe")
        val particle = line.indexOf("auf")
        assertEquals(listOf("stehe", "auf"), words(line, separableVerbParts(matches, verb, verb + 5)))
        assertEquals(listOf("stehe", "auf"), words(line, separableVerbParts(matches, particle, particle + 3)))
        val morning = line.indexOf("morgen")
        assertEquals(emptyList<IntRange>(), separableVerbParts(matches, morning, morning + 6))
    }
}
