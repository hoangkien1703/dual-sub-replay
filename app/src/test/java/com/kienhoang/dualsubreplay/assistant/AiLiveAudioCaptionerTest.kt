package com.kienhoang.dualsubreplay.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AiLiveAudioCaptionerTest {
    private val answer =
        """{"candidates":[{"content":{"parts":[{"text":""" +
            """"{\"language\":\"es\",\"lines\":[{\"start\":\"00:01.000\",\"end\":\"00:02.500\",\"text\":\"Hola\"}]}"}]},""" +
            """"finishReason":"STOP"}]}"""

    private class Keys(
        private val keys: Map<String, String>,
    ) : AiSubtitleKeys {
        override suspend fun ids() = keys.keys.toList()

        override suspend fun key(id: String) = keys[id]
    }

    private class Script(
        private val replies: Map<String, MutableList<Pair<Int, String>>>,
    ) : AiHttpPoster {
        val asked = mutableListOf<Pair<String, String>>()

        override suspend fun post(request: AiHttpPost): Pair<Int, String> {
            val model =
                request.url.pathSegments
                    .last()
                    .substringBefore(':')
            asked += model to request.headers.getValue("x-goog-api-key")
            return replies.getValue(model).removeAt(0)
        }
    }

    private fun captioner(
        poster: AiHttpPoster,
        keys: Map<String, String> = mapOf("a" to "KEY-A", "b" to "KEY-B"),
    ) = AiLiveAudioCaptioner(Keys(keys), poster, AiKeyPacer(intervalMs = 0), models = listOf("lite", "flash"))

    private fun error(
        code: Int,
        message: String,
    ) = code to """{"error":{"code":$code,"message":"$message"}}"""

    @Test
    fun linesAreTimedFromThePiecesStart() =
        runBlocking {
            val part = captioner(Script(mapOf("lite" to mutableListOf(200 to answer)))).caption(byteArrayOf(0, 0), 10_000)
            assertEquals("es", part.language)
            assertEquals(1_000L, part.cues.single().startMs)
            assertEquals(2_500L, part.cues.single().endMs)
        }

    @Test
    fun aKeyAtItsLimitHandsThePieceToTheNextKey() =
        runBlocking {
            val poster = Script(mapOf("lite" to mutableListOf(error(429, "Resource exhausted"), 200 to answer)))
            captioner(poster).caption(byteArrayOf(0, 0), 10_000)
            assertEquals(listOf("lite" to "KEY-A", "lite" to "KEY-B"), poster.asked)
        }

    @Test
    fun aBusyModelHandsThePieceToTheNextModel() =
        runBlocking {
            val poster =
                Script(mapOf("lite" to mutableListOf(error(503, "The model is overloaded")), "flash" to mutableListOf(200 to answer)))
            captioner(poster, keys = mapOf("a" to "KEY-A")).caption(byteArrayOf(0, 0), 10_000)
            assertEquals(listOf("lite" to "KEY-A", "flash" to "KEY-A"), poster.asked)
        }

    @Test
    fun noKeySaysSo() =
        runBlocking {
            try {
                captioner(Script(emptyMap()), keys = emptyMap()).caption(byteArrayOf(0, 0), 10_000)
                fail("Expected no key")
            } catch (problem: AiSubtitleException) {
                assertEquals(AiSubtitleProblem.NO_KEY, problem.problem)
            }
        }
}
