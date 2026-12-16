package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AppUpdate
import com.kienhoang.dualsubreplay.data.CrashKind
import com.kienhoang.dualsubreplay.data.CrashRecord
import com.kienhoang.dualsubreplay.data.CrashReports
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.RemoteNotice
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.data.UpdateReminder
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.update.AppUpdater
import com.kienhoang.dualsubreplay.update.PlayUpdateRestart
import com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE
import com.kienhoang.dualsubreplay.update.UpdateState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A dialog window fades in after Compose is idle; the screenshot waits for it to finish. */
private const val DIALOG_FADE_IN_MS = 700L

/** The update reminder, the security dialog, a remote notice and Report a problem (owner request 2026-10-30). */
class AppNoticesUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    private fun update(critical: Boolean = false) =
        AppUpdate(
            versionName = "1.9.0",
            downloadUrl = "https://github.com/hoangkien1703/dual-sub-replay/releases/download/v1.9.0/DualSub-Replay.apk",
            sha256 = "136c5c6363625a137e1b07cd4fcc6e00fd64ae23bfca427cfeff01ff038f080e",
            checksumUrl = null,
            sizeBytes = 34_251_919,
            pageUrl = "https://github.com/hoangkien1703/dual-sub-replay/releases/tag/v1.9.0",
            critical = critical,
        )

    @Before
    fun onTheHomePage() {
        YouTubeHomePage.set(true)
    }

    @After
    fun forget() {
        YouTubeHomePage.set(false)
        preferences
            .edit()
            .remove(UPDATE_REMINDERS_PREFERENCE)
            .remove(REMOTE_NOTICE_CLOSED_PREFERENCE)
            .remove("update_reminder_version")
            .remove("update_reminder_shown_at")
            .remove("update_reminder_skipped")
            .remove("update_reminder_security_fix")
            .remove("update_reminder_security_since")
            .commit()
        AppUpdater.dismissReminder()
        // Leaves no found update behind for the menu's Check for updates row in other tests.
        AppUpdater.showForTest(UpdateState.Idle)
        AppUpdater.hideDialog()
        RemoteSwitchState.set(RemoteSwitches())
        ProblemLog.clear()
        CrashReports.showForTest(null)
        PlayUpdateRestart.offerAgain {}
        PlayUpdateRestart.clear()
    }

    @Test
    fun aNewVersionShowsABannerThatCanSkipTheVersion() {
        AppUpdater.showReminderForTest(update(), UpdateReminder.BANNER)
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithText("Version 1.9.0 is available.").assertIsDisplayed()
        composeRule.onNodeWithTag("update_banner_update").assertIsDisplayed()
        composeRule.onNodeWithTag("update_banner_not_now").assertIsDisplayed()
        saveUiEvidence("update-reminder-banner")
        composeRule.runOnIdle { assertEquals("1.9.0", preferences.getString("update_reminder_version", null)) }
        composeRule.onNodeWithTag("update_banner_skip").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("update_banner")).fetchSemanticsNodes().isEmpty() }
        composeRule.runOnIdle { assertEquals("1.9.0", preferences.getString("update_reminder_skipped", null)) }
    }

    @Test
    fun theBannerWaitsForTheHomePageThenStaysUntilItsTimeIsUp() {
        // The app opened straight into a video: the banner waits for the home page (owner rule 2026-12-16).
        YouTubeHomePage.set(false)
        AppUpdater.showReminderForTest(update(), UpdateReminder.BANNER)
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("update_banner").assertDoesNotExist()
        composeRule.runOnIdle { YouTubeHomePage.set(true) }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("update_banner")).fetchSemanticsNodes().isNotEmpty() }
        // Another page opening does not take it away.
        composeRule.runOnIdle { YouTubeHomePage.set(false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("update_banner").assertIsDisplayed()
        // Left alone, it goes after its time.
        composeRule.mainClock.advanceTimeBy(HOME_CARD_SHOW_MS + 1_000)
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("update_banner")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun aSecurityUpdateAsksAtOnceAndCanBeDeclined() {
        AppUpdater.showReminderForTest(update(critical = true), UpdateReminder.SECURITY)
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithText("Security update").assertIsDisplayed()
        composeRule.onNodeWithTag("security_update_update").assertIsDisplayed()
        composeRule.onNodeWithTag("security_update_details").assertIsDisplayed()
        // A security update must be answered: no X (owner decision 2026-10-30).
        composeRule.onNodeWithTag(DIALOG_CLOSE_TAG).assertDoesNotExist()
        Thread.sleep(DIALOG_FADE_IN_MS)
        saveUiEvidence("security-update-dialog")
        composeRule.onNodeWithTag("security_update_not_now").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("security_update_message")).fetchSemanticsNodes().isEmpty() }
        composeRule.runOnIdle { assertEquals(UpdateReminder.NONE, AppUpdater.reminder.value) }
    }

    @Test
    fun thePlayBuildsDownloadedUpdateAsksForARestart() {
        var restarts = 0
        PlayUpdateRestart.offer { restarts++ }
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithText("A new version is ready.").assertIsDisplayed()
        composeRule.onNodeWithTag("play_update_not_now").assertIsDisplayed()
        composeRule.onNodeWithTag("play_update_restart").assertIsDisplayed()
        saveUiEvidence("play-update-restart")
        composeRule.onNodeWithTag("play_update_restart").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("play_update_ready")).fetchSemanticsNodes().isEmpty() }
        composeRule.runOnIdle { assertEquals(1, restarts) }
    }

    @Test
    fun aRemoteNoticeStaysClosedUntilANewOne() {
        RemoteSwitchState.set(RemoteSwitches(notice = RemoteNotice.YOUTUBE_CHANGED, noticeKey = "a"))
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithTag("remote_notice").assertIsDisplayed()
        saveUiEvidence("remote-notice")
        composeRule.onNodeWithTag("remote_notice_close").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("remote_notice")).fetchSemanticsNodes().isEmpty() }
        composeRule.runOnIdle { RemoteSwitchState.set(RemoteSwitches(notice = RemoteNotice.YOUTUBE_CHANGED, noticeKey = "b")) }
        composeRule.onNodeWithTag("remote_notice").assertIsDisplayed()
    }

    @Test
    fun reportAProblemShowsWhatWouldBeSent() {
        ProblemLog.record(ProblemArea.GOOGLE_TRANSLATE, "translate.googleapis.com/translate_a/t: HTTP 429")
        var closed = false
        composeRule.setContent { DualSubTheme { ReportProblemDialog(onDismiss = { closed = true }) } }
        composeRule
            .onNodeWithText(
                "Google Translate: translate.googleapis.com/translate_a/t: HTTP 429",
                substring = true,
            ).assertIsDisplayed()
        composeRule.onNodeWithTag("report_problem_open").assertIsDisplayed()
        composeRule.onNodeWithTag("report_problem_copy").assertIsDisplayed()
        composeRule.onNodeWithTag("report_problem_email").assertIsDisplayed()
        Thread.sleep(DIALOG_FADE_IN_MS)
        saveUiEvidence("report-a-problem")
        composeRule.onNodeWithTag(DIALOG_CLOSE_TAG).performClick()
        composeRule.runOnIdle { assertTrue(closed) }
    }

    @Test
    fun afterACrashACardOffersToSendTheReport() {
        val details =
            "Thread: main\njava.lang.IllegalStateException: Check failed.\n" +
                "    at com.kienhoang.dualsubreplay.ui.AppViewModel.open(AppViewModel.kt:10)"
        CrashReports.showForTest(CrashRecord(System.currentTimeMillis(), CrashKind.CRASH, "1.9.40", details))
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithText("DualSub Replay closed unexpectedly last time.").assertIsDisplayed()
        composeRule.onNodeWithTag("crash_notice_not_now").assertIsDisplayed()
        // The card itself: the CI emulator's own "isn't responding" dialog can cover a whole-screen shot.
        saveUiEvidence("crash-notice", composeRule.onNodeWithTag("crash_notice").captureToImage())
        composeRule.onNodeWithTag("crash_notice_send").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("crash_notice")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithText("AppViewModel.open(AppViewModel.kt:10)", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Last crash (UTC)", substring = true).assertIsDisplayed()
        // The CI emulator's own "isn't responding" dialog would cover the screenshot.
        closeSystemDialogs()
        Thread.sleep(DIALOG_FADE_IN_MS)
        saveUiEvidence("report-a-problem-crash")
        composeRule.runOnIdle { assertEquals(null, CrashReports.pending.value) }
    }

    @Test
    fun aFreezeCardCanBeClosedWithNotNow() {
        CrashReports.showForTest(CrashRecord(System.currentTimeMillis(), CrashKind.FREEZE, "1.9.40", "\"main\" prio=5 tid=1 Blocked"))
        composeRule.setContent { DualSubTheme { AppNoticesHost() } }
        composeRule.onNodeWithText("DualSub Replay stopped responding last time.").assertIsDisplayed()
        composeRule.onNodeWithTag("crash_notice_not_now").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("crash_notice")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithTag("problem_report_text").assertDoesNotExist()
    }

    @Test
    fun remindersAreOnUntilTurnedOff() {
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("settings_section_updates").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(preferences.getBoolean(UPDATE_REMINDERS_PREFERENCE, true)) }
        composeRule
            .onNodeWithTag("update_reminders_switch")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.runOnIdle { assertFalse(preferences.getBoolean(UPDATE_REMINDERS_PREFERENCE, true)) }
        composeRule.onNodeWithText("security updates", substring = true).performScrollTo().assertIsDisplayed()
        saveUiEvidence("app-updates-settings-reminders")
    }
}
