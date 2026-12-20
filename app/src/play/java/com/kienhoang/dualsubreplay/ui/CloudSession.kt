package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.util.AtomicFile
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.kienhoang.dualsubreplay.assistant.KeystoreSecretCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

// Public identifiers only. Empty configuration keeps the entry points out of unconfigured builds.
internal const val CLOUD_PROJECT = "rkvmazuxcpsjyplnwdwz"
internal const val CLOUD_KEY = "sb_publishable_d8tI-riC-toih4o4UHVx5A_ACdxIA90"
internal const val GOOGLE_WEB_CLIENT = ""
internal val cloudEnabled = listOf(CLOUD_PROJECT, CLOUD_KEY, GOOGLE_WEB_CLIENT).all { it.isNotBlank() }

private val http by lazy {
    OkHttpClient
        .Builder()
        .followRedirects(false)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
}

internal class CloudHttpException(
    val code: Int,
    path: String,
    detail: String,
) : IllegalStateException("Cloud request $path failed ($code): $detail")

private fun post(
    path: String,
    body: JSONObject,
    token: String? = null,
): JSONObject {
    val request =
        Request
            .Builder()
            .url("https://$CLOUD_PROJECT.supabase.co/$path")
            .header("apikey", CLOUD_KEY)
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
    return http.newCall(request).execute().use { response ->
        val text = response.body.string()
        if (!response.isSuccessful) {
            throw CloudHttpException(response.code, path.substringBefore('?'), text.take(200))
        }
        if (text.isBlank()) JSONObject() else JSONObject(text)
    }
}

private fun AtomicFile.save(bytes: ByteArray) {
    val stream = startWrite()
    try {
        stream.write(bytes)
        finishWrite(stream)
    } catch (failure: Exception) {
        failWrite(stream)
        throw failure
    }
}

internal class DifferentOwner : Exception()

internal class CloudSession(
    private val context: Context,
) {
    private val prefs = context.getSharedPreferences("library_owner", Context.MODE_PRIVATE)
    private val session = AtomicFile(File(context.noBackupFilesDir, "replay.session"))
    private val cache = AtomicFile(File(context.noBackupFilesDir, "replay.cache"))
    private val cipher = KeystoreSecretCipher("replay_cloud_session")

    fun signedIn() = session.baseFile.exists()

    private fun store(response: JSONObject) {
        val id = response.getJSONObject("user").getString("id")
        if (prefs.getString("owner", id) != id) throw DifferentOwner()
        check(prefs.edit().putString("owner", id).commit())
        session.save(cipher.encrypt(response.toString().toByteArray()))
    }

    suspend fun login(activity: Context) {
        val nonce = UUID.randomUUID().toString()
        val hash = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(GOOGLE_WEB_CLIENT).setNonce(hash).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        withContext(Dispatchers.IO) {
            store(
                post(
                    "auth/v1/token?grant_type=id_token",
                    JSONObject().put("provider", "google").put("id_token", token).put("nonce", nonce),
                ),
            )
        }
    }

    private fun access(): String {
        val auth = JSONObject(String(cipher.decrypt(session.readFully())))
        check(auth.getJSONObject("user").getString("id") == prefs.getString("owner", null))
        if (auth.optLong("expires_at") > System.currentTimeMillis() / 1000 + 90) return auth.getString("access_token")
        val refreshed = post("auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", auth.getString("refresh_token")))
        store(refreshed)
        return refreshed.getString("access_token")
    }

    fun disconnect(delete: Boolean) {
        if (delete) {
            check(post("rest/v1/rpc/replay_delete", JSONObject(), access()).getBoolean("deleted"))
            check(prefs.edit().remove("owner").commit())
        } else {
            runCatching { post("auth/v1/logout", JSONObject(), access()) }
        }
        session.delete()
        cache.delete()
    }

    suspend fun sync(): Pair<Int, Int> {
        val token = access()
        val previous = runCatching { JSONObject(String(cache.readFully())) }.getOrElse { JSONObject() }
        val result =
            CloudLibrary(context).sync(previous) { base, patch ->
                post("rest/v1/rpc/replay_sync", JSONObject().put("base", base).put("patch", patch), token)
            }
        cache.save(result.toString().toByteArray())
        val entries = result.getJSONObject("entries")
        return entries.keys().asSequence().count { it.startsWith("w:") && !entries.getJSONObject(it).isNull("data") } to
            result.getInt("limit")
    }
}
