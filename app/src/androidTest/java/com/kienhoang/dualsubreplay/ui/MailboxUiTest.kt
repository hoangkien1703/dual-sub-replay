package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AppMessage
import com.kienhoang.dualsubreplay.data.REMOTE_ID_PREFIX
import com.kienhoang.dualsubreplay.data.RemoteLink
import com.kienhoang.dualsubreplay.data.RemoteMessage
import com.kienhoang.dualsubreplay.data.RemoteMessageState
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.data.SignedMessages
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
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

    @Test
    fun aDeletedMessageCanBeBroughtBackWithUndo() {
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        showMenu()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performClick()
        compose.onNodeWithTag("mailbox_delete").performClick()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()
        compose.onNodeWithText("Message deleted").assertIsDisplayed()
        saveUiEvidence("mailbox-deleted-undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertIsDisplayed()
    }

    @Test
    fun swipingAMessageDeletesIt() {
        RemoteMessageState.set(SignedMessages(1, listOf(CHRISTMAS)))
        showMenu()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").performTouchInput { swipeLeft() }
        settle()
        compose.onNodeWithTag("mailbox_message_$CHRISTMAS_ID").assertDoesNotExist()
        compose.onNodeWithText("No messages yet.").assertIsDisplayed()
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
