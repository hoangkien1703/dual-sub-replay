package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCaptionWordTimesTest {
    /** An auto-generated cue whose words YouTube timed one by one. */
    private fun autoCue(
        vararg words: Pair<String, Long>,
        endMs: Long,
    ): RawCaptionCue {
        val timed =
            words.mapIndexed { index, (text, start) ->
                SubtitleWord(text, start, words.getOrNull(index + 1)?.second ?: endMs)
            }
        return RawCaptionCue(timed.first().startMs, endMs, timed.joinToString(" ") { it.text }, timed)
    }

    @Test
    fun aCreatorLineTakesTheSpokenStartsOfASpeakerWhoSlowsDown() {
        val manual = listOf(RawCaptionCue(1_000, 5_000, "So, I went to the store."))
        // "went" is drawn out: the letter-count estimate would move on long before "to" is said.
        val auto =
            listOf(autoCue("so" to 1_200, "i" to 1_400, "went" to 1_500, "to" to 3_200, "the" to 3_300, "store" to 3_400, endMs = 4_000))

        val words = borrowWordTimes(manual, auto).single().words

        assertEquals(listOf("So,", "I", "went", "to", "the", "store."), words.map { it.text })
        assertEquals(listOf(1_200L, 1_400L, 1_500L, 3_200L, 3_300L, 3_400L), words.map { it.startMs })
        assertEquals(5_000L, words.last().endMs)
        val estimate = estimateWordTimings("So, I went to the store.", 1_000, 5_000)
        assertTrue("the estimate starts \"to\" far too early", estimate[3].startMs < 2_800)
    }

    @Test
    fun japaneseMatchesLetterByLetterAcrossDifferentWordSplitsAndKana() {
        val text = "今日はとてもアツいですね"
        val manual = listOf(RawCaptionCue(10_000, 14_000, text))
        // The auto track splits words its own way and writes the katakana in hiragana.
        val auto = listOf(autoCue("今日" to 10_100, "はとても" to 10_400, "あつい" to 12_600, "ですね" to 13_000, endMs = 13_600))

        val words = borrowWordTimes(manual, auto).single().words

        assertEquals(timingTokens(text), words.map { it.text })
        assertEquals(10_100L, words.first().startMs)
        val hot = words.first { it.text.contains("ア") || it.text.contains("ツ") }
        assertTrue("the slow part keeps its late start: ${hot.startMs}", hot.startMs in 12_600L..12_900L)
        assertMonotonicInside(words, 10_000, 14_000)
    }

    @Test
    fun aLineThatMatchesTooLittleKeepsTheEstimate() {
        val manual = listOf(RawCaptionCue(1_000, 4_000, "Completely different words here"))
        val auto = listOf(autoCue("nothing" to 1_100, "alike" to 1_800, endMs = 3_000))

        assertTrue(borrowWordTimes(manual, auto).single().words.isEmpty())
    }

    @Test
    fun phraseOnlyAutoCaptionsLendNothing() {
        val manual = listOf(RawCaptionCue(1_000, 4_000, "We went home"))
        // YouTube sent this line as one phrase: the parser gives it no words.
        val auto = listOf(RawCaptionCue(1_000, 4_000, "we went home"))

        assertEquals(manual, borrowWordTimes(manual, auto))
    }

    @Test
    fun wordsSpokenBeforeTheLineAppearsStartWithTheLine() {
        val manual = listOf(RawCaptionCue(2_000, 4_000, "right now please"))
        val auto = listOf(autoCue("right" to 1_500, "now" to 1_700, "please" to 2_500, endMs = 3_000))

        val words = borrowWordTimes(manual, auto).single().words

        assertEquals(2_000L, words[0].startMs)
        assertEquals(2_040L, words[1].startMs)
        assertEquals(2_500L, words[2].startMs)
        assertMonotonicInside(words, 2_000, 4_000)
    }

    @Test
    fun everyLineOfALongVideoFindsTheSameWordsAsOnItsOwn() {
        val spoken = List(400) { line -> listOf("word", "number", "say${'a' + line % 26}${'a' + line / 26}") }
        val manual = spoken.mapIndexed { line, words -> RawCaptionCue(line * 3_000L, line * 3_000L + 3_000L, words.joinToString(" ")) }
        val auto =
            spoken.mapIndexed { line, words ->
                val at = line * 3_000L
                // The words' letters run past the next word's start, so the heard letters are not in time order.
                val timed = words.mapIndexed { index, word -> SubtitleWord(word, at + 300L * index, at + 300L * index + 2_000L) }
                RawCaptionCue(at, at + 3_000L, words.joinToString(" "), timed)
            }

        val together = borrowWordTimes(manual, auto)

        manual.forEachIndexed { line, cue ->
            // Only the lines right around it can lend words: 2.5 s to each side.
            val near = auto.subList(maxOf(0, line - 3), minOf(auto.size, line + 4))
            assertEquals("line $line", borrowWordTimes(listOf(cue), near).single(), together[line])
            assertEquals("line $line", 3, together[line].words.size)
        }
    }

    @Test
    fun theMergerKeepsTheBorrowedTimes() {
        val manual = listOf(RawCaptionCue(1_000, 5_000, "So, I went to the store."))
        val auto =
            listOf(autoCue("so" to 1_200, "i" to 1_400, "went" to 1_500, "to" to 3_200, "the" to 3_300, "store" to 3_400, endMs = 4_000))

        val segment = SubtitleMerger.merge(borrowWordTimes(manual, auto)).single()

        assertEquals(listOf(1_200L, 1_400L, 1_500L, 3_200L, 3_300L, 3_400L), segment.words.map { it.startMs })
    }

    @Test
    fun onlyACreatorTrackWithAnAutoTwinInItsLanguageAsksForIt() {
        val languages =
            listOf(
                CaptionLanguage("ja", "Japanese", ".ja"),
                CaptionLanguage("en", "English (auto-generated)", "a.en", generated = true),
                CaptionLanguage("ja", "Japanese (auto-generated)", "a.ja", generated = true),
            )
        val creator = CaptionTrackResult("ja", false, listOf(RawCaptionCue(0, 1_000, "はい")), languages, ".ja")

        assertEquals("a.ja", companionAutoTrackId(creator))
        assertNull(companionAutoTrackId(creator.copy(isGenerated = true, trackId = "a.ja")))
        assertNull(companionAutoTrackId(creator.copy(availableLanguages = languages.take(2))))
        assertNull(companionAutoTrackId(creator.copy(trackId = AI_SUBTITLE_TRACK_ID)))
        assertNull(companionAutoTrackId(creator.copy(lyrics = true)))
        val timed = RawCaptionCue(0, 1_000, "はい", listOf(SubtitleWord("はい", 0, 1_000)))
        assertNull(companionAutoTrackId(creator.copy(cues = listOf(timed))))
    }

    private class FakeProvider(
        val tracks: Map<String?, CaptionTrackResult>,
        val autoDelayMs: Long = 0,
    ) : CaptionProvider {
        val asked = mutableListOf<String?>()

        override suspend fun fetch(
            videoId: String,
            preferredLanguages: List<String>,
            learningLanguage: String?,
            preferredTrack: String?,
        ): CaptionTrackResult {
            asked += preferredTrack
            if (preferredTrack != null) delay(autoDelayMs)
            return checkNotNull(tracks[preferredTrack])
        }
    }

    private val languages =
        listOf(CaptionLanguage("en", "English", ".en"), CaptionLanguage("en", "English (auto-generated)", "a.en", generated = true))
    private val creator = CaptionTrackResult("en", false, listOf(RawCaptionCue(1_000, 5_000, "So, I went to the store.")), languages, ".en")
    private val autoTrack =
        CaptionTrackResult(
            "en",
            true,
            listOf(autoCue("so" to 1_200, "i" to 1_400, "went" to 1_500, "to" to 3_200, "the" to 3_300, "store" to 3_400, endMs = 4_000)),
            languages,
            "a.en",
        )

    @Test
    fun theProviderLoadsTheAutoTwinAndLendsItsTimes() =
        runTest {
            val fake = FakeProvider(mapOf(null to creator, "a.en" to autoTrack))

            val track = AutoCaptionWordTimes(fake, enabled = { true }).fetch("video", emptyList(), null, null)

            assertEquals(listOf(null, "a.en"), fake.asked)
            assertEquals(".en", track.trackId)
            assertEquals(
                1_200L,
                track.cues
                    .single()
                    .words
                    .first()
                    .startMs,
            )
        }

    @Test
    fun aSlowAutoTwinNeverHoldsTheLinesBack() =
        runTest {
            val fake = FakeProvider(mapOf(null to creator, "a.en" to autoTrack), autoDelayMs = 60_000)

            val track = AutoCaptionWordTimes(fake, enabled = { true }).fetch("video", emptyList(), null, null)

            assertEquals(creator, track)
            assertTrue(testScheduler.currentTime <= AUTO_WORD_TIMES_TIMEOUT_MS)
        }

    @Test
    fun theRemoteSwitchOrAnAutoTrackSkipsTheSecondRequest() =
        runTest {
            val off = FakeProvider(mapOf(null to creator, "a.en" to autoTrack))
            assertEquals(creator, AutoCaptionWordTimes(off, enabled = { false }).fetch("video", emptyList(), null, null))
            assertEquals(listOf<String?>(null), off.asked)

            val generated = FakeProvider(mapOf(null to autoTrack))
            assertEquals(autoTrack, AutoCaptionWordTimes(generated, enabled = { true }).fetch("video", emptyList(), null, null))
            assertEquals(listOf<String?>(null), generated.asked)
        }

    private fun assertMonotonicInside(
        words: List<SubtitleWord>,
        startMs: Long,
        endMs: Long,
    ) {
        words.zipWithNext().forEach { (a, b) -> assertTrue("$a then $b", b.startMs > a.startMs && a.endMs == b.startMs) }
        assertTrue(words.first().startMs >= startMs && words.last().endMs <= endMs)
    }
}
