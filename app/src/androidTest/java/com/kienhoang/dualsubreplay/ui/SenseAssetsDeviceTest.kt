package com.kienhoang.dualsubreplay.ui

import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SenseAssetsDeviceTest {
    @Test
    fun plannerCreatesTimedRowsAndRejectsCrossedNounsOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        LearnerData.useAssets(context.assets)
        assertTrue(EnglishMorphology.awaitReady())
        val text = "We should take a bicycle to the market, and we can buy a banana there."
        val words = text.split(" ").mapIndexed { i, token -> SubtitleWord(token, i * 580L, i * 580L + 545) }
        val source = SubtitleSegment(0, 0, words.last().endMs, text, words = words)
        val rows = checkNotNull(plannedSenseRows(source, legacyEnglishSenseGroups(source)))
        assertTrue(rows.size > 1)
        assertEquals(rows, englishSenseGroups(source))
        assertEquals(words, rows.flatMap { it.words })
        assertTrue(rows.all { it.endMs - it.startMs in 900L..6000L })
        assertTrue(confirmedSenseShift(listOf("a bicycle", "and a banana"), listOf("香蕉", "和自行车")))
    }
}
