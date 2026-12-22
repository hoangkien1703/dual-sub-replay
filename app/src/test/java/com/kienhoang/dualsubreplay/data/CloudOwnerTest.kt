package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudOwnerTest {
    private fun user(
        identities: JSONArray? = null,
        metadata: JSONObject? = null,
    ) = JSONObject().put("id", "user-1").apply {
        identities?.let { put("identities", it) }
        metadata?.let { put("user_metadata", it) }
    }

    @Test
    fun googleIdentityComesFromTheGoogleIdentityFirst() {
        val identities =
            JSONArray()
                .put(JSONObject().put("provider", "email").put("id", "other"))
                .put(JSONObject().put("provider", "google").put("id", "google-7"))
        assertEquals("google-7", cloudGoogleIdentity(user(identities, JSONObject().put("sub", "meta"))))
        val fromData =
            JSONArray().put(JSONObject().put("provider", "google").put("identity_data", JSONObject().put("sub", "google-8")))
        assertEquals("google-8", cloudGoogleIdentity(user(fromData)))
        assertEquals("google-9", cloudGoogleIdentity(user(metadata = JSONObject().put("sub", "google-9"))))
        assertNull(cloudGoogleIdentity(user()))
    }

    @Test
    fun sameGoogleAccountMaySignInAgainAfterItsAccountWasDeleted() {
        assertTrue(cloudOwnerAllowed("old-user", "google-7", "new-user", "google-7"))
        assertFalse(cloudOwnerAllowed("old-user", "google-7", "old-user", "google-8"))
    }

    @Test
    fun oldInstallsWithoutGoogleIdentityKeepTheUserCheck() {
        assertTrue(cloudOwnerAllowed("user-1", null, "user-1", "google-7"))
        assertFalse(cloudOwnerAllowed("user-1", null, "user-2", "google-7"))
        assertTrue(cloudOwnerAllowed(null, null, "user-2", null))
    }

    @Test
    fun onlyAuthFailuresEndTheSession() {
        listOf(400, 401, 403).forEach { assertTrue(cloudSessionEnded(it, refreshing = true)) }
        listOf(401, 403).forEach { assertTrue(cloudSessionEnded(it, refreshing = false)) }
        // A full library or a rejected entry is a 400 from the sync call and must not sign the learner out.
        assertFalse(cloudSessionEnded(400, refreshing = false))
        listOf(404, 408, 429, 500, 503).forEach {
            assertFalse(cloudSessionEnded(it, refreshing = true))
            assertFalse(cloudSessionEnded(it, refreshing = false))
        }
    }
}
