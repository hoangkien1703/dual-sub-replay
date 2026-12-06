package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Verifies offline streaming key-word extraction: frequency + level ranking, known-word filtering, bounded memory, and CJK support. */
class VideoKeyWordsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun ranksByFrequencyAndLearnerLevelAndExcludesFunctionAndKnownWords() =
        runBlocking {
            val segments =
                listOf(
                    SubtitleSegment(1, 0, 4_000, "The fermentation process transforms cabbage into kimchi."),
                    SubtitleSegment(2, 4_000, 8_000, "Fermentation takes time, and fermentation creates rich flavor."),
                    SubtitleSegment(3, 8_000, 12_000, "Traditional kimchi uses cabbage and garlic every day."),
                    SubtitleSegment(4, 12_000, 16_000, "Every day we check the kimchi jar carefully."),
                )
            val store = SubtitleStore.create(tempFolder.newFolder(), segments)
            try {
                val levels =
                    mapOf(
                        "fermentation" to LearnerWordLevel("C1", 5),
                        "kimchi" to LearnerWordLevel("B2", 4),
                        "cabbage" to LearnerWordLevel("B1", 3),
                        "day" to LearnerWordLevel("A1", 1),
                    )
                val result =
                    extractVideoKeyWords(
                        store = store,
                        languageCode = "en",
                        knownWords = setOf("cabbage"),
                        limit = 10,
                        levelOf = { token, _ -> levels[token.text.lowercase()] },
                    )
                val keys = result.map { it.key }
                assertFalse("known word should be excluded", "cabbage" in keys)
                assertFalse("stop/function words should be excluded", "the" in keys || "and" in keys || "into" in keys)
                assertEquals("fermentation", result.first().key)
                assertEquals(3, result.first().count)
                assertEquals("C1", result.first().level)
                assertEquals(0L, result.first().sampleSegment.startMs)
                assertTrue("kimchi should rank above day", keys.indexOf("kimchi") < keys.indexOf("day"))
            } finally {
                store.close()
            }
        }

    @Test
    fun groupsInflectedFormsByDictionaryBaseFormAndIgnoresStarPlaceholder() {
        val seg1 = SubtitleSegment(1, 1_000, 3_000, "Wir gingen nach Hause.")
        val seg2 = SubtitleSegment(2, 4_000, 6_000, "Sie geht schnell.")
        val seg3 = SubtitleSegment(3, 7_000, 9_000, "Unbekanntes Wort.")
        val tokensByLine =
            mapOf(
                seg1.originalText to
                    listOf(
                        AnalyzedToken("Wir", 0, 3, PartOfSpeech.PRONOUN, baseForm = "wir"),
                        AnalyzedToken("gingen", 4, 10, PartOfSpeech.VERB, baseForm = "gehen"),
                        AnalyzedToken("Hause", 16, 21, PartOfSpeech.NOUN, baseForm = "Haus"),
                    ),
                seg2.originalText to
                    listOf(
                        AnalyzedToken("geht", 4, 8, PartOfSpeech.VERB, baseForm = "gehen"),
                        AnalyzedToken("schnell", 9, 16, PartOfSpeech.ADVERB, baseForm = "schnell"),
                    ),
                seg3.originalText to
                    listOf(
                        // German analyzer marks unknown lemmas with "*"; extractor must keep the surface word.
                        AnalyzedToken("Unbekanntes", 0, 11, PartOfSpeech.ADJECTIVE, baseForm = "*"),
                    ),
            )
        val accumulator =
            KeyWordsAccumulator(
                languageCode = "de",
                tokenize = { text, _ -> tokensByLine[text].orEmpty() },
                levelOf = { _, _ -> null },
            )
        accumulator.addBatch(listOf(seg1, seg2, seg3))
        val top = accumulator.top(10)
        val gehen = top.first { it.key == "gehen" }
        assertEquals("gehen", gehen.word)
        assertEquals(2, gehen.count)
        assertEquals(1_000L, gehen.sampleSegment.startMs)
        assertTrue(top.any { it.key == "unbekanntes" && it.word == "Unbekanntes" })
    }

    @Test
    fun supportsJapaneseAndChineseSingleCharacterContentWords() =
        runBlocking {
            val segments =
                listOf(
                    SubtitleSegment(1, 0, 2_000, "猫が好きです。猫は可愛い。"),
                    SubtitleSegment(2, 2_000, 4_000, "山を見ます。"),
                )
            val store = SubtitleStore.create(tempFolder.newFolder(), segments)
            try {
                val result =
                    extractVideoKeyWords(
                        store = store,
                        languageCode = "ja",
                        limit = 10,
                        tokenize = { text, _ ->
                            if (text.contains("猫")) {
                                listOf(
                                    AnalyzedToken("猫", 0, 1, PartOfSpeech.NOUN, baseForm = "猫"),
                                    AnalyzedToken("が", 1, 2, PartOfSpeech.PARTICLE, baseForm = "が"),
                                    AnalyzedToken("猫", 7, 8, PartOfSpeech.NOUN, baseForm = "猫"),
                                )
                            } else {
                                listOf(AnalyzedToken("山", 0, 1, PartOfSpeech.NOUN, baseForm = "山"))
                            }
                        },
                        levelOf = { _, _ -> null },
                    )
                assertEquals(listOf("猫", "山"), result.map { it.word })
                assertEquals(2, result.first().count)
            } finally {
                store.close()
            }
        }

    @Test
    fun streamsLargeTranscriptAcrossMultipleBatchesWithBoundedOutput() =
        runBlocking {
            // 1,200 rows spans 5 batches (KEY_WORD_SCAN_ROWS = 250).
            val segments =
                List(1_200) { index ->
                    val text =
                        when {
                            index % 10 == 0 -> "photosynthesis drives chloroplast energy production $index"
                            index % 15 == 0 -> "chloroplast membranes absorb sunlight $index"
                            else -> "item${index}alpha item${index}beta"
                        }
                    SubtitleSegment(index.toLong(), index * 3_000L, index * 3_000L + 2_500L, text)
                }
            val store = SubtitleStore.create(tempFolder.newFolder(), segments)
            try {
                val result =
                    extractVideoKeyWords(
                        store = store,
                        languageCode = "en",
                        limit = 15,
                        levelOf = { _, _ -> null },
                    )
                assertEquals(15, result.size)
                // index % 10 == 0 gives 120 rows; index % 15 == 0 without % 10 == 0 gives 40 more rows = 160 total.
                assertEquals("chloroplast", result[0].key)
                assertEquals(160, result[0].count)
                assertTrue(result.take(5).any { it.key == "photosynthesis" && it.count == 120 })
            } finally {
                store.close()
            }
        }

    @Test
    fun accumulatorRespectsMaxTrackedCap() {
        val accumulator =
            KeyWordsAccumulator(
                languageCode = "en",
                tokenize = { text, _ ->
                    text.split(" ").mapIndexed { i, word -> AnalyzedToken(word, i, i + word.length, PartOfSpeech.NOUN) }
                },
                levelOf = { _, _ -> null },
                maxTracked = 3,
            )
        accumulator.addBatch(
            listOf(
                SubtitleSegment(1, 0, 1_000, "alpha beta gamma delta epsilon"),
                SubtitleSegment(2, 1_000, 2_000, "beta delta"),
            ),
        )
        val top = accumulator.top(10)
        assertEquals(3, top.size)
        assertEquals("beta", top.first().key)
        assertEquals(2, top.first().count)
        assertFalse(top.any { it.key == "delta" || it.key == "epsilon" })
    }
}
