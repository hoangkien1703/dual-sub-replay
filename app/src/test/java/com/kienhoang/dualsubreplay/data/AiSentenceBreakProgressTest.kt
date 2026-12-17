package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.ui.CaptionFormat
import com.kienhoang.dualsubreplay.ui.captionDisplaySegments
import com.kienhoang.dualsubreplay.ui.prepareCaptionDisplayStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiSentenceBreakProgressTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun responseFor(text: String) =
        org.json
            .JSONObject()
            .put(
                "sentences",
                org.json.JSONArray().put(
                    org.json
                        .JSONObject()
                        .put("id", 1)
                        .put("rows", org.json.JSONArray().put(text)),
                ),
            ).toString()

    private fun words(count: Int) = List(count) { "word" }.joinToString(" ")

    @Test
    fun anAlreadyPunctuatedOutroSurvivesReloadButASparseEchoDoesNot() =
        runBlocking {
            val sparse = words(250) + "."
            val outro = "Thanks for watching."
            val cues = listOf(RawCaptionCue(0, 90_000, sparse), RawCaptionCue(90_000, 92_000, outro))
            assertTrue(needsAiSentenceBreaks("en", true, cues))
            val rows = mutableListOf<String?>(null, null)
            assertEquals(
                1,
                punctuateTrack(cues, rows, "English", ask = {
                    _,
                    request,
                    ->
                    responseFor(org.json.JSONObject(request).getString("transcript"))
                }),
            )
            val cache = AiSentenceBreakCache(folder.newFolder())
            val key = cache.keyFor("en", cues)
            cache.write(key, rows)
            val reloaded = cache.readForTrack(key, cues)!!.toMutableList()
            assertEquals(listOf(null, outro), reloaded)
            cache.write(key, listOf(null, outro.removeSuffix(".")))
            assertEquals(listOf(null, null), cache.readForTrack(key, cues))
            var calls = 0
            punctuateTrack(cues, reloaded, "English", ask = { _, _ ->
                calls++
                null
            })
            assertEquals(1, calls)
        }

    private fun mergeVerified(
        lines: List<String>,
        duration: Long,
    ): List<SubtitleSegment> {
        val cues = lines.mapIndexed { i, text -> RawCaptionCue(i * duration, (i + 1) * duration, text, aiPunctuated = true) }
        return SubtitleMerger.merge(cues, enhancedNaturalFlow = true)
    }

    @Test
    fun aDistantPeriodCannotJoinAnEntireMonologue() {
        val lines = List(19) { words(10) } + (words(10) + ".")
        val segments = mergeVerified(lines, 3_000L)
        assertTrue(segments.all { it.originalText.length <= 260 })
        assertEquals(200, segments.sumOf { it.words.size })
    }

    @Test
    fun slowSpeechStopsAtEighteenSeconds() {
        val segments = mergeVerified(List(6) { "one two" } + "three.", 3_000L)
        assertEquals(listOf(18_000L, 21_000L), segments.map { it.endMs })
    }

    @Test
    fun interiorBreaksResetTheSentenceLimitsButKeepTheSegmentBounded() {
        val lines = List(11) { "we go now. Then we walk" } + "home."
        val segments = mergeVerified(lines, 3_000L)
        assertEquals(listOf(60, 7), segments.map { it.words.size })
    }

    @Test
    fun anEchoOrCommaOnlyReplyLeavesTheChunkRetryable() =
        runBlocking {
            val text = words(25)
            val cues = listOf(RawCaptionCue(0, 5_000, text))
            val rows = mutableListOf<String?>(null)
            for (reply in listOf(text, text.replaceFirst("word", "Word,"))) {
                val count =
                    punctuateTrack(cues, rows, "English", ask = { _, _ ->
                        responseFor(reply)
                    }) { error("A reply without a new sentence end must not be saved") }
                assertEquals(0, count)
                assertEquals(listOf<String?>(null), rows)
            }
            val fixed = "$text."
            val response = responseFor(fixed)
            val done = punctuateTrack(cues, rows, "English", ask = { _, _ -> response })
            assertEquals(1, done)
            assertEquals(listOf(fixed), rows)
        }

    @Test
    fun retryPersistsOnlyVerifiedReplacementsAndKeepsPreviouslyAcceptedParts() =
        runBlocking {
            val cache = AiSentenceBreakCache(folder.newFolder())
            val cues =
                List(4) { i ->
                    val text = List(AI_SENTENCE_BREAK_CHUNK_WORDS) { "word$i" }.joinToString(" ")
                    RawCaptionCue(10000L * i, 10000L * i + 9000, text)
                }
            val key = cache.keyFor("en", cues)
            val previous = cues.map { it.text + "?" }
            cache.write(key, previous)
            val rows = MutableList<String?>(4) { null }
            val fixed = cues.first().text + "."
            var calls = 0
            val count =
                punctuateTrack(
                    cues,
                    rows,
                    "English",
                    ask = { _, _ -> if (calls++ == 0) """{"sentences":[{"id":1,"rows":["$fixed"]}]}""" else null },
                    onPart = { cache.write(key, preserveVerifiedBreaks(rows, previous)) },
                )
            assertEquals(4, calls)
            assertEquals(1, count)
            assertEquals(listOf(cues.first().text + ".") + previous.drop(1), cache.readForTrack(key, cues))
            assertEquals(listOf(null, null, null), rows.drop(1))
        }

    @Test
    fun theFirstReloadKeepsItsProgressEvenIfAllLaterRequestsFail() =
        runBlocking {
            val text = words(AI_SENTENCE_BREAK_CHUNK_WORDS)
            val cues = List(7) { RawCaptionCue(it * 5_000L, (it + 1) * 5_000L, text) }
            val rows = MutableList<String?>(cues.size) { null }
            val cache = AiSentenceBreakCache(folder.newFolder())
            val key = cache.keyFor("en", cues)
            val reply = responseFor("$text.")
            var calls = 0
            val done =
                punctuateTrack(cues, rows, "English", ask = { _, _ -> if (++calls <= 3) reply else null }) { answered ->
                    cache.write(key, rows)
                    if (answered == 1) assertEquals(rows, cache.read(key, cues.size))
                }
            assertEquals(3, done)
            assertEquals(6, calls)
            assertEquals(rows, cache.read(key, cues.size))
        }

    @Test
    fun onlyVerifiedContinuousSpeechWithAnEndCanCrossTheUsualLimits() {
        val first = words(20)
        val last = words(8)
        val raw = listOf(RawCaptionCue(0, 6_000, first), RawCaptionCue(6_000, 9_000, last))
        val fixed = listOf(first, "$last.")
        val verified = applyAiSentenceBreaks(raw, fixed)

        fun count(
            cues: List<RawCaptionCue>,
            natural: Boolean = true,
        ) = captionDisplaySegments(SubtitleMerger.merge(cues, natural), CaptionFormat.WHOLE_SENTENCE, natural).size

        assertEquals(1, count(verified))
        assertEquals(2, count(raw.mapIndexed { i, cue -> cue.copy(text = fixed[i]) }))
        assertEquals(2, count(verified, natural = false))
        assertEquals(2, count(listOf(verified.first(), verified.last().copy(startMs = 7_201))))
        assertEquals(2, count(applyAiSentenceBreaks(raw, listOf(null, "$last."))))
        assertEquals(2, count(applyAiSentenceBreaks(raw, listOf(first, last))))
        assertEquals(2, count(applyAiSentenceBreaks(raw, listOf("$first.", "$last."))))
    }

    @Test
    fun longSentencesKeepTheirTimedWordsAndShortRowsShareTheTranslation() =
        runBlocking {
            val lines =
                listOf(
                    "We left. We could, could walk all the way back to the station",
                    "but the next train would leave before we reached the platform. We waited.",
                    "It arrived.",
                )
            var clock = 0L
            val cues =
                lines.map { line ->
                    val start = clock
                    val timed =
                        line.split(" ").map { token ->
                            val at = clock
                            clock += 300L + token.length * 55L
                            SubtitleWord(wordCore(token), at, clock)
                        }
                    RawCaptionCue(start, clock, timed.joinToString(" ") { it.text }, timed)
                }
            val aligned = punctuatedRows(cues.map { it.text }, lines)!!
            val merged = SubtitleMerger.merge(applyAiSentenceBreaks(cues, aligned), enhancedNaturalFlow = true)
            val expected = lines.joinToString(" ").split(". ").map { it.removeSuffix(".") + "." }
            val anchors = cues.flatMap { it.words }.map { it.startMs to it.endMs }
            val directory = folder.newFolder()
            SubtitleStore.create(directory, merged).use { source ->
                for (format in CaptionFormat.entries) {
                    prepareCaptionDisplayStore(source, directory, format, natural = true, batchSize = 1).use { store ->
                        val rows = store.read(0 until store.size)
                        assertEquals(anchors, rows.flatMap { it.words }.map { it.startMs to it.endMs })
                        if (format == CaptionFormat.WHOLE_SENTENCE) {
                            assertEquals(expected, rows.map { it.originalText })
                        } else {
                            assertTrue(rows.size > expected.size)
                            assertEquals(
                                expected,
                                rows.filter { (it.sentence?.index ?: 0) == 0 }.map { it.sentence?.text ?: it.originalText },
                            )
                        }
                    }
                }
            }
        }
}
