package com.kienhoang.dualsubreplay.assistant

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class ChatGptIdentityTest {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val rsa = key.public as RSAPublicKey
    private val jwk =
        JSONObject()
            .put("kid", "local")
            .put("kty", "RSA")
            .put("n", encoder.encodeToString(rsa.modulus.toByteArray()))
            .put("e", encoder.encodeToString(rsa.publicExponent.toByteArray()))
    private val jwks = JSONObject().put("keys", JSONArray().put(jwk))
    private val claims =
        JSONObject()
            .put("iss", CHATGPT_ISSUER)
            .put("aud", "issued")
            .put("sub", "subject")
            .put("exp", 200)
            .put("nonce", "expected")

    private fun signed(
        payload: JSONObject = claims,
        algorithm: String = "RS256",
    ): String {
        val header = JSONObject().put("alg", algorithm).put("kid", "local")
        val input = listOf(header, payload).joinToString(".") { encoder.encodeToString(it.toString().toByteArray()) }
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(key.private)
        signer.update(input.toByteArray())
        return input + "." + encoder.encodeToString(signer.sign())
    }

    private fun verify(token: String): String = ChatGptIdentity.verify(token, jwks, "issued", "expected", 100)

    @Test
    fun verifiesOnlyAuthenticClaimsForThisClientAndAttempt() {
        assertEquals("subject", verify(signed()))
        val badClaims =
            mapOf("iss" to "https://example.invalid", "aud" to "another", "sub" to "", "exp" to 100, "nbf" to 120, "nonce" to "stale")
        for ((field, value) in badClaims) {
            val different = JSONObject(claims.toString()).put(field, value)
            assertThrows(IllegalArgumentException::class.java) { verify(signed(different)) }
        }
        val multi = claims.put("aud", JSONArray().put("issued").put("other"))
        assertThrows(Exception::class.java) { verify(signed(multi)) }
        assertEquals("subject", verify(signed(multi.put("azp", "issued"))))
    }

    @Test
    fun exchangeAndModelLookupSendTheBearerOnlyToTheResourceServer() {
        val auth = ChatGptAuth(50222, "urn:uuid:91765270-51cd-4eed-9178-f28e3b46d03d", "issued")
        val state = auth.authorization.queryParameter("state")
        val grant = requireNotNull(auth.callback("/auth/callback?state=$state&code=sample"))
        val id = signed(claims.put("nonce", auth.nonce).put("exp", System.currentTimeMillis() / 1000 + 60))
        val issued =
            JSONObject()
                .put("scope", "resource.invoke chatgpt.tokens.use.direct")
                .put("access_token", "fixture")
                .put("id_token", id)
        val requests = mutableListOf<String>()
        val builder =
            OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val url = request.url.toString()
                requests.add(url)
                val expected = if (url == "$CHATGPT_RESOURCE/models") "Bearer fixture" else null
                assertEquals(expected, request.header("Authorization"))
                val data =
                    when (url) {
                        CHATGPT_TOKEN_URL -> issued
                        ChatGptIdentity.JWKS -> jwks
                        "$CHATGPT_RESOURCE/models" -> JSONObject().put("models", JSONArray())
                        else -> error("Unexpected host or path")
                    }
                Response
                    .Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(data.toString().toResponseBody())
                    .build()
            }
        val plan = ChatGptPlan(builder)
        val session = plan.exchange(grant, auth.nonce, "subject")
        assertEquals("subject", session.subject)
        assertEquals(emptyList<ChatGptModel>(), plan.models(session))
        assertEquals(listOf(CHATGPT_TOKEN_URL, ChatGptIdentity.JWKS, "$CHATGPT_RESOURCE/models"), requests)
        assertThrows(IllegalArgumentException::class.java) { plan.exchange(grant, auth.nonce, "wrong account") }
    }

    @Test
    fun rejectsBadSignatureWrongKeyAndAlgorithmSubstitution() {
        val original = signed()
        val index = original.lastIndexOf('.') + 1
        val changed = original.replaceRange(index, index + 1, if (original[index] == 'A') "B" else "A")
        assertThrows(Exception::class.java) { verify(changed) }
        assertThrows(IllegalArgumentException::class.java) { verify(signed(algorithm = "none")) }
        jwk.put("kid", "other")
        assertThrows(NoSuchElementException::class.java) { verify(original) }
    }
}
