package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.translation.AiTranslationModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SenseAlignmentTest {
    @get:Rule val temp = TemporaryFolder()
    private val source = SentenceSlice("The air is very cold winds are strong.", listOf(21), 0, true)
    private val pair = SensePair(source, "空气寒冷这里今天一直在刮风。")
    private val good = """{"sentences":[{"id":1,"rows":["空气寒冷"]},{"id":2,"rows":["这里今天一直在刮风。"]}]}"""

    private class Fake(
        val send: () -> String,
    ) : AiTranslationModel {
        override val scope = "fake"

        override suspend fun ask(
            system: String,
            user: String,
            onText: (String) -> Unit,
        ): String = send()
    }

    @Test
    fun rejectsMalformedIncompleteRepeatedAndShuffledAnswers() {
        val pairs = listOf(pair)
        val result = senseReply(pairs, good)
        assertEquals(listOf("空气寒冷", "这里今天一直在刮风。"), result[pair])
        val bad =
            listOf(
                "{}",
                "",
                "[]",
                good.replace("刮风", ""),
                good.replace("空气", "空气空气"),
                good.replace(":2", ":1"),
                good.replace(":1", ":3"),
                good.replace("空气寒冷", "寒冷空气"),
                good.replace("空气寒冷", ""),
            )
        bad.forEach { assertTrue(senseReply(pairs, it).isEmpty()) }
    }

    @Test
    fun repairOnlyOnceAndRestoreExactCutsAfterRestart() =
        runBlocking {
            val dir = temp.newFolder()
            var calls = 0
            val model =
                Fake {
                    calls++
                    good
                }
            val cache = SenseAlignment(dir)
            repeat(3) { cache.repair("en-zh-m", "vid:5", listOf(pair), model) { true } }
            val again = SenseAlignment(dir)
            again.repair("en-zh-m", "vid:5", listOf(pair), model) { true }
            assertEquals(1, calls)
            assertEquals("空气寒冷", again.shown("en-zh-m", source, pair.full)?.first())
            assertNull(again.shown("en-zh-other", source, pair.full))
            assertNull(again.shown("en-zh-m", source.copy(cuts = listOf(11)), pair.full))
            assertNull(again.shown("en-zh-m", source, "手动修改"))
        }

    @Test
    fun partialOrUnrelatedPrefixesCannotReplaceAnAlignment() {
        val cache = SenseAlignment(null)
        cache.reuse("s", pair, listOf(null))
        cache.reuse("s", pair, listOf("其他字幕"))
        assertNull(cache.shown("s", source, pair.full))
        cache.reuse("s", pair, listOf("空气寒冷"))
        assertEquals("空气寒冷", cache.shown("s", source, pair.full)?.first())
        cache.reuse("s", pair, listOf("空气寒冷这里"))
        assertEquals("空气寒冷", cache.shown("s", source, pair.full)?.first())
    }

    @Test
    fun aFailedBatchIsNotSentAgainFromTheSecondHalfAfterASeekOrRestart() =
        runBlocking {
            val folder = temp.newFolder()
            var calls = 0
            val failed =
                Fake {
                    calls++
                    throw IOException()
                }
            SenseAlignment(folder).repair("en", "track:5", pairs = listOf(pair), failed) { true }
            SenseAlignment(folder).repair("en", "track:6", pairs = listOf(pair), failed) { true }
            assertEquals(1, calls)
        }

    @Test
    fun cleanCacheFailuresAndLateResponsesDoNotTriggerMoreCalls() =
        runBlocking {
            val cache = SenseAlignment(null)
            var calls = 0
            val failed =
                Fake {
                    calls++
                    throw IOException()
                }
            val clean = SensePair(source, "空气寒冷，这里今天一直在刮风。")
            cache.repair("en", "clean", listOf(clean), failed) { true }
            cache.repair("en", "off", listOf(pair), failed) { false }
            assertEquals(0, calls)
            repeat(3) { cache.repair("en", "failed", listOf(pair), failed) { true } }
            assertEquals(1, calls)
            var active = true
            cache.repair(
                "en",
                "late",
                listOf(pair),
                Fake {
                    active = false
                    good
                },
            ) { active }
            assertNull(cache.shown("en", source, pair.full))
        }
}
