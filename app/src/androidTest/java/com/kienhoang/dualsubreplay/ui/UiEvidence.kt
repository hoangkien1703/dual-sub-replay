package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileInputStream

internal fun saveUiEvidence(name: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
    val directory = File(output).apply { mkdirs() }
    StatusBarDemoMode.enterOnce()
    var screenshot = instrumentation.uiAutomation.takeScreenshot() ?: return
    // A screen whose first frame hasn't reached the display yet comes out as one plain color: wait and take it again.
    var retries = 0
    while (retries < BLANK_SCREEN_RETRIES && looksBlank(screenshot)) {
        screenshot.recycle()
        instrumentation.waitForIdleSync()
        SystemClock.sleep(BLANK_SCREEN_WAIT_MS)
        screenshot = instrumentation.uiAutomation.takeScreenshot() ?: return
        retries++
    }
    File(directory, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    screenshot.recycle()
}

private const val BLANK_SCREEN_RETRIES = 5
private const val BLANK_SCREEN_WAIT_MS = 300L
private const val BLANK_SCREEN_SAMPLES = 24

/** The status and navigation bars fit in the top and bottom tenth of the screen. */
private const val BLANK_SCREEN_BAR_SHARE = 10

/** True when the app's part of the screen (between the status and navigation bars) is a single color. */
private fun looksBlank(screenshot: Bitmap): Boolean = runCatching { isOneColor(screenshot) }.getOrDefault(false)

private fun isOneColor(screenshot: Bitmap): Boolean {
    val top = screenshot.height / BLANK_SCREEN_BAR_SHARE
    val bottom = screenshot.height - screenshot.height / BLANK_SCREEN_BAR_SHARE
    val first = screenshot.getPixel(screenshot.width / 2, top)
    for (row in 0..BLANK_SCREEN_SAMPLES) {
        val y = top + (bottom - top - 1) * row / BLANK_SCREEN_SAMPLES
        for (column in 0..BLANK_SCREEN_SAMPLES) {
            val x = (screenshot.width - 1) * column / BLANK_SCREEN_SAMPLES
            if (screenshot.getPixel(x, y) != first) return false
        }
    }
    return true
}

internal fun saveUiEvidence(
    name: String,
    image: ImageBitmap,
) {
    val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
    val directory = File(output).apply { mkdirs() }
    File(directory, "$name.png").outputStream().use {
        image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

/**
 * Puts the emulator's status bar in Android's demo mode before the first full-screen screenshot: a fixed
 * 12:00 clock, full battery and Wi-Fi, and no notification icons. A screen that did not change then gives
 * the same picture on every run, so the UI screenshots comment on PRs (tools/ui_screenshots.py,
 * docs/specs/2026-12-11-ui-screenshots-on-prs.md) lists only screens that really changed.
 * Best effort: on a system image without demo mode the status bar stays live and the test still passes.
 */
private object StatusBarDemoMode {
    @Volatile private var entered = false

    fun enterOnce() {
        if (entered) return
        synchronized(this) {
            if (entered) return
            runCatching {
                shell("settings put global sysui_demo_allowed 1")
                demo("-e command enter")
                demo("-e command clock -e hhmm 1200")
                demo("-e command battery -e level 100 -e plugged false -e powersave false")
                demo("-e command network -e wifi show -e level 4 -e mobile hide -e airplane hide")
                demo("-e command notifications -e visible false")
                // The status bar redraws after the last command; give it a moment before the first picture.
                SystemClock.sleep(DEMO_MODE_SETTLE_MS)
            }
            entered = true
        }
    }

    private fun demo(args: String) = shell("am broadcast -a com.android.systemui.demo $args")

    private fun shell(command: String) {
        // Reading the output to the end waits until the command has finished.
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { fd ->
            FileInputStream(fd.fileDescriptor).use { it.readBytes() }
        }
    }

    private const val DEMO_MODE_SETTLE_MS = 500L
}
