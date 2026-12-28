package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMergerTest {
    @Test fun sentenceCaseDoesNotReplaceTimingsWhenTheFirstWordRepeats() {
        val words =
            listOf(
                SubtitleWord("we", 0, 210),
                SubtitleWord("agree", 220, 1150),
                SubtitleWord("we", 1300, 1410),
                SubtitleWord("can.", 1460, 1900),
            )
        val cue = RawCaptionCue(0, 2000, "we agree we can.", words)
        val row = SubtitleMerger.merge(listOf(cue), enhancedNaturalFlow = true).single()
        assertEquals("We agree we can.", row.originalText)
        assertEquals(words, row.words)
    }

    @Test fun mergesShortCuesUntilSentenceBoundary() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(0, 1_000, "This is"),
                RawCaptionCue(1_000, 2_000, "a complete sentence."),
                RawCaptionCue(2_100, 3_000, "Next one"),
            ),
        )

        assertEquals(2, merged.size)
        assertEquals("This is a complete sentence.", merged[0].originalText)
        assertEquals(0, merged[0].startMs)
        assertEquals(2_000, merged[0].endMs)
    }

    @Test fun startsNewParagraphAfterLongGap() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(0, 500, "Hello"),
                RawCaptionCue(3_000, 4_000, "again"),
            ),
        )
        assertEquals(listOf("Hello", "again"), merged.map { it.originalText })
    }

    @Test fun doesNotInsertSpacesInsideJapaneseText() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(0, 500, "今日は"),
                RawCaptionCue(500, 1_000, "いい天気です。"),
            ),
        )
        assertEquals("今日はいい天気です。", merged.single().originalText)
    }

    @Test fun keepsReplayParagraphsShortEnoughForTheDrawer() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(0, 2_000, "First phrase"),
                RawCaptionCue(2_000, 4_000, "continues here"),
                RawCaptionCue(4_000, 6_000, "with more detail"),
                RawCaptionCue(6_000, 8_000, "Next replay phrase"),
            ),
        )

        assertEquals(2, merged.size)
        assertEquals("Next replay phrase", merged[1].originalText)
    }

    @Test fun preservesPreciseTimingsAfterSilentLeadIn() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(
                    startMs = 0,
                    endMs = 1_000,
                    text = "Hello world",
                    words = listOf(
                        SubtitleWord("Hello", 250, 600),
                        SubtitleWord("world", 600, 1_000),
                    ),
                ),
            ),
        ).single()

        assertEquals(listOf(250L, 600L), merged.words.map { it.startMs })
    }

    @Test fun malformedAutoCaptionWordsFallBackToStableEstimatedKaraoke() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(
                    startMs = 0,
                    endMs = 2_000,
                    text = "changes being applied on web",
                    words = listOf(
                        SubtitleWord("stale overlapping text", 0, 300),
                        SubtitleWord("changes", 300, 700),
                        SubtitleWord("being", 700, 1_000),
                        SubtitleWord("applied", 1_000, 1_400),
                        SubtitleWord("on web", 1_400, 2_000),
                    ),
                ),
            ),
        ).single()

        assertEquals(
            listOf("changes", "being", "applied", "on", "web"),
            merged.words.map { it.text },
        )
        assertEquals(0L, merged.words.first().startMs)
        assertEquals(2_000L, merged.words.last().endMs)
    }

    @Test fun keepsRealTimingWhenNeighborCueNeedsEstimatedWords() {
        val merged = SubtitleMerger.merge(
            listOf(
                RawCaptionCue(
                    startMs = 0,
                    endMs = 1_000,
                    text = "Hello",
                    words = listOf(SubtitleWord("Hello", 250, 1_000)),
                ),
                RawCaptionCue(1_000, 2_000, "world"),
            ),
        ).single()

        assertEquals(listOf("Hello", "world"), merged.words.map { it.text })
        assertEquals(250L, merged.words.first().startMs)
        assertEquals(1_000L, merged.words[1].startMs)
        assertEquals(2_000L, merged.words.last().endMs)
    }

    @Test fun splitsLongSegmentsIntoShorterChunksAtSentenceBoundaries() {
        val long = "The quick brown fox jumps over the lazy dog. Then it rests under a tree."
        val segments = listOf(SubtitleSegment(1, 0, 4_000, long))

        val split = SubtitleMerger.splitLongSegments(segments)

        assertTrue(split.size >= 2)
        assertTrue(split.all { it.originalText.length <= SPLIT_SENTENCE_MAX_CHARACTERS })
        // Sentence-final punctuation ends a chunk instead of dangling mid-chunk.
        assertTrue(split.first().originalText.endsWith("."))
        assertEquals(long, split.joinToString(" ") { it.originalText })
    }

    @Test fun keepsShortSegmentsUnchangedWhenSplitting() {
        val segments = listOf(
            SubtitleSegment(1, 0, 1_000, "Hello world"),
            SubtitleSegment(2, 1_000, 2_000, "Another short line"),
        )

        val split = SubtitleMerger.splitLongSegments(segments)

        // Content, timing, and order survive untouched; only ids are renumbered.
        assertEquals(segments.map { Triple(it.originalText, it.startMs, it.endMs) }, split.map { Triple(it.originalText, it.startMs, it.endMs) })
        assertEquals(listOf(0L, 1L), split.map { it.id })
    }

    @Test fun splitSegmentIdsNeverCollideOnRealisticTimelines() {
        // Regression: chunk ids derived as parent * 1000 + index collided with
        // the original id of an unsplit far-later segment, crashing the
        // transcript list ("Key was already used") on real videos.
        val segments = mutableListOf<SubtitleSegment>()
        segments += SubtitleSegment(0, 0, 1_000, "short")
        segments += SubtitleSegment(1, 1_000, 2_000, "short again")
        segments += SubtitleSegment(
            2,
            2_000,
            4_000,
            "A long opening sentence that certainly needs splitting here. And more.",
        )
        for (id in 3..2_001) {
            segments += SubtitleSegment(id.toLong(), id * 1_000L, id * 1_000L + 500, "filler $id")
        }

        val split = SubtitleMerger.splitLongSegments(segments)

        assertTrue(split.size > segments.size)
        assertEquals(split.size, split.map { it.id }.distinct().size)
        assertEquals(split.indices.map { it.toLong() }, split.map { it.id })
    }

    @Test fun dividesTimeProportionallyAcrossSplitChunks() {
        val segments = listOf(
            SubtitleSegment(1, 1_000, 5_000, "First half of a very long sentence right here. Second half follows."),
        )

        val split = SubtitleMerger.splitLongSegments(segments)

        assertEquals(1_000L, split.first().startMs)
        assertEquals(5_000L, split.last().endMs)
        assertTrue(split.zipWithNext().all { (left, right) -> left.endMs <= right.startMs })
    }

    @Test fun splitChunksKeepKaraokeHighlightWords() {
        val words = listOf(
            SubtitleWord("Alpha", 100, 400),
            SubtitleWord("beta", 400, 700),
            SubtitleWord("gamma", 700, 1_000),
            SubtitleWord("delta", 1_000, 1_300),
            SubtitleWord("epsilon", 1_300, 1_600),
        )
        val segment = SubtitleSegment(
            id = 3,
            startMs = 0,
            endMs = 2_000,
            originalText = "Alpha beta gamma delta epsilon continues beyond the limit here now",
            words = words,
        )

        val split = SubtitleMerger.splitLongSegments(segment.let { listOf(it) })

        assertTrue(split.size >= 2)
        val allWords = split.flatMap { it.words }
        // Every timed word survives exactly once so real-time highlighting keeps working.
        assertEquals(words.map { it.text }, allWords.filter { it.text in words.map(SubtitleWord::text) }.map { it.text })
        assertTrue(split.all { chunk -> chunk.words.isNotEmpty() })
    }

    @Test fun splitChunkFallsBackWhenRealTimingsLandOnTheWrongText() {
        val text = "Alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu"
        val segment = SubtitleSegment(
            id = 8,
            startMs = 0,
            endMs = 4_000,
            originalText = text,
            // Deliberately skew the timings so early words are assigned to the
            // later proportional split range, reproducing noisy auto captions.
            words = text.split(" ").mapIndexed { index, word ->
                SubtitleWord(word, 2_600L + index * 80L, 2_670L + index * 80L)
            },
        )

        val split = SubtitleMerger.splitLongSegments(listOf(segment))

        assertTrue(split.size >= 2)
        assertTrue(split.all { chunk ->
            chunk.words.isNotEmpty() && chunk.words.all { word ->
                chunk.originalText.contains(word.text, ignoreCase = true)
            }
        })
    }

    @Test fun wordsThatCannotBeFoundInTheTextStillProduceShortRows() {
        val text = "Traditional models can take three to over three hundred seconds to classify this"
        val segment =
            SubtitleSegment(
                id = 9,
                startMs = 0,
                endMs = 6_000,
                originalText = text,
                words = listOf(SubtitleWord("[Music]", 0, 500), SubtitleWord("Traditional", 500, 900)),
            )

        val split = SubtitleMerger.splitLongSegments(listOf(segment))

        assertTrue(split.size >= 2)
        assertTrue(split.all { it.originalText.length <= SPLIT_SENTENCE_MAX_CHARACTERS })
        assertEquals(text, split.joinToString(" ") { it.originalText })
    }

    @Test fun splitsCjkSentencesWithoutInsertingSpaces() {
        val longCjk = "这是一段特别长的中文句子需要被切成更短的片段方便学习者跟读理解每一个部分的含义并且不会丢失任何原始的时间信息与内容"
        val split = SubtitleMerger.splitLongSegments(
            listOf(SubtitleSegment(9, 0, 6_000, longCjk)),
        )

        assertTrue(split.size >= 2)
        assertTrue(split.all { it.originalText.length <= SPLIT_SENTENCE_MAX_CHARACTERS })
        assertEquals(longCjk.length, split.sumOf { it.originalText.length })
    }

    @Test fun japaneseSentenceEndsWithoutASpaceStartANewSentence() {
        val cue = SubtitleSegment(0, 0, 6_000, "そしてうっかり何々ちゃったって使うことが多いです。これはかなり自然な日本語な")
        val split = SubtitleMerger.splitAtSentenceEnds(listOf(cue))
        assertEquals(listOf("そしてうっかり何々ちゃったって使うことが多いです。", "これはかなり自然な日本語な"), split.map { it.originalText })
        assertTrue(split[0].endMs <= split[1].startMs)
    }

    @Test fun aQuoteClosingAfterTheSentenceMarkStaysTogether() {
        val cue = SubtitleSegment(0, 0, 4_000, "「もうダメだ。」と思いました。")
        assertEquals(listOf("「もうダメだ。」と思いました。"), SubtitleMerger.splitAtSentenceEnds(listOf(cue)).map { it.originalText })
    }

    @Test fun longJapaneseRowsSplitAtCommasIntoShortRows() {
        val text = "皆さんもあると思うんですけど、日本語を話しているときに、すごい間違えたりとか、"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(listOf("皆さんもあると思うんですけど、", "日本語を話しているときに、", "すごい間違えたりとか、"), split)
    }

    @Test fun shortJapaneseClausesShareARow() {
        val text = "でも、やっぱり、日本語を話しているときに、すごい間違えたりとかしますよね。"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(listOf("でも、やっぱり、", "日本語を話しているときに、", "すごい間違えたりとかしますよね。"), split)
        assertEquals(text, split.joinToString(""))
    }

    @Test fun japaneseWithoutCommasCutsWhereAWordStarts() {
        val text = "今日は天気がいいので友達と一緒に公園まで散歩に行こうと思っています"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertTrue(split.size >= 2)
        assertTrue(split.all { it.length <= cjkMaxCharacters(SPLIT_SENTENCE_MAX_CHARACTERS) })
        assertEquals(text, split.joinToString(""))
        // Every row after the first starts with a kanji word, not in the middle of one.
        split.drop(1).forEach { assertEquals(Character.UnicodeScript.HAN, Character.UnicodeScript.of(it.first().code)) }
    }

    @Test fun japaneseRowsStayExactSlicesWhenTheCaptionHasSpaces() {
        val text = "皆さんもあると思うんですけど、 日本語を話しているときに、 すごい間違えたりとか。"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(3, split.size)
        var cursor = 0
        split.forEach { row ->
            val found = text.indexOf(row, cursor)
            assertTrue(row, found >= 0)
            cursor = found + row.length
        }
    }

    @Test fun shortJapaneseRowsAndKoreanKeepTheirOldRules() {
        assertEquals(listOf("すごい間違えたりとか、"), SubtitleMerger.splitSentenceChunks("すごい間違えたりとか、", SPLIT_SENTENCE_MAX_CHARACTERS))
        val korean = "오늘은 날씨가 좋아서 친구와 함께 공원까지 산책하러 가려고 합니다"
        assertEquals(listOf(korean), SubtitleMerger.splitSentenceChunks(korean, SPLIT_SENTENCE_MAX_CHARACTERS))
    }

    @Test fun enhancedNaturalFlowMergesAutoTranscriptsAtPausesAndCapitalizes() {
        val cues = listOf(
            RawCaptionCue(startMs = 0, endMs = 800, text = "i was walking home"),
            RawCaptionCue(startMs = 1_000, endMs = 1_800, text = "and then it rained"),
            RawCaptionCue(startMs = 2_000, endMs = 3_000, text = "so i ran quickly"),
        )

        val merged = SubtitleMerger.merge(cues, enhancedNaturalFlow = true)

        assertTrue("Should have merged into natural sentences, size=${merged.size}", merged.isNotEmpty())
        assertTrue("First word should be capitalized", merged.first().originalText.startsWith("I was"))
    }

    @Test fun formatNaturalTranslationEnsuresPunctuationAndCapitalization() {
        val raw = "xin chào thế giới"
        val formatted = SubtitleMerger.formatNaturalTranslation(raw)

        assertEquals("Xin chào thế giới.", formatted)

        val alreadyPunctual = "Hôm nay trời đẹp!"
        assertEquals("Hôm nay trời đẹp!", SubtitleMerger.formatNaturalTranslation(alreadyPunctual))
    }

    @Test fun untimedOverlappingCuesEstimateWordsInsideTheirOwnSpeech() {
        // Auto captions without word offsets: each line stays on screen 1.5 s after the next starts.
        val cues =
            listOf(
                RawCaptionCue(10_000, 13_500, "how do we give it a realistic"),
                RawCaptionCue(12_000, 15_500, "enough scenario so it doesn't"),
                RawCaptionCue(14_000, 17_000, "think it's being tested?"),
            )
        val words = SubtitleMerger.merge(cues).single().words

        assertEquals(cues.flatMap { it.text.split(" ") }, words.map { it.text })
        val speechEnds = listOf(12_000L, 14_000L, 17_000L)
        var index = 0
        cues.forEachIndexed { cueIndex, cue ->
            repeat(cue.text.split(" ").size) {
                val word = words[index++]
                assertTrue("$word starts inside ${cue.text}", word.startMs in cue.startMs until speechEnds[cueIndex])
                assertTrue("$word ends by its speech end", word.endMs <= speechEnds[cueIndex])
            }
        }
    }

    @Test fun rowSplitInsideAnUntimedCueSeeksNearTheSpokenWord() {
        val cues =
            listOf(
                RawCaptionCue(10_000, 13_500, "how do we give it a realistic"),
                RawCaptionCue(12_000, 15_500, "enough scenario so it doesn't"),
                RawCaptionCue(14_000, 17_000, "think it's being tested?"),
            )
        val rows = SubtitleMerger.splitLongSegments(SubtitleMerger.merge(cues))
        val second = rows.first { it.originalText.startsWith("it doesn't") }

        // "it" is spoken inside the second cue (12–14 s); the display-time estimate put it after 14 s.
        assertTrue("row starts at ${second.startMs}", second.startMs in 12_000L until 14_000L)
    }

    @Test fun timedWordsKeepTheirStartsAndEndAtTheNextCue() {
        val cues =
            listOf(
                RawCaptionCue(
                    0,
                    5_000,
                    "look at this",
                    listOf(SubtitleWord("look", 0, 400), SubtitleWord("at", 400, 800), SubtitleWord("this", 800, 5_000)),
                ),
                RawCaptionCue(2_000, 6_000, "next line", listOf(SubtitleWord("next", 2_000, 2_500), SubtitleWord("line", 2_500, 6_000))),
            )
        val words = SubtitleMerger.merge(cues).single().words

        assertEquals(listOf(0L, 400L, 800L, 2_000L, 2_500L), words.map { it.startMs })
        assertEquals(2_000L, words[2].endMs)
    }

    @Test fun cuesSharingAStartEndWhereTheNextLaterCueBegins() {
        val ends =
            SubtitleMerger.cueSpeechEnds(
                listOf(
                    RawCaptionCue(0, 5_000, "a"),
                    RawCaptionCue(0, 5_000, "b"),
                    RawCaptionCue(2_000, 3_000, "c"),
                    RawCaptionCue(4_000, 4_500, "d"),
                ),
            )
        assertEquals(listOf(2_000L, 2_000L, 3_000L, 4_500L), ends)
    }

    @Test fun japanesePrefersClauseParticlesOverSplittingModifierFromNoun() {
        val text = "ふみさんはこの本で日本の観光地とか素敵な場所をたくさん紹介してくれています。"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(
            listOf(
                "ふみさんはこの本で日本の観光地とか",
                "素敵な場所をたくさん紹介してくれています。",
            ),
            split,
        )
        assertEquals(text, split.joinToString(""))
    }

    @Test fun japaneseBalancesRowsInsteadOfStrandingAShortVerbTail() {
        val text = "そして、実際にこの場所に行った時に使える日本語を紹介してくれています。"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(
            listOf(
                "そして、実際にこの場所に行った時に",
                "使える日本語を紹介してくれています。",
            ),
            split,
        )
        assertEquals(text, split.joinToString(""))
    }

    @Test fun chineseWithoutCommasBalancesRowLengthsAndAvoidsTinyTail() {
        val text = "这是一段特别长的中文句子需要被切成更短的片段方便学习者跟读理解每一个部分的含义并且不会丢失任何原始的时间信息与内容"
        val split = SubtitleMerger.splitSentenceChunks(text, SPLIT_SENTENCE_MAX_CHARACTERS)
        assertEquals(3, split.size)
        assertTrue(split.all { it.length in 14..cjkMaxCharacters(SPLIT_SENTENCE_MAX_CHARACTERS) })
        assertTrue("Expected cut before 并且, got $split", split.last().startsWith("并且"))
        assertEquals(text, split.joinToString(""))
    }
}
