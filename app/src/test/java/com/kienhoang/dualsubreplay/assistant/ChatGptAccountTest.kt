package com.kienhoang.dualsubreplay.assistant

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatGptAccountTest {
    private class MemoryStore : PlanStorage {
        var record: JSONObject? =
            JSONObject(
                """{"client":"fixture","subject":"local","consent":true,"models":[{"slug":"gpt-6-luna","label":"Luna"}],
                "tokens":{"access_token":"fixture","refresh_token":"rotating","expires_in":3600,
                "scope":"resource.invoke chatgpt.tokens.use.direct"}}""",
            ).apply { getJSONObject("tokens").put("saved_at_seconds", System.currentTimeMillis() / 1000) }

        override fun hostId() = error("Unexpected new registration")

        override fun read() = record

        override fun save(record: JSONObject) {
            this.record = record
        }

        override fun clear() {
            record = null
        }
    }

    private val store = MemoryStore()
    private val paths = mutableListOf<String>()
    private val request = AiChatRequest("https://example.invalid", "gpt-6-luna", "", emptyList(), format = AiProvider.CHATGPT.format)
    private val plan =
        ChatGptPlan(
            OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                paths.add(url)
                val (code, body) =
                    when (url) {
                        "$CHATGPT_RESOURCE/responses" -> 429 to """{"error":{"code":"$CHATGPT_LIMIT"}}"""
                        "$CHATGPT_ISSUER/api/accounts/oauth/revoke" -> 503 to ""
                        "$CHATGPT_RESOURCE/models" -> 200 to """{"models":[{"slug":"gpt-6-luna","visibility":"list"}]}"""
                        CHATGPT_TOKEN_URL -> 200 to """{"access_token":"fresh","refresh_token":"next","expires_in":3600}"""
                        else -> error("Unexpected destination")
                    }
                Response
                    .Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("fixture")
                    .body(body.toResponseBody())
                    .build()
            },
        )

    private suspend fun failure(transport: AiChatTransport) =
        try {
            transport.complete(request)
            error("Unexpected success")
        } catch (error: AiChatException) {
            error.kind
        }

    @Test
    fun noRequestsBeforeConsent() =
        runBlocking {
            store.record!!.remove("consent")
            val account = ChatGptAccount(store, plan)
            account.restore()
            assertFalse(account.state.value.ready)
            assertEquals(AiErrorKind.PLAN_AUTH, failure(account.transport()))
            assertTrue(paths.isEmpty())
        }

    @Test
    fun refreshRotatesOnceAndLimitSurvivesRestartUntilExplicitRetry() =
        runBlocking {
            store.record!!.getJSONObject("tokens").put("saved_at_seconds", 0)
            val account = ChatGptAccount(store, plan)
            account.restore()
            val transport = account.transport()
            assertEquals(AiErrorKind.PLAN_LIMIT, failure(transport))
            assertEquals("next", store.record!!.getJSONObject("tokens").getString("refresh_token"))
            assertEquals(AiErrorKind.PLAN_LIMIT, failure(transport))
            val restarted = ChatGptAccount(store, plan)
            restarted.restore()
            assertEquals(AiErrorKind.PLAN_LIMIT, failure(restarted.transport()))
            assertEquals(listOf(CHATGPT_TOKEN_URL, "$CHATGPT_RESOURCE/responses"), paths)
            restarted.connect("", { error("unexpected login") }, {})
            assertTrue(restarted.state.value.ready)
            assertEquals("$CHATGPT_RESOURCE/models", paths.last())
        }

    @Test
    fun failedRemoteRevocationStillErasesSessionAndBlocksOldTransport() =
        runBlocking {
            val account = ChatGptAccount(store, plan)
            account.restore()
            val old = account.transport()
            assertTrue(account.state.value.ready)
            assertFalse(account.logout())
            assertNull(store.record)
            assertEquals(AiErrorKind.PLAN_AUTH, failure(old))
            assertEquals(listOf("$CHATGPT_ISSUER/api/accounts/oauth/revoke"), paths)
        }
}
