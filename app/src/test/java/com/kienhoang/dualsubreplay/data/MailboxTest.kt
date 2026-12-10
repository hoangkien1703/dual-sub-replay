package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailboxTest {
    private val day = 24L * 60 * 60 * 1000
    private val christmas = REMOTE_ID_PREFIX + "christmas-2026"

    @Test
    fun thePlayBuildNeverShowsTheTesterInvite() {
        assertEquals(emptyList<AppMessage>(), messagesForBuild(listOf(AppMessage.PLAY_TESTERS), playBuild = true))
        assertEquals(listOf(AppMessage.PLAY_TESTERS), messagesForBuild(listOf(AppMessage.PLAY_TESTERS), playBuild = false))
    }

    @Test
    fun withMessagesFromUsOffNothingNewArrivesAndNothingCountsAsNew() {
        val saved = listOf(MailboxEntry("play_testers", 1 * day))
        // Off, the mailbox is updated with nothing on offer: what is there stays, nothing arrives.
        assertEquals(saved, updatedMailbox(saved, emptyList(), emptySet(), nowMs = 5 * day))
        val unread = Mailbox(saved, setOf("play_testers"))
        assertEquals(1, unread.unreadCount)
        assertEquals(0, unread.copy(muted = true).unreadCount)
        assertFalse(unread.copy(muted = true).unread)
    }

    @Test
    fun aQuietMessageIsUnreadInTheInboxButPutsNoNumberOrDotOutside() {
        val quiet = REMOTE_ID_PREFIX + "news"
        val signed = RemoteMessage(id = "news", title = mapOf("en" to "News"), body = mapOf("en" to "Hi"), quiet = true)
        val entries = listOf(MailboxEntry(quiet, 2 * day), MailboxEntry("play_testers", 1 * day))
        val mailbox = Mailbox(entries, setOf(quiet), mapOf(quiet to signed))
        assertTrue(quiet in mailbox.unreadIds)
        assertEquals(0, mailbox.unreadCount)
        assertFalse(mailbox.unread)
        assertEquals(1, mailbox.copy(unreadIds = setOf(quiet, "play_testers")).unreadCount)
    }

    @Test
    fun savedEntriesRoundTripAndBrokenOnesAreDropped() {
        val entries = listOf(MailboxEntry("play_testers", 1234L), MailboxEntry(christmas, 99L))
        assertEquals(entries, decodeMailbox(encodeMailbox(entries)))
        assertEquals(
            listOf(MailboxEntry("play_testers", 1234L)),
            decodeMailbox("play_testers@1234;play_testers@99;broken;x y@5;other@x"),
        )
        assertEquals(emptyList<MailboxEntry>(), decodeMailbox(null))
    }

    @Test
    fun aNewMessageArrivesNowAndAListedOneKeepsItsTime() {
        val arrived = updatedMailbox(emptyList(), listOf("play_testers"), emptySet(), nowMs = 10 * day)
        assertEquals(listOf(MailboxEntry("play_testers", 10 * day)), arrived)
        assertEquals(arrived, updatedMailbox(arrived, listOf("play_testers"), emptySet(), nowMs = 20 * day))
    }

    @Test
    fun newestComesFirst() {
        val saved = listOf(MailboxEntry("play_testers", 1 * day))
        val mailbox = updatedMailbox(saved, listOf(christmas, "play_testers"), emptySet(), nowMs = 5 * day)
        assertEquals(listOf(christmas, "play_testers"), mailbox.map { it.id })
    }

    @Test
    fun anUnlistedBuiltInMessageStaysForHalfAYearAfterItArrived() {
        val saved = listOf(MailboxEntry("play_testers", 0L))
        assertEquals(saved, updatedMailbox(saved, emptyList(), emptySet(), nowMs = 179 * day))
        assertEquals(emptyList<MailboxEntry>(), updatedMailbox(saved, emptyList(), emptySet(), nowMs = 180 * day))
    }

    @Test
    fun aLetterStaysSixMonthsAfterItsArrivalDaysWhileItsTextIsKept() {
        val saved = listOf(MailboxEntry(christmas, 0L))
        val known: (String) -> Boolean = { it == christmas }
        assertEquals(saved, updatedMailbox(saved, emptyList(), emptySet(), nowMs = 179 * day, hasText = known))
        assertEquals(emptyList<MailboxEntry>(), updatedMailbox(saved, emptyList(), emptySet(), nowMs = 180 * day, hasText = known))
        assertEquals(emptyList<MailboxEntry>(), updatedMailbox(saved, emptyList(), emptySet(), nowMs = 8 * day))
    }

    @Test
    fun aDeletedMessageNeverComesBackWhileItIsStillSent() {
        val saved = listOf(MailboxEntry("play_testers", 0L))
        val mailbox = updatedMailbox(saved, listOf("play_testers", christmas), setOf("play_testers", christmas), nowMs = day)
        assertEquals(emptyList<MailboxEntry>(), mailbox)
    }

    @Test
    fun deletionsAreForgottenAfterMoreThanAYear() {
        val deleted = listOf(MailboxEntry(christmas, 0L))
        assertEquals(deleted, keptDeleted(deleted, nowMs = 399 * day))
        assertEquals(emptyList<MailboxEntry>(), keptDeleted(deleted, nowMs = 400 * day))
    }

    @Test
    fun theOldMailboxCountsWhatArrivedBeforeItWasLastOpenedAsRead() {
        val entries = listOf(MailboxEntry("play_testers", 100L), MailboxEntry(christmas, 300L))
        assertEquals(setOf("play_testers"), migratedReadIds(entries, lastOpenedMs = 200L))
        assertEquals(emptySet<String>(), migratedReadIds(entries, lastOpenedMs = 0L))
    }

    @Test
    fun theUnreadCountOnlyCountsMessagesStillInTheMailbox() {
        val mailbox = Mailbox(listOf(MailboxEntry("play_testers", 1L), MailboxEntry(christmas, 2L)), setOf(christmas, "gone"))
        assertEquals(1, mailbox.unreadCount)
        assertTrue(mailbox.unread)
        assertFalse(Mailbox(mailbox.entries, emptySet()).unread)
    }

    @Test
    fun trashIsKeptOutOfTheInboxAndTheUnreadCount() {
        val entries = listOf(MailboxEntry(christmas, 2 * day), MailboxEntry("play_testers", 1 * day))
        val mailbox = Mailbox(entries, setOf(christmas, "play_testers"), trashedAtMs = mapOf(christmas to 3 * day))
        assertEquals(listOf("play_testers"), mailbox.inbox.map { it.id })
        assertEquals(listOf(christmas), mailbox.trash.map { it.id })
        assertEquals(1, mailbox.unreadCount)
    }

    @Test
    fun trashShowsTheMostRecentlyDeletedFirst() {
        val entries = listOf(MailboxEntry(christmas, 2 * day), MailboxEntry("play_testers", 1 * day))
        val mailbox = Mailbox(entries, trashedAtMs = mapOf(christmas to 3 * day, "play_testers" to 4 * day))
        assertEquals(listOf("play_testers", christmas), mailbox.trash.map { it.id })
        assertEquals(emptyList<MailboxEntry>(), mailbox.inbox)
    }

    @Test
    fun aMessageStaysInTrashForAWeekThenGoesForGood() {
        val trash = listOf(MailboxEntry(christmas, 0L))
        val ids = setOf(christmas)
        assertEquals(trash, keptTrash(trash, ids, nowMs = 7 * day - 1))
        assertEquals(emptyList<MailboxEntry>(), keptTrash(trash, ids, nowMs = 7 * day))
    }

    @Test
    fun trashOnlyKeepsMessagesStillInTheMailbox() {
        val trash = listOf(MailboxEntry(christmas, 0L), MailboxEntry("play_testers", 0L))
        assertEquals(listOf(MailboxEntry("play_testers", 0L)), keptTrash(trash, setOf("play_testers"), nowMs = day))
    }
}
