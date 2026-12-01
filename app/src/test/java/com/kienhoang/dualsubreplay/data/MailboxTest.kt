package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailboxTest {
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun thePlayBuildNeverShowsTheTesterInvite() {
        assertEquals(emptyList<AppMessage>(), messagesForBuild(listOf(AppMessage.PLAY_TESTERS), playBuild = true))
        assertEquals(listOf(AppMessage.PLAY_TESTERS), messagesForBuild(listOf(AppMessage.PLAY_TESTERS), playBuild = false))
    }

    @Test
    fun savedEntriesRoundTripAndBrokenOnesAreDropped() {
        val entries = listOf(MailboxEntry(AppMessage.PLAY_TESTERS, 1234L))
        assertEquals(entries, decodeMailbox(encodeMailbox(entries)))
        assertEquals(entries, decodeMailbox("gone@5;play_testers@1234;play_testers@99;broken;play_testers@x"))
        assertEquals(emptyList<MailboxEntry>(), decodeMailbox(null))
    }

    @Test
    fun aNewMessageArrivesNowAndAListedOneKeepsItsTime() {
        val arrived = updatedMailbox(emptyList(), listOf(AppMessage.PLAY_TESTERS), nowMs = 10 * day)
        assertEquals(listOf(MailboxEntry(AppMessage.PLAY_TESTERS, 10 * day)), arrived)
        assertEquals(arrived, updatedMailbox(arrived, listOf(AppMessage.PLAY_TESTERS), nowMs = 20 * day))
    }

    @Test
    fun anUnlistedMessageStaysForHalfAYearAfterItArrived() {
        val saved = listOf(MailboxEntry(AppMessage.PLAY_TESTERS, 0L))
        assertEquals(saved, updatedMailbox(saved, emptyList(), nowMs = 179 * day))
        assertEquals(emptyList<MailboxEntry>(), updatedMailbox(saved, emptyList(), nowMs = 180 * day))
    }

    @Test
    fun aMessageIsUnreadUntilTheMailboxIsOpenedAfterIt() {
        val entries = listOf(MailboxEntry(AppMessage.PLAY_TESTERS, 100L))
        assertTrue(mailboxHasUnread(entries, lastOpenedMs = 0L))
        assertFalse(mailboxHasUnread(entries, lastOpenedMs = 100L))
        assertFalse(mailboxHasUnread(emptyList(), lastOpenedMs = 0L))
    }
}
