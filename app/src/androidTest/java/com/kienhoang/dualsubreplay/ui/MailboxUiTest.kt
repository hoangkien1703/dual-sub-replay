package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AppMessage
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A dialog window fades in after Compose is idle; the screenshot waits for it to finish. */
private const val DIALOG_FADE_IN_MS = 700L

/** The menu's mailbox (owner request 2026-12-01). */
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
    }

    @Test
    fun aNewMessageShowsADotUntilTheMailboxIsOpened() {
        RemoteSwitchState.set(RemoteSwitches(messages = listOf(AppMessage.PLAY_TESTERS)))
        compose.setContent { DualSubTheme { AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() } } }
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("mailbox-menu-button-unread")
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("mailbox_unread_dot", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("mailbox-drawer-unread")
        compose.onNodeWithTag("open_mailbox").performClick()
        compose.onNodeWithTag("mailbox_message_play_testers").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_group").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_join").assertIsDisplayed()
        compose.onNodeWithTag("message_play_testers_discuss").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(DIALOG_FADE_IN_MS)
        compose.waitForIdle()
        saveUiEvidence("mailbox-dialog")
        compose.onNodeWithTag("mailbox_close").performClick()
        compose.onNodeWithTag("mailbox_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("mailbox-drawer-read")
    }

    @Test
    fun anEmptyMailboxSaysSo() {
        compose.setContent { DualSubTheme { AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() } } }
        compose.onNodeWithTag("menu_unread_dot", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_mailbox").performClick()
        compose.onNodeWithText("No messages yet.").assertIsDisplayed()
    }
}
