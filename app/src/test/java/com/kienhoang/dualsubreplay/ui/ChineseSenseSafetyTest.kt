package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.AiTranslationModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseSenseSafetyTest {
    private val first = "We took 12 pears"
    private val last = "and 30 apples."
    private val text = "$first $last"
    private val source = SentenceSlice(text, listOf(first.length), 0, true)
    private val wrong = listOf("我们拿了30个梨，", "还有12个苹果。")
    private val pair = SensePair(source, wrong.joinToString(""))

    @Test
    fun aShiftedAmountCannotReenterThroughAnExactPrefixOrAnAiRow() =
        runBlocking {
            val cache = SenseAlignment(null)
            assertFalse(pair.accepts(wrong))
            assertFalse(cache.reuseGroups("s", pair, wrong))
            cache.reuse("s", pair, listOf(wrong.first()))
            assertNull(cache.shown("s", source, pair.full))
            val model =
                object : AiTranslationModel {
                    override val scope = "fake"

                    override suspend fun ask(
                        system: String,
                        user: String,
                        onText: (String) -> Unit,
                    ): String = error("Withholding an existing answer must not add a paid request")
                }
            var touched = false
            cache.repair("s", "video:0", listOf(pair), model) {
                touched = true
                true
            }
            assertFalse(touched)
            val correct = listOf("我们拿了12个梨，", "还有30个苹果。")
            val fixed = SensePair(source, correct.joinToString(""))
            assertTrue(cache.reuseGroups("s", fixed, correct))
            assertEquals(correct, cache.shown("s", source, fixed.full))
        }

    @Test
    fun aConflictLeavesReplayIndependentAndManualCorrectionsIntact() {
        val rows =
            withSentenceSlices(
                text,
                listOf(SubtitleSegment(1, 0, 2000, first), SubtitleSegment(2, 2000, 3500, last)),
                semantic = true,
            )
        val result = withTranslation(rows, 0, pair.full)
        assertTrue(result.all { it.sentenceReference && it.translatedText == pair.full })
        assertEquals(rows, result.map { it.copy(translatedText = null, sentenceReference = false) })
        assertEquals(listOf(1), result.indices.filter { showsRowTranslation(result, it, TranslationPosition.BELOW) })
        val personal = "我们拿了十二个梨，和三十个苹果。"
        val corrected = withTranslation(result, 1, personal, manual = true)
        assertTrue(corrected.all { it.sentenceReference && it.translatedText == personal })
    }

    @Test
    fun punctuationCannotCertifyAReversedClauseOrAnEmptyFinalThought() {
        val left = "We went inside"
        val cause = SentenceSlice("$left because it rained.", listOf(left.length), 0, true)
        assertFalse(reliableLocalSlices(cause, listOf("因為下雨，", "我們進屋了。")))
        assertTrue(reliableLocalSlices(cause, listOf("我们进屋了，", "因为下雨。")))
        assertFalse(reliableLocalSlices(cause, listOf("我们进屋了，", "嗯。")))
        assertFalse(reliableLocalSlices(cause, listOf("我们进屋了，", "我们进屋了。")))
        assertFalse(unsafeSenseRows(listOf("Go again,", "go again."), listOf("再来，", "再来。")))
    }

    @Test
    fun sharedNumbersAndSpelledOutNumbersDoNotProveAShift() {
        assertFalse(unsafeSenseRows(listOf("12 green pens", "12 black pens"), listOf("12支绿笔", "12支黑笔")))
        assertFalse(unsafeSenseRows(listOf("12 green pens", "120 black pens"), listOf("十二支绿笔", "120支黑笔")))
        assertTrue(unsafeSenseRows(listOf("I never saw it", "but he did."), listOf("我看见了，", "他却从未见过。")))
    }

    @Test
    fun oneAbstentionDoesNotDiscardAnUnrelatedRepair() {
        val local = SentenceSlice("The air is very cold winds are strong.", listOf(21), 0, true)
        val other = SensePair(local, "空气寒冷这里今天一直在刮风。")
        val reply =
            """{"sentences":[{"id":1,"rows":[""]},{"id":2,"rows":[""]},""" +
                """{"id":3,"rows":["空气寒冷"]},{"id":4,"rows":["这里今天一直在刮风。"]}]}"""
        val result = senseReply(listOf(pair, other), reply)
        assertEquals(mapOf(other to listOf("空气寒冷", "这里今天一直在刮风。")), result)
    }

    @Test
    fun aDiscourseMarkerIsNotAnIndependentObjectMatch() {
        val spoken = listOf("What would you like?", "I mean, bring a bicycle.", "And take a banana.")
        val translation = listOf("你想要什么？", "我是说，带一根香蕉。", "还有一辆自行车。")
        assertTrue(confirmedSenseShift(spoken, translation))
        // Only one stray dictionary match remains. The marker cannot turn it into a second vote.
        assertFalse(confirmedSenseShift(spoken, listOf("你想要什么？", "我是说，带一根香蕉。", "还有别的东西。")))
    }
}
