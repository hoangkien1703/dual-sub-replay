package com.kienhoang.dualsubreplay.assistant

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatGptResponsesTest {
    private val tool = AiTool("word", "Read one word", """{"type":"object","properties":{}}""")
    private val request =
        AiChatRequest(
            "https://example.invalid",
            "gpt-6-luna",
            "",
            listOf(AiWireMessage(AiRole.SYSTEM, "Explain"), AiWireMessage(AiRole.USER, "noon")),
            tools = listOf(tool),
            format = AiProvider.CHATGPT.format,
        )

    private fun events(vararg lines: String) = Buffer().apply { lines.forEach { writeUtf8("data: $it\n\n") } }

    private fun done(output: String) = """{"type":"response.completed","response":{"status":"completed","output":[$output]}}"""

    @Test
    fun schemaUsesResponsesTextAndOmitsKeyAndHistoryStorage() {
        val body = chatGptBody(request.copy(tools = emptyList(), responseFormat = aiTranslationResponseFormat(AiProvider.CHATGPT)))
        assertFalse(body.getBoolean("store"))
        assertTrue(body.getBoolean("stream"))
        assertFalse(body.has("tools"))
        assertEquals("developer", body.getJSONArray("input").getJSONObject(0).getString("role"))
        assertEquals("json_schema", body.getJSONObject("text").getJSONObject("format").getString("type"))
    }

    @Test
    fun toolHistoryPairsCallAndResultAndOnlyOffersNamedActions() {
        val call = """{"type":"function_call","name":"word","namespace":"dualsub","call_id":"c","arguments":"{}"}"""
        val reply = readChatGptStream(events(done(call)), request) {}
        val history =
            request.messages + AiWireMessage(AiRole.ASSISTANT, "", toolCalls = reply.toolCalls) +
                AiWireMessage(AiRole.TOOL, "noon", toolCallId = "c")
        val body = chatGptBody(request.copy(messages = history, webSearch = true))
        val tools = body.getJSONArray("tools")
        assertEquals("namespace", tools.getJSONObject(0).getString("type"))
        assertEquals("web_search", tools.getJSONObject(1).getString("type"))
        val input = body.getJSONArray("input")
        assertEquals("c", input.getJSONObject(2).getString("call_id"))
        assertEquals("function_call_output", input.getJSONObject(3).getString("type"))
        assertEquals("c", input.getJSONObject(3).getString("call_id"))
        for (bad in listOf(call.replace("word", "delete"), call.replace("dualsub", "foreign"))) {
            assertThrows(AiChatException::class.java) { readChatGptStream(events(done(bad)), request) {} }
        }
    }

    @Test
    fun onlyCompletedStreamsSucceedAndTextIsDeliveredOnce() {
        val delta = """{"type":"response.output_text.delta","delta":"noon"}"""
        val end = done("""{"type":"message","content":[{"type":"output_text","text":"noon"}]}""")
        for (source in listOf(events(delta, end), events(end))) {
            val chunks = mutableListOf<String>()
            assertEquals("noon", readChatGptStream(source, request) { chunks.add(it) }.text)
            assertEquals(listOf("noon"), chunks)
        }
        for (stop in listOf("[DONE]", """{"type":"response.incomplete"}""", """{"type":"response.refusal.delta"}""")) {
            assertThrows(AiChatException::class.java) { readChatGptStream(events(delta, stop), request) {} }
        }
    }

    @Test
    fun planLimitStopsImmediatelyWithoutTryingOtherCredentials() {
        var count = 0
        val fake =
            AiChatTransport {
                count++
                assertTrue(it.apiKey.isEmpty())
                throw planFailure(429, JSONObject().put("code", CHATGPT_LIMIT))
            }
        val model = PlanTranslationModel(request.model, AiTranslationThinking.OFF, fake, AiKeyPacer(), false, AiReplyShape.PLAIN_TEXT)
        val error = assertThrows(AiChatException::class.java) { runBlocking { model.ask("system", "user") } }
        assertEquals(AiErrorKind.PLAN_LIMIT, error.kind)
        assertEquals(1, count)
        assertEquals(AiErrorKind.RATE_LIMITED, planFailure(429, JSONObject()).kind)
        assertEquals(AiErrorKind.PLAN_UNAVAILABLE, planFailure(403, JSONObject()).kind)
        assertEquals(AiErrorKind.PLAN_AUTH, planFailure(401, JSONObject()).kind)
    }
}
