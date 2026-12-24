package com.kienhoang.dualsubreplay.update

import android.content.Context
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.data.MAX_REMOTE_MESSAGES_BYTES
import com.kienhoang.dualsubreplay.data.MAX_REMOTE_SWITCHES_BYTES
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.REMOTE_MESSAGES_URL
import com.kienhoang.dualsubreplay.data.REMOTE_SWITCHES_HOST
import com.kienhoang.dualsubreplay.data.REMOTE_SWITCHES_URL
import com.kienhoang.dualsubreplay.data.RemoteMessageState
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.data.ResponseLimitExceededException
import com.kienhoang.dualsubreplay.data.SignedMessages
import com.kienhoang.dualsubreplay.data.messagesPublicKey
import com.kienhoang.dualsubreplay.data.parseRemoteSwitches
import com.kienhoang.dualsubreplay.data.readUtf8WithLimit
import com.kienhoang.dualsubreplay.data.usableRemoteSwitches
import com.kienhoang.dualsubreplay.data.verifiedMessages
import com.kienhoang.dualsubreplay.translation.GoogleEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Its own preferences file: Reset all settings never clears the switches. */
private const val REMOTE_SWITCH_PREFERENCES = "remote_switches"
private const val SAVED_JSON_KEY = "json"
private const val SAVED_AT_KEY = "saved_at"
private const val LAST_CHECK_KEY = "last_check"
private const val MESSAGES_JSON_KEY = "messages_json"
private const val MESSAGES_SIGNED_AT_KEY = "messages_signed_at"

/** The `messages` branch doesn't exist until the first message is sent. */
private class NoMessagesYet : IOException("No messages file")

/**
 * Reads `remote-config/switches.json` when the app opens, at most once an hour (owner decision
 * 2026-12-08, so a feature that crashes can be turned off quickly), while Tell me about new versions
 * is on (owner decision 2026-10-30). The request carries no cookies or identifiers; the saved copy is used for up
 * to 30 days, so a phone that stays offline goes back to the app's own behaviour.
 *
 * The same check reads the signed messages file ([REMOTE_MESSAGES_URL], owner pick 2026-12-08): only a file the
 * project's key signed is kept, and never one signed before the saved one. [MainActivity] calls [onAppStarted]
 * again every hour while the app stays open.
 */
internal object RemoteSwitchFetcher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val client by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    private val knownAddresses = GoogleEndpoint.entries.map { it.name }

    fun onAppStarted(context: Context) {
        val app = context.applicationContext
        val preferences = app.getSharedPreferences(REMOTE_SWITCH_PREFERENCES, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        apply(usableRemoteSwitches(preferences.getString(SAVED_JSON_KEY, null), preferences.getLong(SAVED_AT_KEY, 0), now))
        if (RemoteMessageState.messages.value == null) applyMessages(preferences.getString(MESSAGES_JSON_KEY, null))
        if (!AppUpdater.remindersEnabled(app) || job?.isActive == true) return
        if (!isRemoteSwitchCheckDue(preferences.getLong(LAST_CHECK_KEY, 0), now)) return
        preferences.edit().putLong(LAST_CHECK_KEY, now).apply()
        job =
            scope.launch {
                try {
                    val json = fetch(REMOTE_SWITCHES_URL, MAX_REMOTE_SWITCHES_BYTES)
                    preferences
                        .edit()
                        .putString(SAVED_JSON_KEY, json)
                        .putLong(SAVED_AT_KEY, System.currentTimeMillis())
                        .apply()
                    apply(json)
                } catch (error: IOException) {
                    ProblemLog.record(ProblemArea.REMOTE_SWITCHES, error.javaClass.simpleName)
                }
                // Messages from us off: the app doesn't ask for them at all.
                val settings = app.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
                if (!settings.getBoolean(MESSAGES_FROM_US_PREFERENCE, true)) return@launch
                try {
                    val envelope = fetch(REMOTE_MESSAGES_URL, MAX_REMOTE_MESSAGES_BYTES)
                    val signed = verifiedMessages(envelope, messagesPublicKey()) ?: throw IOException("Messages not signed")
                    if (signed.signedAtSeconds < preferences.getLong(MESSAGES_SIGNED_AT_KEY, 0)) throw IOException("Older messages")
                    preferences
                        .edit()
                        .putString(MESSAGES_JSON_KEY, envelope)
                        .putLong(MESSAGES_SIGNED_AT_KEY, signed.signedAtSeconds)
                        .apply()
                    RemoteMessageState.set(signed)
                } catch (_: NoMessagesYet) {
                    // Nothing sent yet: the mailbox keeps only the app's own messages.
                } catch (error: IOException) {
                    ProblemLog.record(ProblemArea.REMOTE_SWITCHES, "Messages ${error.javaClass.simpleName}")
                }
            }
    }

    private fun applyMessages(envelope: String?) {
        val signed = envelope?.let { runCatching { verifiedMessages(it, messagesPublicKey()) }.getOrNull() }
        RemoteMessageState.set(signed ?: SignedMessages(0, emptyList()))
    }

    private fun apply(json: String?) {
        RemoteSwitchState.set(
            if (json == null) {
                RemoteSwitches()
            } else {
                parseRemoteSwitches(json, BuildConfig.VERSION_CODE.toLong(), knownAddresses)
            },
        )
    }

    /** One small text file from the project's own repository; the Explore list is read the same way. */
    internal fun fetch(
        url: String,
        maxBytes: Int,
    ): String {
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", "DualSub-Replay/${BuildConfig.VERSION_NAME}")
                .build()
        if (request.url.host != REMOTE_SWITCHES_HOST || !request.url.isHttps) throw IOException("Not the switches address")
        client.newCall(request).execute().use { response ->
            if (response.code == 404 && url == REMOTE_MESSAGES_URL) throw NoMessagesYet()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty reply")
            return try {
                body.byteStream().use { readUtf8WithLimit(it, maxBytes) }
            } catch (_: ResponseLimitExceededException) {
                throw IOException("Reply too large")
            }
        }
    }
}
