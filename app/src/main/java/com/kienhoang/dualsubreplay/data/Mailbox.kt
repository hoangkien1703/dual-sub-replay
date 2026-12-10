package com.kienhoang.dualsubreplay.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.LocalDate

/**
 * Messages from the project in the menu's mailbox, an inbox like Gmail's (owner requests 2026-12-01 and
 * 2026-12-08, [spec](docs/specs/2026-12-08-gmail-style-inbox.md)): each message is read on its own page,
 * stays bold until it is opened, and can be deleted for good.
 *
 * Two kinds arrive: messages built into the app ([AppMessage], text in `strings_mailbox.xml`, turned on by the
 * switches file), and signed messages from the `messages` branch ([RemoteMessage], ids saved with [REMOTE_ID_PREFIX]).
 */
internal enum class AppMessage(
    val id: String,
    /** Shown only in the GitHub build: the Play build never invites people to Play or links GitHub extras. */
    val gitHubBuildOnly: Boolean = false,
) {
    PLAY_TESTERS("play_testers", gitHubBuildOnly = true),
}

/** The Google Group that the Play closed test is open to: people join it before the test. */
internal const val PLAY_TEST_GROUP_URL = "https://groups.google.com/g/dualsub-replay-testers"

/** The Play closed test's join page. */
internal const val PLAY_TEST_JOIN_URL = "https://play.google.com/apps/testing/$PLAY_APPLICATION_ID"

/** The GitHub Discussion where Play testers talk and find the guide. */
internal const val PLAY_TEST_DISCUSSION_URL = "https://github.com/$UPDATE_REPOSITORY/discussions/259"

/** How long a message stays in the mailbox after it arrived, unless it is deleted (owner rule 2026-12-08: 6 months). */
internal const val MAILBOX_KEEP_MS = 180L * 24 * 60 * 60 * 1000

/** How long a deleted message is remembered, so it doesn't come back while it is still being sent. */
internal const val MAILBOX_DELETED_KEEP_MS = 400L * 24 * 60 * 60 * 1000

/**
 * Settings → Updates & messages → Messages from us (owner request 2026-12-09), on by default. Off, no new
 * message arrives and nothing shows as new; the ones already in the inbox stay until they are deleted.
 */
internal const val MESSAGES_FROM_US_PREFERENCE = "messages_from_us"

/** Saved ids of signed messages start with this, so they never clash with a built-in one. */
internal const val REMOTE_ID_PREFIX = "r."

/** A message in the mailbox, by id, and when it first arrived. */
internal data class MailboxEntry(
    val id: String,
    val receivedAtMs: Long,
)

/** The messages this build may show, from the ids the switches name. */
internal fun messagesForBuild(
    messages: List<AppMessage>,
    playBuild: Boolean = IS_PLAY_BUILD,
): List<AppMessage> = messages.filter { !(playBuild && it.gitHubBuildOnly) }

internal fun builtInMessage(id: String): AppMessage? = AppMessage.entries.firstOrNull { it.id == id }

private val SAVED_ID = Regex("^[A-Za-z0-9_.-]{1,48}$")

/** Saved as `id@ms` entries separated by `;`; broken entries are dropped. */
internal fun decodeMailbox(saved: String?): List<MailboxEntry> =
    saved
        .orEmpty()
        .split(';')
        .mapNotNull { part ->
            val id = part.substringBefore('@', "").takeIf(SAVED_ID::matches) ?: return@mapNotNull null
            val time = part.substringAfter('@', "").toLongOrNull() ?: return@mapNotNull null
            MailboxEntry(id, time)
        }.distinctBy { it.id }

internal fun encodeMailbox(entries: List<MailboxEntry>): String = entries.joinToString(";") { "${it.id}@${it.receivedAtMs}" }

/**
 * The mailbox when [current] are the messages on offer at [nowMs]: a new one arrives now, one still on offer
 * keeps its arrival time, one no longer on offer (its arrival days are over, or the switches stopped listing it)
 * stays for [MAILBOX_KEEP_MS] after it arrived while its text is known ([hasText]), and a [deleted] one never
 * shows. Newest first.
 */
internal fun updatedMailbox(
    saved: List<MailboxEntry>,
    current: List<String>,
    deleted: Set<String>,
    nowMs: Long,
    hasText: (String) -> Boolean = { builtInMessage(it) != null },
): List<MailboxEntry> {
    val kept =
        saved.filter { entry ->
            entry.id !in deleted &&
                (entry.id in current || (hasText(entry.id) && nowMs - entry.receivedAtMs < MAILBOX_KEEP_MS))
        }
    val arrived = current.filter { id -> id !in deleted && kept.none { it.id == id } }.map { MailboxEntry(it, nowMs) }
    return (arrived + kept).sortedByDescending { it.receivedAtMs }
}

/**
 * The read ids the first time this version runs: the old mailbox only knew when it was last opened, and
 * everything that arrived by then had been seen.
 */
internal fun migratedReadIds(
    entries: List<MailboxEntry>,
    lastOpenedMs: Long,
): Set<String> = entries.filter { it.receivedAtMs <= lastOpenedMs }.map { it.id }.toSet()

/** Deleted ids older than [MAILBOX_DELETED_KEEP_MS] are forgotten. */
internal fun keptDeleted(
    deleted: List<MailboxEntry>,
    nowMs: Long,
): List<MailboxEntry> = deleted.filter { nowMs - it.receivedAtMs < MAILBOX_DELETED_KEEP_MS }

private const val MAILBOX_PREFERENCES = "mailbox"
private const val MAILBOX_ENTRIES_KEY = "entries"
private const val MAILBOX_OPENED_KEY = "last_opened"
private const val MAILBOX_READ_KEY = "read"
private const val MAILBOX_DELETED_KEY = "deleted"
private const val MAILBOX_SIGNED_KEY = "signed"

/**
 * What the menu shows: the messages, newest first, which are still unread, and the signed ones' text by
 * entry id. A quiet signed message counts as unread inside the inbox only ([unreadCount] leaves it out).
 */
internal data class Mailbox(
    val entries: List<MailboxEntry> = emptyList(),
    val unreadIds: Set<String> = emptySet(),
    val signed: Map<String, RemoteMessage> = emptyMap(),
    /** Messages from us is off: no number on the envelope and no dot on ☰. */
    val muted: Boolean = false,
) {
    val unreadCount: Int get() = if (muted) 0 else entries.count { it.id in unreadIds && signed[it.id]?.quiet != true }
    val unread: Boolean get() = unreadCount > 0
}

/**
 * The saved mailbox, in its own preferences file so Reset all settings keeps it. Updated whenever the
 * messages on offer change, and every hour while the app is open (start and end dates).
 */
internal object MailboxState {
    private val mutableMailbox = MutableStateFlow(Mailbox())
    val mailbox: StateFlow<Mailbox> = mutableMailbox.asStateFlow()

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences(MAILBOX_PREFERENCES, Context.MODE_PRIVATE)

    /**
     * [current] are the ids on offer now: built-in ids and [REMOTE_ID_PREFIX] + the id of each signed message in
     * [offered]. The text of a signed message is saved when it arrives, so it stays after its days end;
     * [withdrawn] signed ids leave every inbox, and so does a signed message after its `keep_until` day.
     */
    @Synchronized
    fun update(
        context: Context,
        current: List<String>,
        offered: List<RemoteMessage> = emptyList(),
        withdrawn: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val preferences = preferences(context)
        val saved = preferences.getString(MAILBOX_ENTRIES_KEY, null)
        val deleted = keptDeleted(decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)), nowMs)
        val signed = savedSigned(preferences.getString(MAILBOX_SIGNED_KEY, null)) + offered.associateBy { REMOTE_ID_PREFIX + it.id }
        val today = LocalDate.now()
        val ended = signed.filterValues { it.keptPast(today) }.keys
        val gone = deleted.map { it.id }.toSet() + withdrawn.map { REMOTE_ID_PREFIX + it } + ended
        val entries =
            updatedMailbox(decodeMailbox(saved), current, gone, nowMs) { id ->
                builtInMessage(id) != null || id in signed
            }
        val kept = signed.filterKeys { id -> entries.any { it.id == id } }
        val read =
            if (preferences.contains(MAILBOX_READ_KEY)) {
                readIds(preferences.getString(MAILBOX_READ_KEY, null))
            } else {
                migratedReadIds(decodeMailbox(saved), preferences.getLong(MAILBOX_OPENED_KEY, 0))
            }.filter { id -> entries.any { it.id == id } }.toSet()
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .putString(MAILBOX_READ_KEY, read.joinToString(";"))
            .putString(MAILBOX_SIGNED_KEY, JSONObject(kept.mapValues { it.value.json }).toString())
            .remove(MAILBOX_OPENED_KEY)
            .apply()
        mutableMailbox.value = Mailbox(entries, entries.map { it.id }.toSet() - read, kept, mutableMailbox.value.muted)
    }

    /** Messages from us turned off ([muted]) or back on. */
    fun setMuted(muted: Boolean) {
        mutableMailbox.value = mutableMailbox.value.copy(muted = muted)
    }

    private fun savedSigned(saved: String?): Map<String, RemoteMessage> {
        val root = saved?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyMap()
        return root
            .keys()
            .asSequence()
            .mapNotNull { id ->
                val message = runCatching { parseRemoteMessage(JSONObject(root.getString(id))) }.getOrNull()
                message?.let { id to it }
            }.toMap()
    }

    @Synchronized
    fun markRead(
        context: Context,
        id: String,
    ) {
        val mailbox = mutableMailbox.value
        if (id !in mailbox.unreadIds) return
        val preferences = preferences(context)
        val read = readIds(preferences.getString(MAILBOX_READ_KEY, null)) + id
        preferences.edit().putString(MAILBOX_READ_KEY, read.joinToString(";")).apply()
        mutableMailbox.value = mailbox.copy(unreadIds = mailbox.unreadIds - id)
    }

    /** Deletes [entry] for good; [restore] brings it back while the Undo bar shows. */
    @Synchronized
    fun delete(
        context: Context,
        entry: MailboxEntry,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val mailbox = mutableMailbox.value
        val entries = mailbox.entries.filter { it.id != entry.id }
        val preferences = preferences(context)
        val deleted =
            decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)).filter { it.id != entry.id } + MailboxEntry(entry.id, nowMs)
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .apply()
        mutableMailbox.value = mailbox.copy(entries = entries)
    }

    @Synchronized
    fun restore(
        context: Context,
        entry: MailboxEntry,
    ) {
        val mailbox = mutableMailbox.value
        if (mailbox.entries.any { it.id == entry.id }) return
        val entries = (mailbox.entries + entry).sortedByDescending { it.receivedAtMs }
        val preferences = preferences(context)
        val deleted = decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)).filter { it.id != entry.id }
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .apply()
        mutableMailbox.value = mailbox.copy(entries = entries)
    }

    private fun readIds(saved: String?): Set<String> =
        saved
            .orEmpty()
            .split(';')
            .filter { it.isNotEmpty() }
            .toSet()
}
