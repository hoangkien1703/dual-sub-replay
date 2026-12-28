package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.aiSentences
import com.kienhoang.dualsubreplay.translation.aiTranslationEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationSlicingTest {
    @Test
    fun aLatinNameDoesNotMoveAnExactChineseRowBoundary() {
        val sentence = aiSentences(listOf("I met Sam near the pier", "I met Sam")).single()
        val rows = listOf("我遇到了 Sam 同学", "就在码头旁边")
        val entries = aiTranslationEntries(sentence, rows)
        val prefixes = sentence.prefixes.map(entries::getValue)
        assertEquals(rows, translationSlices(entries.getValue(sentence.text), sentence.text.length, listOf(10), prefixes))
    }

    private val source = "The French Revolution temporarily stalled relocation efforts."

    @Test fun prefixTranslationPlacesTheRowBoundaryInTheWholeTranslation() {
        val slices =
            translationSlices(
                "Cuộc Cách mạng Pháp tạm thời làm đình trệ các nỗ lực di dời.",
                source.length,
                listOf(source.indexOf("stalled")),
                prefixTranslations = listOf("Cuộc Cách mạng Pháp tạm thời"),
            )
        assertEquals(listOf("Cuộc Cách mạng Pháp tạm thời", "làm đình trệ các nỗ lực di dời."), slices)
    }

    @Test fun withoutPrefixesTheSplitFollowsSourceProportionAtAWordEdge() {
        val slices = translationSlices("một hai ba bốn năm sáu", 20, listOf(10))
        assertEquals(listOf("một hai ba", "bốn năm sáu"), slices)
    }

    @Test fun nearbyPunctuationIsPreferredOverTheExactProportion() {
        val text = "The three models, but you are paying a fraction of the price."
        val slices =
            translationSlices(
                "Ba mô hình, nhưng bạn đang trả một phần nhỏ của giá.",
                text.length,
                listOf(text.indexOf("models,") + 3),
            )
        assertEquals("Ba mô hình,", slices.first())
    }

    @Test fun joinedSlicesReproduceTheTranslationAndNoneAreEmpty() {
        val translated = "một hai ba bốn năm sáu bảy tám chín mười"
        val slices = translationSlices(translated, 100, listOf(10, 20, 30, 90))
        assertEquals(translated, slices.joinToString(" "))
        assertTrue(slices.none(String::isEmpty))
    }

    @Test fun targetsWithoutSpacesSplitOnCharacters() {
        val slices = translationSlices("この砂浜に初めて来ました。", 40, listOf(20))
        assertEquals(2, slices.size)
        assertEquals("この砂浜に初めて来ました。", slices.joinToString(""))
        assertTrue(slices.none(String::isEmpty))
    }

    @Test fun moreRowsThanWordsKeepsOrderAndLeavesOnlyTrailingRowsEmpty() {
        val slices = translationSlices("Xin chào", 30, listOf(10, 20))
        assertEquals(listOf("Xin", "chào", ""), slices)
    }

    @Test fun oneTranslationFillsEveryRowOfItsSentence() {
        val display =
            captionDisplaySegments(
                listOf(SubtitleSegment(0, 0, 6000, source)),
                CaptionFormat.SHORT_PHRASES,
                natural = true,
            )
        assertTrue(display.size > 1)
        val filled = withTranslation(display, 0, "Cuộc Cách mạng Pháp tạm thời làm đình trệ các nỗ lực di dời.")
        assertTrue(filled.all { !it.translatedText.isNullOrEmpty() })
        assertEquals(
            "Cuộc Cách mạng Pháp tạm thời làm đình trệ các nỗ lực di dời.",
            filled.joinToString(" ") { it.translatedText.orEmpty() },
        )
    }

    @Test fun japaneseTranslationUnitsFollowSentenceEndsNotCueEnds() {
        // Auto-generated cues end mid-sentence and hold the next sentence's start after 。 with no space.
        val cues =
            listOf(
                SubtitleSegment(0, 0, 5_000, "そしてうっかり何々ちゃったって使うことが多いです。これはかなり自然な日本語な"),
                SubtitleSegment(1, 5_000, 8_000, "ので是非覚えておいてください。"),
            )
        val rows = captionDisplaySegments(cues, CaptionFormat.SHORT_PHRASES, natural = true)
        val sentences = rows.map { it.sentence?.text ?: it.originalText }.distinct()
        assertEquals(
            listOf("そしてうっかり何々ちゃったって使うことが多いです。", "これはかなり自然な日本語なので是非覚えておいてください。"),
            sentences,
        )
    }

    @Test fun runawayPrefixTranslationDoesNotStrandProperNameTail() {
        val full = "Trong cuốn sách này, Fumi giới thiệu nhiều địa điểm tham quan tuyệt vời ở Nhật Bản."
        // Japanese prefix often translates to as many words as the whole Vietnamese sentence.
        val runawayPrefix = "Trong cuốn sách này, Fumi giới thiệu nhiều địa điểm tham quan tuyệt vời ở Nhật Bản"
        val slices =
            translationSlices(
                translated = full,
                sourceLength = 38,
                cuts = listOf(17),
                prefixTranslations = listOf(runawayPrefix),
            )
        assertEquals(2, slices.size)
        assertEquals(full, slices.joinToString(" "))
        assertTrue("Proper name Nhật Bản must stay intact, got $slices", slices[1].contains("Nhật Bản."))
        assertTrue("Second slice must not be a 1-word orphan, got $slices", slices[1].split(" ").size >= 4)
    }

    @Test fun clauseStarterIsPreferredOverMidPhraseCut() {
        val full = "Nó cũng giới thiệu những từ tiếng Nhật mà bạn có thể sử dụng khi thực sự đến địa điểm này."
        val slices =
            translationSlices(
                translated = full,
                sourceLength = 34,
                cuts = listOf(17),
            )
        assertEquals(
            listOf(
                "Nó cũng giới thiệu những từ tiếng Nhật",
                "mà bạn có thể sử dụng khi thực sự đến địa điểm này.",
            ),
            slices,
        )
    }

    @Test fun capitalizedProperNameIsNotSplitAcrossRows() {
        val full = "Chúng ta sẽ bay sang Nhật Bản sớm thôi."
        // Cut right around the space between Nhật and Bản.
        val cutNearName = (full.indexOf("Bản") * 20) / full.length
        val slices = translationSlices(full, 20, listOf(cutNearName))
        assertEquals(full, slices.joinToString(" "))
        assertTrue("Expected Nhật Bản together, got $slices", slices.any { it.contains("Nhật Bản") })
    }

    @Test fun danglingPrepositionStaysWithItsObject() {
        val full = "We walked slowly into the old museum."
        val cutAfterInto = (full.indexOf("the") * 30) / full.length
        val slices = translationSlices(full, 30, listOf(cutAfterInto))
        assertEquals(full, slices.joinToString(" "))
        assertTrue("Row should not end with dangling preposition, got $slices", !slices[0].endsWith(" into"))
    }

    @Test fun japaneseTargetPrefersParticleBoundaryOverMidKanji() {
        val slices = translationSlices("この砂浜に初めて来ました。", 40, listOf(20))
        assertEquals(listOf("この砂浜に", "初めて来ました。"), slices)
    }
}
