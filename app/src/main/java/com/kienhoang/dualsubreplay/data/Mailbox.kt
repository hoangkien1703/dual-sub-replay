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
 * stays bold until it is opened (or is marked unread again), and goes to Trash when deleted. The number on the envelope
 * and the dot on ☰ count only messages that arrived since the inbox was last opened, so a look at the list clears
 * them (owner request 2026-12-14, [spec](docs/specs/2026-12-14-mailbox-seen-and-mark-all-read.md)). Trash empties itself
 * after [MAILBOX_TRASH_KEEP_MS], or sooner with Delete forever (owner request 2026-12-10,
 * [spec](docs/specs/2026-12-10-inbox-long-press-and-trash.md)).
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

/** How long a message stays in Trash before it is deleted for good (owner request 2026-12-10: 7 days). */
internal const val MAILBOX_TRASH_KEEP_MS = 7L * 24 * 60 * 60 * 1000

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

/**
 * Built-in messages the switches no longer list: they leave every inbox, the ones that already arrived too (owner
 * request 2026-12-25), as a signed one does once a later file lists it under `withdrawn`.
 */
internal fun withdrawnBuiltIn(listed: List<AppMessage>): Set<String> = (AppMessage.entries - listed.toSet()).mapTo(mutableSetOf()) { it.id }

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
 * keeps its arrival time, one no longer on offer (its arrival days are over, or Messages from us is off) stays for
 * [MAILBOX_KEEP_MS] after it arrived while its text is known ([hasText]), and a [deleted] or withdrawn one never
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

/**
 * Trash at [nowMs]: only messages still in the mailbox ([entryIds]), and none moved there [MAILBOX_TRASH_KEEP_MS] or
 * more ago (those are deleted for good). Saved as [MailboxEntry]s whose time is when each went to Trash.
 */
internal fun keptTrash(
    trash: List<MailboxEntry>,
    entryIds: Set<String>,
    nowMs: Long,
): List<MailboxEntry> = trash.filter { it.id in entryIds && nowMs - it.receivedAtMs < MAILBOX_TRASH_KEEP_MS }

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
private const val MAILBOX_TRASH_KEY = "trash"
private const val MAILBOX_SEEN_KEY = "seen"

/**
 * What the menu shows: the messages, newest first, which are still unread, and the signed ones' text by
 * entry id. A quiet signed message counts as unread inside the inbox only ([newCount] leaves it out).
 * [entries] holds Trash too: [trashedAtMs] says which are there and since when. [seenIds] are the messages that
 * were in the list when the inbox was last open: they stay bold while unread, but add nothing to [newCount].
 */
internal data class Mailbox(
    val entries: List<MailboxEntry> = emptyList(),
    val unreadIds: Set<String> = emptySet(),
    val signed: Map<String, RemoteMessage> = emptyMap(),
    /** Messages from us is off: no number on the envelope and no dot on ☰. */
    val muted: Boolean = false,
    /** Messages in Trash, by id, and when each went there. */
    val trashedAtMs: Map<String, Long> = emptyMap(),
    /** Messages listed when the inbox was last open. */
    val seenIds: Set<String> = emptySet(),
) {
    /** The inbox: every message not in Trash, newest first. */
    val inbox: List<MailboxEntry> get() = entries.filter { it.id !in trashedAtMs }

    /** Trash, most recently deleted first. */
    val trash: List<MailboxEntry> get() = entries.filter { it.id in trashedAtMs }.sortedByDescending { trashedAtMs[it.id] }

    /** Unread messages in the inbox, quiet ones too: what Mark all as read would change. */
    val unreadInInbox: List<MailboxEntry> get() = inbox.filter { it.id in unreadIds }

    /** The number on the envelope: unread messages that came after the inbox was last opened. */
    val newCount: Int
        get() = if (muted) 0 else unreadInInbox.count { it.id !in seenIds && signed[it.id]?.quiet != true }

    /** The dot on ☰. */
    val hasNew: Boolean get() = newCount > 0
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
     * [withdrawn] signed ids and [withdrawnBuiltIn] ids leave every inbox, and so does a signed message after its
     * `keep_until` day.
     */
    @Synchronized
    fun update(
        context: Context,
        current: List<String>,
        offered: List<RemoteMessage> = emptyList(),
        withdrawn: Set<String> = emptySet(),
        withdrawnBuiltIn: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val preferences = preferences(context)
        val saved = preferences.getString(MAILBOX_ENTRIES_KEY, null)
        val savedTrash = decodeMailbox(preferences.getString(MAILBOX_TRASH_KEY, null))
        // A week in Trash, and a message is deleted for good.
        val emptied = savedTrash.filter { nowMs - it.receivedAtMs >= MAILBOX_TRASH_KEEP_MS }.map { MailboxEntry(it.id, nowMs) }
        val deleted =
            keptDeleted(
                decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)).filter { old ->
                    emptied.none { it.id == old.id }
                } + emptied,
                nowMs,
            )
        val signed = savedSigned(preferences.getString(MAILBOX_SIGNED_KEY, null)) + offered.associateBy { REMOTE_ID_PREFIX + it.id }
        val today = LocalDate.now()
        val ended = signed.filterValues { it.keptPast(today) }.keys
        val gone = deleted.map { it.id }.toSet() + withdrawn.map { REMOTE_ID_PREFIX + it } + withdrawnBuiltIn + ended
        val entries =
            updatedMailbox(decodeMailbox(saved), current, gone, nowMs) { id ->
                builtInMessage(id) != null || id in signed
            }
        val kept = signed.filterKeys { id -> entries.any { it.id == id } }
        val trash = keptTrash(savedTrash, entries.map { it.id }.toSet(), nowMs)
        val read =
            if (preferences.contains(MAILBOX_READ_KEY)) {
                readIds(preferences.getString(MAILBOX_READ_KEY, null))
            } else {
                migratedReadIds(decodeMailbox(saved), preferences.getLong(MAILBOX_OPENED_KEY, 0))
            }.filter { id -> entries.any { it.id == id } }.toSet()
        // Before this version nothing was marked seen: unread messages keep the dot until the inbox is opened once.
        val seen = savedIds(preferences.getString(MAILBOX_SEEN_KEY, null)).filter { id -> entries.any { it.id == id } }.toSet()
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_SEEN_KEY, seen.joinToString(";"))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .putString(MAILBOX_READ_KEY, read.joinToString(";"))
            .putString(MAILBOX_SIGNED_KEY, JSONObject(kept.mapValues { it.value.json }).toString())
            .putString(MAILBOX_TRASH_KEY, encodeMailbox(trash))
            .remove(MAILBOX_OPENED_KEY)
            .apply()
        mutableMailbox.value =
            Mailbox(
                entries,
                entries.map { it.id }.toSet() - read,
                kept,
                mutableMailbox.value.muted,
                trash.associate {
                    it.id to
                        it.receivedAtMs
                },
                seen,
            )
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

    /** Marks [id] read ([read] true) or unread again. */
    @Synchronized
    fun setRead(
        context: Context,
        id: String,
        read: Boolean = true,
    ) {
        val mailbox = mutableMailbox.value
        if (mailbox.entries.none { it.id == id } || (id !in mailbox.unreadIds) == read) return
        val preferences = preferences(context)
        val saved = readIds(preferences.getString(MAILBOX_READ_KEY, null))
        preferences.edit().putString(MAILBOX_READ_KEY, (if (read) saved + id else saved - id).joinToString(";")).apply()
        mutableMailbox.value = mailbox.copy(unreadIds = if (read) mailbox.unreadIds - id else mailbox.unreadIds + id)
    }

    /**
     * The inbox is open: every message in it now counts as seen, so the envelope's number and the dot on ☰ go,
     * while each unread message stays bold until it is opened (owner request 2026-12-14).
     */
    @Synchronized
    fun markSeen(context: Context) {
        val mailbox = mutableMailbox.value
        val ids = mailbox.entries.map { it.id }.toSet()
        if (mailbox.seenIds.containsAll(ids)) return
        preferences(context).edit().putString(MAILBOX_SEEN_KEY, ids.joinToString(";")).apply()
        mutableMailbox.value = mailbox.copy(seenIds = ids)
    }

    /** Mark all as read: every message in the inbox (not Trash) is read, and so seen. */
    @Synchronized
    fun markAllRead(context: Context) {
        val mailbox = mutableMailbox.value
        val ids = mailbox.unreadInInbox.map { it.id }.toSet()
        if (ids.isEmpty()) return
        val preferences = preferences(context)
        val read = readIds(preferences.getString(MAILBOX_READ_KEY, null)) + ids
        val seen = mailbox.seenIds + ids
        preferences
            .edit()
            .putString(MAILBOX_READ_KEY, read.joinToString(";"))
            .putString(MAILBOX_SEEN_KEY, seen.joinToString(";"))
            .apply()
        mutableMailbox.value = mailbox.copy(unreadIds = mailbox.unreadIds - ids, seenIds = seen)
    }

    /** Moves [id] to Trash ([trashed] true, for a week) or back to the inbox. */
    @Synchronized
    fun setTrashed(
        context: Context,
        id: String,
        trashed: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val mailbox = mutableMailbox.value
        if (mailbox.entries.none { it.id == id } || (id in mailbox.trashedAtMs) == trashed) return
        val trash = if (trashed) mailbox.trashedAtMs + (id to nowMs) else mailbox.trashedAtMs - id
        saveTrash(context, trash)
        mutableMailbox.value = mailbox.copy(trashedAtMs = trash)
    }

    /** What [deleteForever] removed, so Undo can put it back where it was. */
    data class Removed(
        val entries: List<MailboxEntry>,
        val trashedAtMs: Map<String, Long>,
    )

    /** Deletes [ids] for good: they leave the inbox and Trash and never come back while still sent. */
    @Synchronized
    fun deleteForever(
        context: Context,
        ids: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Removed {
        val mailbox = mutableMailbox.value
        val removed = Removed(mailbox.entries.filter { it.id in ids }, mailbox.trashedAtMs.filterKeys { it in ids })
        val entries = mailbox.entries.filter { it.id !in ids }
        val trash = mailbox.trashedAtMs - ids
        val preferences = preferences(context)
        val deleted =
            decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)).filter { it.id !in ids } +
                removed.entries.map { MailboxEntry(it.id, nowMs) }
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .putString(MAILBOX_TRASH_KEY, encodeTrash(trash))
            .apply()
        mutableMailbox.value = mailbox.copy(entries = entries, trashedAtMs = trash)
        return removed
    }

    /** Undo for [deleteForever]: the messages come back as they were. */
    @Synchronized
    fun undoDelete(
        context: Context,
        removed: Removed,
    ) {
        val mailbox = mutableMailbox.value
        val back = removed.entries.filter { entry -> mailbox.entries.none { it.id == entry.id } }
        if (back.isEmpty()) return
        val ids = back.map { it.id }.toSet()
        val entries = (mailbox.entries + back).sortedByDescending { it.receivedAtMs }
        val trash = mailbox.trashedAtMs + removed.trashedAtMs.filterKeys { it in ids }
        val preferences = preferences(context)
        val deleted = decodeMailbox(preferences.getString(MAILBOX_DELETED_KEY, null)).filter { it.id !in ids }
        preferences
            .edit()
            .putString(MAILBOX_ENTRIES_KEY, encodeMailbox(entries))
            .putString(MAILBOX_DELETED_KEY, encodeMailbox(deleted))
            .putString(MAILBOX_TRASH_KEY, encodeTrash(trash))
            .apply()
        mutableMailbox.value = mailbox.copy(entries = entries, trashedAtMs = trash)
    }

    private fun saveTrash(
        context: Context,
        trash: Map<String, Long>,
    ) {
        preferences(context).edit().putString(MAILBOX_TRASH_KEY, encodeTrash(trash)).apply()
    }

    private fun encodeTrash(trash: Map<String, Long>): String = encodeMailbox(trash.map { (id, ms) -> MailboxEntry(id, ms) })

    private fun readIds(saved: String?): Set<String> = savedIds(saved)

    private fun savedIds(saved: String?): Set<String> =
        saved
            .orEmpty()
            .split(';')
            .filter { it.isNotEmpty() }
            .toSet()
}
