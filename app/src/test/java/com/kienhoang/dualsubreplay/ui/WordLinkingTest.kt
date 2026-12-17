package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordLinkStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Finding the translation's words for each original word (spec docs/specs/2026-12-07-better-word-colors.md). */
class WordLinkingTest {
    @Before
    fun loadEnglish() {
        assertTrue(EnglishMorphology.awaitReady())
        WordLinkStore.clear()
    }

    @After
    fun forgetLinks() = WordLinkStore.clear()

    private fun rows(count: Int) =
        List(
            count,
        ) { SubtitleSegment(it.toLong(), it * 2_000L, it * 2_000L + 1_900, "The cat number $it eats fish", "Con mèo số $it ăn cá") }

    @Test
    fun playingLinesAskOncePerSixLinesAndKeepTheLinks() =
        runTest {
            val requests = mutableListOf<List<String>>()
            val preparer =
                WordLinkPreparer(
                    scope = this,
                    tokens = { text, language -> LanguageAwareTokenizer.tokenize(text, language) },
                    translateWords = { _, _, words ->
                        requests += words
                        words.map { mapOf("cat" to "mèo", "fish" to "cá", "eats" to "ăn")[it.lowercase()] }
                    },
                )
            val segments = rows(30)
            segments.indices.forEach { index ->
                preparer.prepare(segments, index, "en", "vi")
                testScheduler.advanceUntilIdle()
            }

            assertEquals(5, requests.size)
            // Words already asked about in this request are sent once.
            assertEquals(requests.first().distinctBy { it.lowercase() }, requests.first())
            val links = WordLinkStore.links("Con mèo số 7 ăn cá")!!
            assertEquals(listOf("mèo"), links.phrasesFor("cat"))
            val original = LanguageAwareTokenizer.tokenize(segments[7].originalText, "en")
            val colored =
                LanguageAwareTokenizer
                    .alignAndTokenizeTranslation("Con mèo số 7 ăn cá", original, "vi")
                    .associate { it.text to it.partOfSpeech }
            assertEquals(PartOfSpeech.NOUN, colored["mèo"])
            assertEquals(original.first { it.text == "eats" }.partOfSpeech, colored["ăn"])
            assertEquals(PartOfSpeech.UNALIGNED, colored["số"])
        }

    @Test
    fun aFailedRequestIsAskedAgainOnALaterLine() =
        runTest {
            var calls = 0
            val preparer =
                WordLinkPreparer(
                    scope = this,
                    tokens = { text, language -> LanguageAwareTokenizer.tokenize(text, language) },
                    translateWords = { _, _, _ ->
                        calls++
                        null
                    },
                )
            val segments = rows(3)
            preparer.prepare(segments, 0, "en", "vi")
            testScheduler.advanceUntilIdle()
            preparer.prepare(segments, 1, "en", "vi")
            testScheduler.advanceUntilIdle()

            assertEquals(2, calls)
            assertNull(WordLinkStore.links("Con mèo số 1 ăn cá"))
        }

    @Test
    fun aTranslationWithItsOwnTaggerOrAnUntaggedOriginalNeedsNoLinks() {
        val english = LanguageAwareTokenizer.tokenize("The cat eats fish", "en")
        val segment = SubtitleSegment(0, 0, 1, "The cat eats fish", "Die Katze frisst Fisch")

        assertEquals(false, needsWordLinks(segment, english, "de"))
        assertEquals(true, needsWordLinks(segment.copy(translatedText = "Con mèo ăn cá"), english, "vi"))
        val reference = segment.copy(translatedText = "Con mèo ăn cá", sentenceReference = true)
        assertEquals(false, needsWordLinks(reference, english, "vi"))
        val french = LanguageAwareTokenizer.tokenize("Le chat mange du poisson", "fr")
        assertEquals(
            false,
            needsWordLinks(segment.copy(originalText = "Le chat mange du poisson", translatedText = "Con mèo ăn cá"), french, "vi"),
        )
    }

    @Test
    fun theAiAnswersLinkEveryRowOfASplitSentence() {
        val rows = SentenceRowTranslations()
        rows.remember("Có những xu hướng trong thực phẩm cũng như có", listOf("Có những xu hướng", "trong thực phẩm cũng như có"))
        val key =
            listOf(
                "en",
                "vi",
                "food",
                "There are trends in food much as there are",
                "Có những xu hướng trong thực phẩm cũng như có",
            ).joinToString("\u0000")

        rows.linkMeaning(key, "thực phẩm")

        assertEquals(listOf("thực phẩm"), WordLinkStore.links("trong thực phẩm cũng như có")!!.phrasesFor("food"))
        assertEquals(listOf("thực phẩm"), WordLinkStore.links("Có những xu hướng")!!.phrasesFor("food"))
    }

    @Test
    fun hiddenWordTypesSurviveStoringAndIgnoreUnknownNames() {
        val hidden = setOf(PartOfSpeech.PARTICLE, PartOfSpeech.UNALIGNED)

        assertEquals("PARTICLE,UNALIGNED", hiddenWordTypesValue(hidden))
        assertEquals(hidden, storedHiddenWordTypes("UNALIGNED, PARTICLE,OTHER,nonsense"))
        assertEquals(emptySet<PartOfSpeech>(), storedHiddenWordTypes(null))
    }
}
