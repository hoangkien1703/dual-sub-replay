package com.kienhoang.dualsubreplay.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Closes the emulator's own "System UI isn't responding" dialog and stops it coming back. The CI
 * emulator shows it during long runs, and while it is up it holds window focus, which Espresso's
 * pressBack and closeSoftKeyboard wait for. Call this just before those.
 */
internal fun closeSystemDialogs() {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    listOf(
        "settings put global hide_error_dialogs 1",
        "am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS",
    ).forEach { command ->
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }
}

/**
 * Presses "Got it" on Android's "Viewing full screen" notice, which a fresh emulator lays over the first fullscreen
 * window and over any picture of it. Returns after a few seconds when the notice doesn't come.
 */
internal fun closeFullscreenNotice() {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val info = automation.serviceInfo
    info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    automation.serviceInfo = info
    val deadline = SystemClock.uptimeMillis() + FULLSCREEN_NOTICE_WAIT_MS
    while (SystemClock.uptimeMillis() < deadline) {
        val button =
            automation.windows
                .mapNotNull { it.root }
                .flatMap { it.findAccessibilityNodeInfosByText("Got it") }
                .firstOrNull { it.isClickable }
        if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
            SystemClock.sleep(FULLSCREEN_NOTICE_LEAVE_MS)
            return
        }
        SystemClock.sleep(FULLSCREEN_NOTICE_POLL_MS)
    }
}

private const val FULLSCREEN_NOTICE_WAIT_MS = 4000L
private const val FULLSCREEN_NOTICE_LEAVE_MS = 1000L
private const val FULLSCREEN_NOTICE_POLL_MS = 200L
