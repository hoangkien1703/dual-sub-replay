package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceReferenceTest {
    private val first = "We opened the door"
    private val last = "with the brass key."
    private val text = "$first $last"
    private val full = "我们用黄铜钥匙打开了门。"
    private val rows =
        withSentenceSlices(
            text,
            listOf(SubtitleSegment(1, 58_000, 60_000, first), SubtitleSegment(2, 60_000, 63_000, last)),
            semantic = true,
        )

    @Test
    fun correctedSlicesReplaceAProportionalSplitEvenWhenTheJoinedTranslationIsUnchanged() {
        val rows =
            withSentenceSlices(
                "Walk home before dark.",
                listOf(
                    SubtitleSegment(0, 0, 1000, "Walk home", "走回"),
                    SubtitleSegment(1, 1000, 2000, "before dark.", "家，天黑前。"),
                ),
            )
        val corrected = withUpgrades(rows) { if (it == "Walk home before dark.") "走回家，天黑前。" else "走回家，" }
        assertEquals(listOf("走回家，", "天黑前。"), corrected.map { it.translatedText })
    }

    @Test
    fun senseGroupsProtectChineseWordsAndTheNextConjunction() {
        val rows =
            withSentenceSlices(
                "We walked all the way and rested near the river.",
                listOf(SubtitleSegment(0, 0, 1500, "We walked all the way"), SubtitleSegment(1, 1500, 4000, "and rested near the river.")),
                semantic = true,
            )
        val result = withTranslation(rows, 0, "我们走完全程并在河边休息。", listOf("我们走完全程并"))
        assertEquals(listOf("我们走完全程", "并在河边休息。"), result.map { it.translatedText })
    }

    @Test
    fun keepsPlayableRowsAndOneCompletedReferenceEvenOnMiddleEntry() {
        val shown = withTranslation(rows, 1, full)
        assertTrue(shown.all { it.sentenceReference && it.translatedText == full })
        assertEquals(rows.map { it.startMs }, shown.map { it.startMs })
        assertNull(nextWindowTranslation(shown, CaptionPlaybackRequest(61_000, enabled = true)))
        assertEquals(full, meaningContext(shown.last(), false, shown)?.translation)
        assertEquals(full, meaningContext(shown.last(), true, shown.takeLast(1))?.sentence)
        assertFalse(reliableLocalSlices(rows.first().sentence!!, listOf("我们", "用黄铜钥匙打开了门。")))
        assertFalse(showsRowTranslation(shown, 0, TranslationPosition.BELOW))
        assertTrue(showsRowTranslation(shown, 1, TranslationPosition.BELOW))
        assertTrue(showsRowTranslation(shown.takeLast(1), 0, TranslationPosition.BELOW))
        assertFalse(withTranslation(rows, 0, full, allowReference = false).any { it.sentenceReference })
    }

    @Test
    fun validatedGroupsReplaceTheReferenceTogetherAndLeaveTimeAlone() {
        val shown = withTranslation(rows, 0, full)
        val pieces = listOf("我们打开了门，", "用的是黄铜钥匙。")
        val upgrades = TranslationUpgrades(MutableStateFlow(0L), aligned = { _, _ -> pieces }) { if (it == text) full else null }
        val corrected = withUpgrades(shown, upgrades)
        assertEquals(pieces, corrected.map { it.translatedText })
        assertEquals(rows, corrected.map { it.copy(translatedText = null) })
    }

    @Test
    fun aPunctuationMarkAloneCannotValidateAFillerOrACommandFromTheNextRow() {
        val intro = "Well by vessels"
        val all = "$intro I meant small boats."
        val slice = rows.first().sentence!!.copy(text = all, cuts = listOf(intro.length))
        val pieces = listOf("嗯，呃，", "我说的船只是小船。")
        assertFalse(reliableLocalSlices(slice, pieces))
        assertFalse(SensePair(slice, pieces.joinToString("")).accepts(pieces))
        val left = "We share a house"
        val next = slice.copy(text = "$left and look at this big garden.", cuts = listOf(left.length))
        assertFalse(reliableLocalSlices(next, listOf("我们合住一栋房子看，", "这个花园真大。")))
        assertTrue(reliableLocalSlices(next, listOf("我们合住一栋房子，", "看这个大花园。")))
    }

    @Test
    fun keepsObjectConstructionsAndEmbeddedQuestionsButNotBrokenLists() {
        fun aligned(
            left: String,
            right: String,
            first: String,
            next: String,
        ): Boolean {
            val sentence = rows.first().sentence!!.copy(text = "$left $right", cuts = listOf(left.length))
            return reliableLocalSlices(sentence, listOf(first, next))
        }
        assertTrue(aligned("I walked in", "and closed the door.", "我走进去", "把门关了。"))
        assertTrue(aligned("I tried to remember", "what her name was.", "我试着回忆", "她的名字是什么。"))
        assertFalse(aligned("I counted one two three", "and went inside.", "我数了一、二、", "三然后进去了。"))
        assertFalse(aligned("I walked away", "what was that?", "我走", "了那是什么？"))
    }

    @Test
    fun aRelativeClauseDoesNotLeaveAnIsolatedClassifier() {
        val start = "We arrived at an area"
        val end = "where the hills meet the sea."
        val pair =
            withSentenceSlices(
                "$start $end",
                listOf(SubtitleSegment(1, 0, 4000, start), SubtitleSegment(2, 4000, 7000, end)),
                semantic = true,
            )
        val translation = "我们到了一个群山与大海相接的地方。"
        val source = pair.first().sentence!!
        assertFalse(SensePair(source, translation).accepts(listOf("我们到了一个", "群山与大海相接的地方。")))
        assertEquals(listOf("我们到了一个地方，", "群山与大海相接。"), withTranslation(pair, 0, translation).map { it.translatedText })
        val kept = withTranslation(pair, 0, translation, manual = true)
        assertTrue(kept.all { it.sentenceReference && it.translatedText == translation })
        assertNull(locationRows(source, "我们到了一个朋友熟悉的城市。"))
    }

    @Test
    fun adjacentOccurrencesAreNotOneSentence() {
        val twice = rows + rows.map { it.copy(id = it.id + 2, startMs = it.startMs + 5000, endMs = it.endMs + 5000) }
        val shown = withTranslation(twice, 2, full)
        assertEquals(listOf(1, 3), shown.indices.filter { showsRowTranslation(shown, it, TranslationPosition.BELOW) })
        assertEquals(listOf(0, 2), shown.indices.filter { showsRowTranslation(shown, it, TranslationPosition.ABOVE) })
        val clipped = shown.drop(1).dropLast(1)
        for (position in TranslationPosition.entries) {
            assertEquals(listOf(0, 1), clipped.indices.filter { showsRowTranslation(clipped, it, position) })
        }
        val cues = twice.map { RawCaptionCue(it.startMs, it.endMs, if (it.id % 2L == 1L) "甲" else "乙") }
        assertEquals("甲乙", youTubeRowTranslations(twice, cues, "zh")[text])
    }

    @Test
    fun oldPrefixCorrectionNeverBecomesTheNewTranslationAndLateAiCannotOverrideANewCorrection() =
        runBlocking {
            val saved = LineCorrections(null)
            saved.put("zh", first, "只适用于旧句。")
            val ai =
                TranslationUpgrades(MutableStateFlow(0L), aligned = { _, _ -> listOf("之前", "之后") }) {
                    if (it == text) full else null
                }
            val upgrades = saved.over(ai, "zh", this)
            assertEquals(full, upgrades.lookup(text))
            saved.put("zh", text, "用铜钥匙把门打开了。")
            assertNull(upgrades.aligned?.invoke(rows.first().sentence!!, full))
            assertEquals("用铜钥匙把门打开了。", upgrades.lookup(text))
            assertEquals("只适用于旧句。", upgrades.lookup(first))
            assertNull(saved.lookup("zh-TW", first))
            assertNull(saved.lookup("zh", text.lowercase()))
            assertNull(saved.lookup("zh", text.dropLast(1)))
            coroutineContext.cancelChildren()
        }

    @Test
    fun supportIntactPhraseReorderingAndRealRepetitionsOnly() {
        val pair = SensePair(rows.first().sentence!!, "用黄铜钥匙，我们打开了门。")
        assertTrue(pair.accepts(listOf("我们打开了门，", "用黄铜钥匙。")))
        assertFalse(pair.accepts(listOf("我们打了门，", "用黄铜钥匙。")))
        assertFalse(pair.accepts(listOf("我们打开了门，", "用黄铜黄铜钥匙。")))
        assertFalse(pair.accepts(listOf("我们打开了门。", "我们打开了门。")))
        val repeat = SensePair(SentenceSlice("Go again Go again", listOf(9), 0, true), "再来再来")
        assertTrue(repeat.accepts(listOf("再来", "再来")))
    }
}
