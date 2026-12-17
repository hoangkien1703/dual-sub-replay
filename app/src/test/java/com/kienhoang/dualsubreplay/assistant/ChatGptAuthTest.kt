package com.kienhoang.dualsubreplay.assistant

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ChatGptAuthTest {
    private val host = "urn:uuid:9dfff155-6947-4a7d-bc35-4a24c7ced3b9"

    private fun ChatGptAuth.target(): String = "/auth/callback?state=" + authorization.queryParameter("state") + "&code=sample%2Bcode"

    @Test
    fun registrationBindsProofAndRedirectToOneExchange() {
        val attempt = ChatGptAuth(49171, host)
        val url = attempt.authorization
        assertEquals("auth.openai.com", url.host)
        assertEquals("dynamic_agent_client", url.queryParameter("client_id"))
        assertEquals("DualSub Replay", url.queryParameter("agent_name_hint"))
        assertEquals(host, url.queryParameter("ext_agent_host_id"))
        assertEquals("http://127.0.0.1:49171/auth/callback", url.queryParameter("redirect_uri"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertNull(url.queryParameter("code_verifier"))
        val next = ChatGptAuth(49171, host)
        for (name in listOf("state", "nonce", "code_challenge")) {
            assertNotEquals(url.queryParameter(name), next.authorization.queryParameter(name))
        }
        val target = attempt.target() + "&client_id=issued"
        val grant = requireNotNull(attempt.callback(target))
        val form = grant.body.run { (0 until size).associate { name(it) to value(it) } }
        assertEquals("issued", form["client_id"])
        assertEquals("sample+code", form["code"])
        assertEquals(url.queryParameter("redirect_uri"), form["redirect_uri"])
        assertEquals(CHATGPT_RESOURCE, form["resource"])
        val digest = MessageDigest.getInstance("SHA-256").digest(form.getValue("code_verifier").toByteArray())
        assertEquals(url.queryParameter("code_challenge"), Base64.getUrlEncoder().withoutPadding().encodeToString(digest))
        assertNull(attempt.callback(target))
    }

    @Test
    fun callbackRequiresPathStateAndUnambiguousValues() {
        val attempt = ChatGptAuth(49171, host)
        val valid = attempt.target() + "&client_id=issued"
        assertNull(attempt.callback(valid.replace("/auth/", "/")))
        assertNull(attempt.callback(valid.replace("state=", "state=wrong")))
        assertNull(attempt.callback("$valid&state=another"))
        assertNull(attempt.callback("$valid#fragment"))
        assertThrows(IllegalArgumentException::class.java) { attempt.callback("$valid&code=other") }
        assertNull(attempt.callback(valid))
        val missing = ChatGptAuth(49171, host)
        assertThrows(IllegalArgumentException::class.java) { missing.callback(missing.target()) }
    }

    @Test
    fun returningAccountRejectsSwappedRegistrationAndDenialCannotBeReplayed() {
        val attempt = ChatGptAuth(49171, host, "saved")
        assertNull(attempt.authorization.queryParameter("agent_name_hint"))
        assertEquals("saved", attempt.callback(attempt.target())?.client)
        val switched = ChatGptAuth(49171, host, "saved")
        assertThrows(IllegalArgumentException::class.java) { switched.callback(switched.target() + "&client_id=other") }
        val denied = ChatGptAuth(49171, host, "saved")
        assertThrows(ChatGptAuth.AuthorizationDenied::class.java) { denied.callback(denied.target() + "&error=access_denied") }
        assertNull(denied.callback(denied.target()))
    }

    @Test
    fun realLoopbackRejectsWrongHostAndReturnsNoSecretsToBrowser() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            ChatGptCallback().use { listener ->
                val attempt = ChatGptAuth(listener.port, host, "saved")
                val grant = executor.submit<ChatGptAuth.Grant> { listener.await(attempt, "Return to app", 5000) }

                fun get(hostHeader: String): String =
                    Socket("127.0.0.1", listener.port).use { socket ->
                        socket.soTimeout = 3000
                        val request = "GET ${attempt.target()} HTTP/1.1\r\nHost: $hostHeader\r\n\r\n"
                        socket.getOutputStream().write(request.toByteArray())
                        socket.getInputStream().bufferedReader().readText()
                    }
                assertTrue(get("example.invalid").startsWith("HTTP/1.1 400"))
                val response = get("127.0.0.1:${listener.port}")
                assertTrue(response.startsWith("HTTP/1.1 200"))
                assertTrue(response.endsWith("<p>Return to app</p>"))
                assertTrue(response.contains("width=device-width"))
                assertTrue(response.contains("default-src 'none'"))
                assertTrue(response.contains("Cache-Control: no-store"))
                assertFalse(response.contains("sample"))
                assertEquals("saved", grant.get(3, TimeUnit.SECONDS).client)
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun abandonedAttemptTimesOutAndReleasesListener() {
        val listener = ChatGptCallback()
        val attempt = ChatGptAuth(listener.port, host)
        assertThrows(SocketTimeoutException::class.java) { listener.use { it.await(attempt, "Return", 50) } }
        assertThrows(java.io.IOException::class.java) { listener.await(attempt, "Return", 50) }
    }

    @Test
    fun cancellingAnOpenListenerReleasesTheWaitingThread() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            ChatGptCallback().use { listener ->
                val attempt = ChatGptAuth(listener.port, host)
                val waiting =
                    executor.submit<Boolean> {
                        try {
                            listener.await(attempt, "Return", 30_000)
                            false
                        } catch (_: java.io.IOException) {
                            true
                        }
                    }
                listener.close()
                assertTrue(waiting.get(3, TimeUnit.SECONDS))
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun identityOnlyTokensCannotInvokeModels() {
        val tokens = JSONObject().put("scope", "openid profile email").put("access_token", "fixture")
        val session = ChatGptSession("client", "subject", tokens)
        assertThrows(IllegalStateException::class.java) { session.bearer() }
        tokens.put("scope", "resource.invoke chatgpt.tokens.use.direct.extra")
        assertFalse(session.authorized())
        tokens.put("scope", "resource.invoke chatgpt.tokens.use.direct")
        assertEquals("Bearer fixture", session.bearer())
    }

    @Test
    fun modelPickerPreservesOrderAndHidesInternalEntries() {
        val models =
            JSONArray()
                .put(JSONObject().put("visibility", "list").put("slug", "b").put("display_name", "Example"))
                .put(JSONObject().put("visibility", "hide").put("slug", "private"))
                .put(JSONObject().put("visibility", "list").put("slug", "a"))
        val result = visibleModels(JSONObject().put("models", models))
        assertEquals(listOf("b", "a"), result.map { it.slug })
        assertEquals(listOf("Example", "a"), result.map { it.label })
    }
}
