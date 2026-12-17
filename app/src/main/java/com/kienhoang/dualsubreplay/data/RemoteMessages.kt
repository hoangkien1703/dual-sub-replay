package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.util.Base64
import java.util.Locale

/**
 * Signed messages (owner pick 2026-12-08, [spec](docs/specs/2026-12-08-gmail-style-inbox.md)): the mailbox's
 * own messages, written in `remote-config/messages.json` and signed by the hand-run "Send messages" workflow
 * onto the `messages` branch. The app shows a message only when the project's key signed it, as plain text,
 * with at most [MAX_MESSAGE_LINKS] buttons that open only the project's own pages ([isAllowedMessageLink]).
 */
internal const val REMOTE_MESSAGES_URL = "https://raw.githubusercontent.com/$UPDATE_REPOSITORY/messages/messages.json"

/** The public half of the key in the `messages` environment (P-256, X.509 DER, base64). */
internal const val MESSAGES_PUBLIC_KEY =
    "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAExjh3VJbNbM+zU2xCoeQQTaCwe0RjeIOqwNaE7UMF23dZADltrPPkVd1SGwoDfgLvsvH2EGaW1NS+yheA40lpbg=="

internal const val MAX_REMOTE_MESSAGES_BYTES = 64 * 1024
internal const val MAX_MESSAGES = 20
internal const val MAX_MESSAGE_LINKS = 3
internal const val MAX_MESSAGE_TITLE = 100
internal const val MAX_MESSAGE_BODY = 1500
internal const val MAX_MESSAGE_LINK_LABEL = 30

private val MESSAGE_ID = Regex("^[a-z0-9-]{1,40}$")
private val LANGUAGE_KEY = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,4})?$")

/** A message's text in each language it was written in, keyed by tag (`en`, `vi`, `pt-BR`, `zh-CN`). */
internal typealias Texts = Map<String, String>

internal data class RemoteLink(
    val label: Texts,
    val url: String,
)

internal data class RemoteMessage(
    val id: String,
    val title: Texts,
    val body: Texts,
    val links: List<RemoteLink> = emptyList(),
    /** First and last day it shows, on the phone's own calendar; null is open-ended. */
    val fromDay: LocalDate? = null,
    val untilDay: LocalDate? = null,
    /** Last day it stays in the inbox, if earlier than [MAILBOX_KEEP_MS] after it arrived (owner OK 2026-12-08). */
    val keepUntilDay: LocalDate? = null,
    /** `github`, `play`, or null for both. */
    val build: String? = null,
    val minVersionCode: Long = 0,
    val maxVersionCode: Long = Long.MAX_VALUE,
    /**
     * A quiet message (owner ask 2026-12-10) shows as unread inside the inbox but puts no number on the
     * envelope and no dot on ☰, so it waits for the person to look.
     */
    val quiet: Boolean = false,
    /** The message as it was signed, kept on the phone so it stays after its days end. */
    val json: String = "",
)

/** A verified file: when it was signed (seconds), its messages, and ids taken back from every inbox. */
internal data class SignedMessages(
    val signedAtSeconds: Long,
    val messages: List<RemoteMessage>,
    val withdrawn: Set<String> = emptySet(),
)

internal fun messagesPublicKey(base64: String = MESSAGES_PUBLIC_KEY): PublicKey =
    KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(base64)))

/**
 * The messages in an envelope `{"schema":1,"payload":base64,"signature":base64}`, or null unless [key]
 * signed exactly that payload (SHA256withECDSA). Messages that break a rule are dropped one by one.
 */
internal fun verifiedMessages(
    envelope: String,
    key: PublicKey,
): SignedMessages? {
    val root = runCatching { JSONObject(envelope) }.getOrNull() ?: return null
    if (root.optInt("schema") != 1) return null
    val payload = runCatching { Base64.getDecoder().decode(root.optString("payload")) }.getOrNull() ?: return null
    val signature = runCatching { Base64.getDecoder().decode(root.optString("signature")) }.getOrNull() ?: return null
    val valid =
        runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payload)
                verify(signature)
            }
        }.getOrDefault(false)
    if (!valid) return null
    return parseSignedPayload(String(payload, Charsets.UTF_8))
}

internal fun parseSignedPayload(json: String): SignedMessages? {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    if (root.optInt("schema") != 1) return null
    val signedAt = root.optLong("signed_at", -1).takeIf { it > 0 } ?: return null
    val list = root.optJSONArray("messages") ?: JSONArray()
    val messages =
        (0 until list.length())
            .mapNotNull { list.optJSONObject(it)?.let(::parseRemoteMessage) }
            .distinctBy { it.id }
            .take(MAX_MESSAGES)
    val withdrawn =
        (root.optJSONArray("withdrawn") ?: JSONArray()).let { ids ->
            (0 until ids.length()).mapNotNull { ids.opt(it) as? String }
        }
    return SignedMessages(signedAt, messages, withdrawn.filter(MESSAGE_ID::matches).toSet())
}

internal fun parseRemoteMessage(item: JSONObject): RemoteMessage? {
    val id = item.optString("id").takeIf(MESSAGE_ID::matches) ?: return null
    val title = item.optJSONObject("title")?.texts(MAX_MESSAGE_TITLE) ?: return null
    val body = item.optJSONObject("body")?.texts(MAX_MESSAGE_BODY) ?: return null
    if ("en" !in title || "en" !in body) return null
    val linkList = item.optJSONArray("links") ?: JSONArray()
    if (linkList.length() > MAX_MESSAGE_LINKS) return null
    val links =
        (0 until linkList.length()).map { index ->
            val link = linkList.optJSONObject(index) ?: return null
            val label = link.optJSONObject("label")?.texts(MAX_MESSAGE_LINK_LABEL)?.takeIf { "en" in it } ?: return null
            val url = link.optString("url").takeIf(::isAllowedMessageLink) ?: return null
            RemoteLink(label, url)
        }
    val fromDay = item.day("from") ?: return null
    val untilDay = item.day("until") ?: return null
    val keepUntilDay = item.day("keep_until") ?: return null
    val build = item.optString("build", "").ifEmpty { null }
    if (build != null && build != "github" && build != "play") return null
    return RemoteMessage(
        id = id,
        title = title,
        body = body,
        links = links,
        fromDay = fromDay.getOrNull(),
        untilDay = untilDay.getOrNull(),
        keepUntilDay = keepUntilDay.getOrNull(),
        build = build,
        minVersionCode = item.optLong("min_version_code", 0),
        maxVersionCode = item.optLong("max_version_code", Long.MAX_VALUE),
        quiet = item.optBoolean("quiet", false),
        json = item.toString(),
    )
}

/** Success(null) when the field is missing, failure when it is there but not a `YYYY-MM-DD` date. */
private fun JSONObject.day(name: String): Result<LocalDate?>? {
    if (!has(name)) return Result.success(null)
    return runCatching { LocalDate.parse(optString(name)) }.getOrNull()?.let { Result.success(it) }
}

/** Every value is non-blank plain text no longer than [max]; one bad language drops the whole field. */
private fun JSONObject.texts(max: Int): Texts? {
    val result = mutableMapOf<String, String>()
    for (key in keys()) {
        val value = opt(key) as? String ?: return null
        if (!LANGUAGE_KEY.matches(key) || value.isBlank() || value.length > max) return null
        result[key] = value.trim()
    }
    return result.takeIf { it.isNotEmpty() }
}

/**
 * Only the project's own pages: the GitHub repository, the website, the Play app (either build) or its
 * closed test, the testers group, and the official Discord invite. Always https, no other port, no user info.
 */
internal fun isAllowedMessageLink(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port != -1) return false
    val path = uri.path.orEmpty()
    return when (uri.host) {
        "github.com" -> path == "/$UPDATE_REPOSITORY" || path.startsWith("/$UPDATE_REPOSITORY/")
        "hoangkien1703.github.io" -> path == "/dual-sub-replay" || path.startsWith("/dual-sub-replay/")
        "play.google.com" ->
            path.startsWith("/apps/testing/$OFFICIAL_APPLICATION_ID") ||
                (path == "/store/apps/details" && uri.query.orEmpty().startsWith("id=$OFFICIAL_APPLICATION_ID"))
        "groups.google.com" -> path == "/g/dualsub-replay-testers" || path.startsWith("/g/dualsub-replay-testers/")
        "discord.gg" -> path == "/qgcYvwvEw6" && uri.rawQuery == null && uri.rawFragment == null
        else -> false
    }
}

/**
 * The messages that arrive today in this build: `from`..`until` is when a message can arrive (both days
 * included); once it has arrived it stays like any other ([MAILBOX_KEEP_MS] or until deleted).
 */
internal fun availableRemoteMessages(
    messages: List<RemoteMessage>,
    today: LocalDate,
    versionCode: Long,
    playBuild: Boolean = IS_PLAY_BUILD,
): List<RemoteMessage> =
    messages.filter { message ->
        (message.fromDay == null || !today.isBefore(message.fromDay)) &&
            (message.untilDay == null || !today.isAfter(message.untilDay)) &&
            !message.keptPast(today) &&
            versionCode in message.minVersionCode..message.maxVersionCode &&
            (message.build == null || message.build == (if (playBuild) "play" else "github"))
    }

/** True once [today] is after the message's `keep_until` day: it leaves the inbox. */
internal fun RemoteMessage.keptPast(today: LocalDate): Boolean = keepUntilDay != null && today.isAfter(keepUntilDay)

/** The text for [locale]: its language and region (`pt-BR`), then its language, then English. */
internal fun Texts.forLocale(locale: Locale): String {
    val language = if (locale.language == "in") "id" else locale.language
    return this["$language-${locale.country}"] ?: this[language] ?: this.getValue("en")
}

/** The verified file; null until the saved copy has been read, so the mailbox waits for it at start. */
internal object RemoteMessageState {
    private val mutableMessages = MutableStateFlow<SignedMessages?>(null)
    val messages: StateFlow<SignedMessages?> = mutableMessages.asStateFlow()

    fun set(messages: SignedMessages) {
        mutableMessages.value = messages
    }
}
