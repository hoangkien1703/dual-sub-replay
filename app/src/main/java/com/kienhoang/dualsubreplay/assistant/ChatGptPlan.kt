package com.kienhoang.dualsubreplay.assistant

import com.kienhoang.dualsubreplay.data.readUtf8WithLimit
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class ChatGptSession(
    val client: String,
    val subject: String,
    val tokens: JSONObject,
) {
    fun authorized(): Boolean {
        val scopes = tokens.optString("scope").split(' ')
        return "resource.invoke" in scopes && "chatgpt.tokens.use.direct" in scopes
    }

    fun bearer(): String {
        check(authorized())
        val token = tokens.get("access_token") as String
        require(token.isNotBlank())
        return "Bearer $token"
    }
}

internal class ChatGptModel(
    val slug: String,
    val label: String,
)

/** Keep plan credentials away from the user-configurable endpoints used for API keys. */
internal class ChatGptPlan(
    builder: OkHttpClient.Builder = OkHttpClient.Builder(),
) {
    private val http =
        builder
            .dns(PreferIpv4Dns())
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(60, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()

    fun exchange(
        grant: ChatGptAuth.Grant,
        nonce: String,
        expectedSubject: String? = null,
    ): ChatGptSession {
        val tokens =
            json(
                Request
                    .Builder()
                    .url(CHATGPT_TOKEN_URL)
                    .post(grant.body)
                    .build(),
            )
        val keys = json(Request.Builder().url(ChatGptIdentity.JWKS).build())
        val subject = ChatGptIdentity.verify(tokens.getString("id_token"), keys, grant.client, nonce)
        require(expectedSubject == null || expectedSubject == subject)
        tokens.put("saved_at_seconds", System.currentTimeMillis() / 1000)
        return ChatGptSession(grant.client, subject, tokens)
    }

    fun models(session: ChatGptSession): List<ChatGptModel> {
        val request =
            Request
                .Builder()
                .url("$CHATGPT_RESOURCE/models")
                .header("Authorization", session.bearer())
                .build()
        return visibleModels(json(request, MAX_AI_MODEL_LIST_BYTES))
    }

    fun refresh(session: ChatGptSession): ChatGptSession {
        val old = session.tokens
        val refresh = old.optString("refresh_token").takeIf { it.isNotBlank() } ?: throw AiChatException(AiErrorKind.PLAN_AUTH)
        val body =
            FormBody
                .Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", session.client)
                .add("refresh_token", refresh)
                .add("resource", CHATGPT_RESOURCE)
                .build()
        val replacement =
            try {
                json(
                    Request
                        .Builder()
                        .url(CHATGPT_TOKEN_URL)
                        .post(body)
                        .build(),
                )
            } catch (error: PlanHttpError) {
                if (error.status == 400 || error.status == 401) throw AiChatException(AiErrorKind.PLAN_AUTH)
                throw error
            }
        val next = updatedTokens(old, replacement, System.currentTimeMillis() / 1000)
        return ChatGptSession(session.client, session.subject, next)
    }

    fun revoke(session: ChatGptSession) {
        val refresh = session.tokens.optString("refresh_token").takeIf { it.isNotBlank() } ?: return
        val body =
            FormBody
                .Builder()
                .add("client_id", session.client)
                .add("token", refresh)
                .add("token_type_hint", "refresh_token")
                .build()
        val request =
            Request
                .Builder()
                .url("$CHATGPT_ISSUER/api/accounts/oauth/revoke")
                .post(body)
                .build()
        http.newCall(request).execute().use { if (it.code != 200) throw PlanHttpError(it.code) }
    }

    private val transport = AiHttpTransport(http)

    suspend fun respond(
        session: ChatGptSession,
        request: AiChatRequest,
        onText: (String) -> Unit,
    ): AiReply {
        val post =
            Request
                .Builder()
                .url("$CHATGPT_RESOURCE/responses")
                .header("Authorization", session.bearer())
                .post(chatGptBody(request).toString().toRequestBody("application/json".toMediaType()))
                .build()
        return transport.call(post, request.timeoutMs) { response ->
            if (!response.isSuccessful) {
                val body = readUtf8WithLimit(response.body.byteStream(), MAX_AI_RESPONSE_BYTES)
                val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull() ?: JSONObject()
                throw planFailure(response.code, error, request)
            }
            readChatGptStream(response.body.source(), request, onText)
        }
    }

    private fun json(
        request: Request,
        limit: Int = MAX_AI_RESPONSE_BYTES,
    ): JSONObject =
        http.newCall(request).execute().use { response ->
            if (response.code == 429) {
                val body = readUtf8WithLimit(response.body.byteStream(), limit)
                val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull() ?: JSONObject()
                throw planFailure(429, error)
            }
            if (!response.isSuccessful) throw PlanHttpError(response.code)
            JSONObject(readUtf8WithLimit(response.body.byteStream(), limit))
        }
}

internal fun updatedTokens(
    previous: JSONObject,
    replacement: JSONObject,
    nowSeconds: Long,
): JSONObject {
    require((replacement.get("access_token") as String).isNotBlank())
    require(replacement.getLong("expires_in") > 0)
    val next = JSONObject(replacement.toString()).put("saved_at_seconds", nowSeconds)
    for (field in listOf("scope", "refresh_token", "id_token")) {
        if (!next.has(field) && previous.has(field)) next.put(field, previous.get(field))
    }
    return next
}

internal fun visibleModels(catalog: JSONObject): List<ChatGptModel> {
    val models = catalog.getJSONArray("models")
    return buildList {
        for (i in 0 until models.length()) {
            val model = models.getJSONObject(i)
            val slug = model.optString("slug")
            if (model.optString("visibility") == "list" && slug.isNotBlank()) {
                add(ChatGptModel(slug, model.optString("display_name").ifBlank { slug }))
            }
        }
    }
}

internal class PlanHttpError(
    val status: Int,
) : IOException()
