package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AppMessage
import com.kienhoang.dualsubreplay.data.MailboxEntry
import com.kienhoang.dualsubreplay.data.MailboxState
import com.kienhoang.dualsubreplay.data.REMOTE_ID_PREFIX
import com.kienhoang.dualsubreplay.data.RemoteLink
import com.kienhoang.dualsubreplay.data.RemoteMessage
import com.kienhoang.dualsubreplay.data.RemoteMessageState
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.data.SignedMessages
import com.kienhoang.dualsubreplay.data.parseRemoteMessage
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A page or dialog window fades in after Compose is idle; the screenshot waits for it to finish. */
private const val PAGE_FADE_IN_MS = 700L

private val CHRISTMAS =
    RemoteMessage(
        id = "christmas-2026",
        title = mapOf("en" to "Merry Christmas 🎄"),
        body =
            mapOf(
                "en" to
                    "Thank you for learning with DualSub Replay this year. Every word you saved and every line you " +
                    "replayed helped make the app better. Have a warm holiday, and see you in the new year!",
            ),
        links = listOf(RemoteLink(mapOf("en" to "See what's new"), "https://github.com/hoangkien1703/dual-sub-replay/releases")),
    )

private val CHRISTMAS_ID = REMOTE_ID_PREFIX + CHRISTMAS.id

/** The menu's mailbox, an inbox like Gmail's (owner requests 2026-12-01 and 2026-12-08). */
class MailboxUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    @After
    fun forget() {
        context
            .getSharedPreferences("mailbox", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        RemoteSwitchState.set(RemoteSwitches())
        RemoteMessageState.set(SignedMessages(0, emptyList()))
    }

    private fun showMenu() {
        compose.setContent { DualSubTheme { AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() } } }
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(PAGE_FADE_IN_MS)
        compose.waitForIdle()
    }

    @Test
    fun aMessageStaysUnreadUntilItIsOpened() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        showMenu()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("mailbox-menu-button-unread")
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("mailbox_unread_count", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("mailbox-drawer-unread")
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("mailbox_unread_play_testers", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("mailbox-inbox")

        compose.onNodeWithTag("mailbox_message_play_testers").performClick()
        compose.onNodeWithTag("mailbox_reader").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_group").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_join").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_discuss").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_back").performClick()
        compose.onNodeWithTag("mailbox_unread_play_testers", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performClick()
        compose.onNodeWithTag("message_link_0").assertIsDisplayed()
        saveUiEvidence("mailbox-reader")
        compose.onNodeWithTag("mailbox_reader_close").performClick()
        settle()
        compose.onNodeWithTag("mailbox_unread_count", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("mailbox-drawer-read")
    }

    private fun openInbox() {
        showMenu()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
    }

    private fun hold(id: String) {
        compose.onNodeWithTag("mailbox_message_$id").performTouchInput { longClick() }
        compose.waitForIdle()
    }

    @Test
    fun aDeletedMessageGoesToTrashAndUndoBringsItBack() {
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performClick()
        compose.onNodeWithTag("mailbox_delete").performClick()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()
        compose.onNodeWithText("Moved to Trash").assertIsDisplayed()
        saveUiEvidence("mailbox-moved-to-trash-undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
    }

    @Test
    fun swipingAMessageMovesItToTrash() {
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performTouchInput { swipeLeft() }
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()
        compose.onNodeWithText("No messages yet.").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_open_trash").performClick()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
    }

    @Test
    fun swipingTheBoxRightToLeftClosesIt() {
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        // Left to right does nothing; right to left on the box (not on a message) closes it.
        compose.onNodeWithTag("mailbox_page").performTouchInput { swipeRight() }
        settle()
        compose.onNodeWithTag("mailbox_page").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_page").performTouchInput { swipeLeft() }
        settle()
        compose.onNodeWithTag("mailbox_page").assertDoesNotExist()
        // The message is still there: the swipe closed the box, it didn't delete anything.
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
    }

    @Test
    fun undoAfterASwipeBringsTheMessageBackWhileOthersStay() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performTouchInput { swipeLeft() }
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
    }

    @Test
    fun holdingAMessageMarksItReadOrUnread() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        hold(CHRISTMAS_ID)
        compose.onNodeWithTag("mailbox_menu").assertIsDisplayed()
        compose.onNodeWithText("Mark as read").assertIsDisplayed()
        compose.onNodeWithText("Move to Trash").assertIsDisplayed()
        saveUiEvidence("mailbox-hold-menu-unread")
        compose.onNodeWithTag("mailbox_menu_read").performClick()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertDoesNotExist()

        hold(CHRISTMAS_ID)
        compose.onNodeWithText("Mark as unread").assertIsDisplayed()
        saveUiEvidence("mailbox-hold-menu-read")
        compose.onNodeWithTag("mailbox_menu_read").performClick()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertIsDisplayed()

        // The reader can also put a message back to unread.
        compose.onNodeWithTag("mailbox_message_play_testers").performClick()
        compose.onNodeWithTag("mailbox_mark_unread").performClick()
        compose.onNodeWithTag("mailbox_list").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_unread_play_testers", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun trashRestoresDeletesForeverAndEmpties() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        hold(CHRISTMAS_ID)
        compose.onNodeWithTag("mailbox_menu_trash").performClick()
        hold("play_testers")
        compose.onNodeWithTag("mailbox_menu_trash").performClick()
        compose.onNodeWithText("No messages yet.").assertIsDisplayed()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()

        compose.onNodeWithTag("mailbox_open_trash").performClick()
        compose.onNodeWithTag("mailbox_trash").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
        saveUiEvidence("mailbox-trash")
        hold(CHRISTMAS_ID)
        compose.onNodeWithText("Restore").assertIsDisplayed()
        compose.onNodeWithText("Delete forever").assertIsDisplayed()
        saveUiEvidence("mailbox-trash-hold-menu")
        compose.onNodeWithTag("mailbox_menu_restore").performClick()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()

        hold("play_testers")
        compose.onNodeWithTag("mailbox_menu_delete_forever").performClick()
        compose.onNodeWithText("Message deleted").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mailbox_message_play_testers").assertIsDisplayed()

        compose.onNodeWithTag("mailbox_empty_trash").performClick()
        compose.onNodeWithText("Trash is empty.").assertIsDisplayed()
        saveUiEvidence("mailbox-trash-emptied")
        compose.onNodeWithTag("mailbox_trash_back").performClick()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
        compose.onNodeWithTag("mailbox_message_play_testers").assertDoesNotExist()
    }

    @Test
    fun aWeekInTrashDeletesAMessageForGood() {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        context
            .getSharedPreferences("mailbox", Context.MODE_PRIVATE)
            .edit()
            .putString("entries", "play_testers@${now - 10 * day}")
            .putString("read", "")
            .putString("trash", "play_testers@${now - 6 * day}")
            .commit()
        MailboxState.update(context, listOf("play_testers"), nowMs = now)
        assertEquals(
            listOf("play_testers"),
            MailboxState.mailbox.value.trash
                .map { it.id },
        )
        MailboxState.update(context, listOf("play_testers"), nowMs = now + day)
        assertTrue(
            MailboxState.mailbox.value.entries
                .isEmpty(),
        )
        // Still sent, it doesn't come back.
        MailboxState.update(context, listOf("play_testers"), nowMs = now + 2 * day)
        assertTrue(
            MailboxState.mailbox.value.entries
                .isEmpty(),
        )
    }

    @Test
    fun aRewrittenMessageReplacesItsOldTextWithoutCountingAsNew() {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        val id = REMOTE_ID_PREFIX + "new-name"
        MailboxState.update(context, listOf(id), listOf(newName("The old letter.")), nowMs = now - day)
        MailboxState.markSeen(context)
        MailboxState.setRead(context, id)

        val rewritten = newName("The new letter.")
        MailboxState.update(context, listOf(id), listOf(rewritten), nowMs = now)
        val mailbox = MailboxState.mailbox.value
        assertEquals(listOf(MailboxEntry(id, now - day)), mailbox.entries)
        assertEquals(emptySet<String>(), mailbox.unreadIds)
        assertEquals(0, mailbox.newCount)

        // The new text is what the phone keeps, also once the message is no longer sent.
        MailboxState.update(context, emptyList(), nowMs = now)
        RemoteMessageState.set(SignedMessages(1, listOf(rewritten)))
        openInbox()
        compose.onNodeWithTag("mailbox_message_$id").performClick()
        compose.onNodeWithTag("mailbox_reader").assertIsDisplayed()
        compose.onNodeWithText("The new letter.", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("The old letter.", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aRewrittenMessageThatWasDeletedStaysGone() {
        val id = REMOTE_ID_PREFIX + "new-name"
        MailboxState.update(context, listOf(id), listOf(newName("The old letter.")))
        MailboxState.setTrashed(context, id, true)
        MailboxState.deleteForever(context, setOf(id))
        MailboxState.update(context, listOf(id), listOf(newName("The new letter.")))
        assertEquals(emptyList<MailboxEntry>(), MailboxState.mailbox.value.entries)
    }

    /** As the app reads it from the signed file, so its text is saved on the phone. */
    private fun newName(body: String): RemoteMessage =
        requireNotNull(
            parseRemoteMessage(
                JSONObject()
                    .put("id", "new-name")
                    .put("title", JSONObject().put("en", "A new name"))
                    .put("body", JSONObject().put("en", body)),
            ),
        )

    @Test
    fun aBuiltInMessageLeavesTheInboxWhenTheSwitchesStopListingIt() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        compose.onNodeWithTag("mailbox_message_play_testers").assertIsDisplayed()

        RemoteSwitchState.set(RemoteSwitches())
        settle()
        compose.onNodeWithTag("mailbox_message_play_testers").assertDoesNotExist()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
        saveUiEvidence("mailbox-inbox-built-in-withdrawn")
    }

    @Test
    fun openingTheInboxClearsTheDotWhileMessagesStayBold() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        showMenu()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        // Only the titles were seen: both stay bold, but nothing counts as new any more.
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("mailbox_unread_play_testers", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("mailbox_close").performClick()
        settle()
        compose.onNodeWithTag("mailbox_unread_count", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("mailbox-drawer-seen-not-read")
        // Seen is saved: the next start of the app shows no dot either.
        MailboxState.update(context, listOf("play_testers", CHRISTMAS_ID), listOf(CHRISTMAS))
        assertEquals(0, MailboxState.mailbox.value.newCount)
        assertEquals(setOf("play_testers", CHRISTMAS_ID), MailboxState.mailbox.value.unreadIds)
    }

    @Test
    fun markAllAsReadAsksFirst() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        openInbox()
        saveUiEvidence("mailbox-inbox-mark-all-button")
        compose.onNodeWithTag("mailbox_mark_all_read").performClick()
        settle()
        compose.onNodeWithTag("mailbox_mark_all_read_dialog").assertIsDisplayed()
        compose.onNodeWithText("Mark all messages as read?").assertIsDisplayed()
        saveUiEvidence("mailbox-mark-all-read-dialog")
        compose.onNodeWithTag("mailbox_mark_all_read_cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithTag("mailbox_mark_all_read").performClick()
        settle()
        compose.onNodeWithTag("mailbox_mark_all_read_confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mailbox_unread_$CHRISTMAS_ID", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("mailbox_unread_play_testers", useUnmergedTree = true).assertDoesNotExist()
        // Nothing left to mark: the button goes.
        compose.onNodeWithTag("mailbox_mark_all_read").assertDoesNotExist()
        saveUiEvidence("mailbox-inbox-all-read")
    }

    @Test
    fun anEmptyMailboxSaysSo() {
        showMenu()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        compose.onNodeWithText("No messages yet.").assertIsDisplayed()
        saveUiEvidence("mailbox-empty")
    }
}
