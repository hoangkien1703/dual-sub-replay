package com.kienhoang.dualsubreplay.assistant

import com.kienhoang.dualsubreplay.data.readUtf8WithLimit
import okhttp3.OkHttpClient
import okhttp3.Request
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

    private fun json(
        request: Request,
        limit: Int = MAX_AI_RESPONSE_BYTES,
    ): JSONObject =
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw PlanHttpError(response.code)
            JSONObject(readUtf8WithLimit(response.body.byteStream(), limit))
        }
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
