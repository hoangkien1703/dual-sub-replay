package com.kienhoang.dualsubreplay.assistant

import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal const val CHATGPT_ISSUER = "https://auth.openai.com"
internal const val CHATGPT_RESOURCE = "https://api.openai.com/v1"
internal const val CHATGPT_TOKEN_URL = "$CHATGPT_ISSUER/api/accounts/oauth/token"
private const val REGISTRATION = "dynamic_agent_client"
private const val SCOPES = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"

private fun randomParameter(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

/** One attempt. Both the verifier and the callback code must stay out of UI state and logs. */
internal class ChatGptAuth(
    port: Int,
    hostId: String,
    private val registeredClient: String? = null,
    requestConsent: Boolean = false,
) {
    val redirect = "http://127.0.0.1:$port/auth/callback"
    val nonce = randomParameter()
    private val state = randomParameter()
    private val verifier = randomParameter()
    private val challenge = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
    val authorization: HttpUrl =
        "$CHATGPT_ISSUER/api/accounts/authorize"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("client_id", registeredClient ?: REGISTRATION)
            .apply { if (registeredClient == null) addQueryParameter("agent_name_hint", "DualSub Replay") }
            .addQueryParameter("ext_agent_host_id", hostId)
            .apply { if (requestConsent) addQueryParameter("prompt", "consent") }
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", redirect)
            .addQueryParameter("scope", SCOPES)
            .addQueryParameter("resource", CHATGPT_RESOURCE)
            .addQueryParameter("state", state)
            .addQueryParameter("nonce", nonce)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(challenge))
            .build()

    private var consumed = false

    // Ignore unrelated local traffic. Only a state-bound callback may finish this attempt.
    @Synchronized
    fun callback(target: String): Grant? {
        if (consumed || !target.startsWith("/auth/callback?") || '#' in target) return null
        val url = (redirect + target.removePrefix("/auth/callback")).toHttpUrlOrNull() ?: return null
        if (url.queryParameterValues("state").singleOrNull() != state) return null
        consumed = true
        if ("error" in url.queryParameterNames) throw AuthorizationDenied()
        val ids = url.queryParameterValues("client_id")
        val client = if (ids.isEmpty()) registeredClient else ids.singleOrNull()
        require(!client.isNullOrBlank() && client != REGISTRATION)
        require(registeredClient == null || registeredClient == client)
        val code = url.queryParameterValues("code").singleOrNull()
        require(!code.isNullOrBlank())
        return Grant(
            client,
            FormBody
                .Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", client)
                .add("code", code)
                .add("code_verifier", verifier)
                .add("redirect_uri", redirect)
                .add("resource", CHATGPT_RESOURCE)
                .build(),
        )
    }

    class Grant(
        val client: String,
        val body: FormBody,
    )

    class AuthorizationDenied : Exception()
}
