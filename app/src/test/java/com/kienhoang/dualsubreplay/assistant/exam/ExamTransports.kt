package com.kienhoang.dualsubreplay.assistant.exam

import com.kienhoang.dualsubreplay.assistant.AiChatException
import com.kienhoang.dualsubreplay.assistant.AiChatRequest
import com.kienhoang.dualsubreplay.assistant.AiChatTransport
import com.kienhoang.dualsubreplay.assistant.AiErrorKind
import com.kienhoang.dualsubreplay.assistant.AiReply
import com.kienhoang.dualsubreplay.assistant.AiRole
import com.kienhoang.dualsubreplay.assistant.AiToolCall
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val MINUTE_MS = 60_000L
private const val RATE_LIMIT_RETRIES = 3

/** The free key's daily limit for a model ran out: waiting a minute won't help, so the exam stops that model. */
internal class DailyLimitReached(
    message: String,
) : Exception(message)

/**
 * Keeps a free key under its per-minute limit: at most [perMinute] requests in any minute, and a
 * rate-limited request waits a minute and tries again. A daily limit throws [DailyLimitReached] at once.
 */
internal class PacedTransport(
    private val inner: AiChatTransport,
    private val perMinute: Int,
    private val now: () -> Long = System::currentTimeMillis,
) : AiChatTransport {
    private val sent = ArrayDeque<Long>()
    var requests = 0
        private set

    override suspend fun complete(request: AiChatRequest): AiReply {
        repeat(RATE_LIMIT_RETRIES) {
            waitForRoom()
            try {
                requests++
                return inner.complete(request)
            } catch (error: AiChatException) {
                if (error.kind != AiErrorKind.RATE_LIMITED && error.kind != AiErrorKind.SERVER) throw error
                if (error.isDailyLimit()) throw DailyLimitReached(error.detail.orEmpty())
                delay(MINUTE_MS)
            }
        }
        waitForRoom()
        requests++
        return inner.complete(request)
    }

    private fun AiChatException.isDailyLimit() =
        kind == AiErrorKind.RATE_LIMITED && detail.orEmpty().let { "per day" in it || "PerDay" in it }

    private suspend fun waitForRoom() {
        while (sent.isNotEmpty() && now() - sent.first() >= MINUTE_MS) sent.removeFirst()
        if (sent.size >= perMinute) delay(MINUTE_MS - (now() - sent.first()) + 250)
        while (sent.isNotEmpty() && now() - sent.first() >= MINUTE_MS) sent.removeFirst()
        sent.addLast(now())
    }
}

/**
 * Gemini's own `generateContent` API, for exam runs where a proxy adds the key as `x-goog-api-key`
 * (the OpenAI-compatible endpoint the app uses wants it as a Bearer token). Only what the exam
 * needs: text, tools and their results. The app itself always uses [com.kienhoang.dualsubreplay.assistant.AiHttpTransport].
 */
internal class GeminiNativeTransport(
    private val apiKey: String,
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .build(),
) : AiChatTransport {
    override suspend fun complete(request: AiChatRequest): AiReply {
        val body = geminiNativeBody(request)
        val http =
            Request
                .Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/${request.model}:generateContent")
                .header("x-goog-api-key", apiKey)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        val (code, text) = client.newCall(http).execute().use { it.code to it.body.string() }
        val message = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault(text)
        if (code == 429) throw AiChatException(AiErrorKind.RATE_LIMITED, message)
        if (code >= 500) throw AiChatException(AiErrorKind.SERVER, message.take(300))
        if (code !in 200..299) throw AiChatException(AiErrorKind.BAD_REQUEST, "HTTP $code ${text.take(500)}")
        return parseGeminiNativeReply(JSONObject(text))
    }
}

internal fun geminiNativeBody(request: AiChatRequest): JSONObject {
    val body = JSONObject()
    val contents = JSONArray()
    val callNames = mutableMapOf<String, String>()
    var pendingResults: JSONArray? = null

    fun flushResults() {
        pendingResults?.let { contents.put(JSONObject().put("role", "user").put("parts", it)) }
        pendingResults = null
    }
    for (message in request.messages) {
        when (message.role) {
            AiRole.SYSTEM ->
                body.put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", message.content))),
                )
            AiRole.USER -> {
                flushResults()
                contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", message.content))))
            }
            AiRole.ASSISTANT -> {
                flushResults()
                val parts = JSONArray()
                if (message.content.isNotBlank()) parts.put(JSONObject().put("text", message.content))
                message.toolCalls.forEach { call ->
                    callNames[call.id] = call.name
                    parts.put(JSONObject(call.rawJson))
                }
                if (parts.length() > 0) contents.put(JSONObject().put("role", "model").put("parts", parts))
            }
            AiRole.TOOL -> {
                val name = callNames[message.toolCallId].orEmpty()
                val part =
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", name).put("response", JSONObject().put("result", message.content)),
                    )
                pendingResults = (pendingResults ?: JSONArray()).put(part)
            }
        }
    }
    flushResults()
    body.put("contents", contents)
    if (request.tools.isNotEmpty()) {
        val declarations = JSONArray()
        request.tools.forEach { tool ->
            declarations.put(
                JSONObject()
                    .put("name", tool.name)
                    .put("description", tool.description)
                    .put("parametersJsonSchema", JSONObject(tool.parametersJson)),
            )
        }
        body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
    }
    return body
}

internal fun parseGeminiNativeReply(reply: JSONObject): AiReply {
    val parts =
        reply
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: JSONArray()
    val text = StringBuilder()
    val calls = mutableListOf<AiToolCall>()
    for (index in 0 until parts.length()) {
        val part = parts.getJSONObject(index)
        if (part.optBoolean("thought")) continue
        part.optString("text").takeIf { it.isNotEmpty() }?.let(text::append)
        part.optJSONObject("functionCall")?.let { call ->
            val id = "call_${calls.size}_${System.nanoTime()}"
            calls += AiToolCall(id, call.getString("name"), (call.optJSONObject("args") ?: JSONObject()).toString(), part.toString())
        }
    }
    if (text.isEmpty() && calls.isEmpty()) throw AiChatException(AiErrorKind.BAD_REPLY, reply.toString().take(300))
    return AiReply(text.toString(), calls, reply.optString("modelVersion"))
}
