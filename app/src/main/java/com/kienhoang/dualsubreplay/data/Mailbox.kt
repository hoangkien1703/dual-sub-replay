package com.kienhoang.dualsubreplay.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Messages from the project (owner request 2026-12-01): the menu's mail icon lists them, newest first.
 * The switches file only names which ones are on (`"messages"`); their text and links are in the app,
 * like the notices, so the file can never carry words or addresses of its own.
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

/** How long a message stays in the mailbox after the switches file last listed it. */
internal const val MAILBOX_KEEP_MS = 180L * 24 * 60 * 60 * 1000

/** A message the app received, and when it first arrived. */
internal data class MailboxEntry(
    val message: AppMessage,
    val receivedAtMs: Long,
)

/** The messages this build may show, from the ids the switches name. */
internal fun messagesForBuild(
    messages: List<AppMessage>,
    playBuild: Boolean = IS_PLAY_BUILD,
): List<AppMessage> = messages.filter { !(playBuild && it.gitHubBuildOnly) }

/** Saved as `id@ms` entries separated by `;`; unknown ids and broken entries are dropped. */
internal fun decodeMailbox(saved: String?): List<MailboxEntry> =
    saved
        .orEmpty()
        .split(';')
        .mapNotNull { part ->
            val id = part.substringBefore('@', "")
            val time = part.substringAfter('@', "").toLongOrNull() ?: return@mapNotNull null
            AppMessage.entries.firstOrNull { it.id == id }?.let { MailboxEntry(it, time) }
        }.distinctBy { it.message }

internal fun encodeMailbox(entries: List<MailboxEntry>): String = entries.joinToString(";") { "${it.message.id}@${it.receivedAtMs}" }

/**
 * The mailbox after the switches listed [current] at [nowMs]: a new message arrives now, one still
 * listed keeps its arrival time, and one no longer listed stays for [MAILBOX_KEEP_MS] after it arrived.
 * Newest first.
 */
internal fun updatedMailbox(
    saved: List<MailboxEntry>,
    current: List<AppMessage>,
    nowMs: Long,
): List<MailboxEntry> {
    val kept = saved.filter { it.message in current || nowMs - it.receivedAtMs < MAILBOX_KEEP_MS }
    val arrived = current.filter { message -> kept.none { it.message == message } }.map { MailboxEntry(it, nowMs) }
    return (arrived + kept).sortedByDescending { it.receivedAtMs }
}

/** True while a message arrived after the mailbox was last opened. */
internal fun mailboxHasUnread(
    entries: List<MailboxEntry>,
    lastOpenedMs: Long,
): Boolean = entries.any { it.receivedAtMs > lastOpenedMs }

private const val MAILBOX_PREFERENCES = "mailbox"
private const val MAILBOX_ENTRIES_KEY = "entries"
private const val MAILBOX_OPENED_KEY = "last_opened"

/** What the menu shows: the messages, newest first, and whether one is new. */
internal data class Mailbox(
    val entries: List<MailboxEntry> = emptyList(),
    val unread: Boolean = false,
)

/**
 * The saved mailbox, in its own preferences file so Reset all settings keeps it. Updated from the
 * switches each time they change; opening the mailbox marks everything read.
 */
internal object MailboxState {
    private val mutableMailbox = MutableStateFlow(Mailbox())
    val mailbox: StateFlow<Mailbox> = mutableMailbox.asStateFlow()

    fun update(
        context: Context,
        current: List<AppMessage>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val preferences = context.applicationContext.getSharedPreferences(MAILBOX_PREFERENCES, Context.MODE_PRIVATE)
        val saved = preferences.getString(MAILBOX_ENTRIES_KEY, null)
        val entries = updatedMailbox(decodeMailbox(saved), messagesForBuild(current), nowMs)
        val encoded = encodeMailbox(entries)
        if (encoded != saved.orEmpty()) preferences.edit().putString(MAILBOX_ENTRIES_KEY, encoded).apply()
        mutableMailbox.value = Mailbox(entries, mailboxHasUnread(entries, preferences.getLong(MAILBOX_OPENED_KEY, 0)))
    }

    fun markRead(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        context.applicationContext
            .getSharedPreferences(MAILBOX_PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putLong(MAILBOX_OPENED_KEY, nowMs)
            .apply()
        mutableMailbox.value = mutableMailbox.value.copy(unread = false)
    }
}
