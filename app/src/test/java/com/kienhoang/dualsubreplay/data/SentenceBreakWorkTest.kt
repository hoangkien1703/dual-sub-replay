package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentenceBreakWorkTest {
    private val cues =
        List(6) { i ->
            val text = List(AI_SENTENCE_BREAK_CHUNK_WORDS) { "item$i" }.joinToString(" ")
            RawCaptionCue(10000L * i, 10000L * i + 9000, text)
        }

    private fun requestedText(json: String): String {
        val request = JSONObject(json)
        if (request.has("transcript")) return request.getString("transcript")
        return request
            .getJSONArray("sentences")
            .getJSONObject(0)
            .getJSONArray("rows")
            .getString(0)
    }

    private fun reply(text: String) = """{"sentences":[{"id":1,"rows":["$text"]}]}"""

    @Test
    fun seekSkipsCachedAndCompletedParts() =
        runBlocking {
            val rows = MutableList<String?>(6) { null }
            rows[1] = cues[1].text + "."
            var position = 42_000L
            val order = mutableListOf<Int>()
            val count =
                punctuateTrack(
                    cues,
                    rows,
                    "English",
                    ask = { _, json ->
                        val text = requestedText(json)
                        order += text[4].digitToInt()
                        position = 100L
                        reply("$text.")
                    },
                    positionMs = { position },
                )
            assertEquals(listOf(4, 0, 2, 3, 5), order)
            assertEquals(5, count)
        }

    @Test
    fun threeFailuresLeaveTheSourceUntouched() =
        runBlocking {
            val rows = MutableList<String?>(6) { null }
            var calls = 0
            punctuateTrack(
                cues,
                rows,
                "English",
                ask = { _, _ ->
                    when (++calls) {
                        1 -> "not JSON"
                        2 -> reply("missing.")
                        else -> reply(cues[2].text)
                    }
                },
            )
            assertEquals(3, calls)
            rows.forEach { assertNull(it) }
        }

    @Test
    fun anInFlightReplyCannotConsumeTheReloadForTheSeekDestination() =
        runBlocking {
            val rows = MutableList<String?>(6) { null }
            val saved = mutableListOf<Int>()
            val displayed = mutableListOf<Int>()
            var position = 0L
            punctuateTrack(
                cues,
                rows,
                "English",
                ask = { _, json ->
                    position = 41_000L
                    reply(requestedText(json) + ".")
                },
                positionMs = { position },
                onCurrentPart = { count ->
                    assertEquals(saved.last(), count)
                    assertEquals(cues[4].text + ".", rows[4])
                    displayed += count
                },
                onPart = { saved += it },
            )
            assertEquals(listOf(2), displayed)
            assertEquals(6, saved.size)
        }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotAProviderFailure() {
        runBlocking { punctuateTrack(cues, MutableList(6) { null }, "English", ask = { _, _ -> throw CancellationException() }) }
    }
}
