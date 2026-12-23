package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** The packed part-of-speech models tag like Apache OpenNLP's own files, which are on the test classpath. */
class PosModelTest {
    @Test
    fun englishTagsAreTheOriginals() = compare("en", "opennlp-en-ud-ewt-pos-1.3-2.5.4.bin", words("en-levels.txt"))

    @Test
    fun spanishTagsAreTheOriginals() = compare("es", "opennlp-es-ud-gsd-pos-1.3-2.5.4.bin", words("es-words.txt") + words("es-verbs.txt"))

    @Test
    fun germanTagsAreTheOriginals() = compare("de", "opennlp-de-ud-gsd-pos-1.3-2.5.4.bin", words("de-words.txt") + words("de-verbs.txt"))

    @Test
    fun anUnknownWordStillGetsATag() {
        val tagger = LearnerData.open("en-pos.zip").use(OpenNlpPosTagger::load)
        assertEquals(1, tagger.tag(listOf("ẞ😀")).size)
        assertTrue(tagger.tag(emptyList()).isEmpty())
    }

    private fun words(file: String): List<String> =
        LearnerData.open(file).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { !it.startsWith("#") }.flatMap { WORD.findAll(it).map(MatchResult::value) }.toList()
        }

    /**
     * Made-up sentences of 12 words from the word lists, far odder than real ones, so close calls are common.
     * Rounding a weight to 1/2,048 may only ever decide between two tags the original finds equally likely.
     */
    private fun compare(
        language: String,
        original: String,
        words: List<String>,
    ) {
        val packed = LearnerData.open("$language-pos.zip").use(OpenNlpPosTagger::load)
        val model = OriginalModel(original)
        val shuffled = words.shuffled(kotlin.random.Random(SEED)).take(WORDS)
        var different = 0
        shuffled.chunked(SENTENCE).forEach { chunk ->
            val tokens = chunk + "."
            val tags = packed.tag(tokens)
            for (index in tokens.indices) {
                val scores = model.scores(OpenNlpPosTagger.features(tokens, index, tags))
                val best = scores.maxBy { it.value }
                if (best.key == tags[index]) continue
                different++
                assertEquals("$tokens at $index", best.value, scores.getValue(tags[index]), ROUNDING)
            }
        }
        assertTrue("$different of ${shuffled.size} tags differ", different <= shuffled.size / RARE)
    }

    /** OpenNLP's binary GIS format, read as OpenNLP does. */
    private class OriginalModel(
        resource: String,
    ) {
        private val outcomes: List<String>
        private val weights = HashMap<String, List<Pair<Int, Double>>>()

        init {
            val zip = ZipInputStream(checkNotNull(PosModelTest::class.java.classLoader!!.getResourceAsStream(resource)).buffered())
            while ((zip.nextEntry ?: throw IOException("No pos.model")).name != "pos.model") Unit
            val data = DataInputStream(zip.buffered())
            assertEquals("GIS", data.readUTF())
            data.readInt()
            data.readDouble()
            outcomes = List(data.readInt()) { data.readUTF() }
            val patterns =
                List(data.readInt()) {
                    data
                        .readUTF()
                        .trim()
                        .split(' ')
                        .map(String::toInt)
                }
            val names = ArrayDeque(List(data.readInt()) { data.readUTF() })
            for (pattern in patterns) {
                repeat(pattern[0]) { weights[names.removeFirst()] = pattern.drop(1).map { it to data.readDouble() } }
            }
        }

        fun scores(features: List<String>): Map<String, Double> {
            val sums = DoubleArray(outcomes.size)
            for (feature in features) weights[feature]?.forEach { (outcome, weight) -> sums[outcome] += weight }
            return outcomes.withIndex().associate { (i, outcome) -> outcome to sums[i] }
        }
    }

    private companion object {
        val WORD = Regex("[\\p{L}'’-]+")
        const val SEED = 20_261_223
        const val WORDS = 30_000
        const val SENTENCE = 12
        const val ROUNDING = 0.02
        const val RARE = 1_000
    }
}
