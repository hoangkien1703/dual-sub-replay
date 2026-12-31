package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/**
 * Saves a short clip of an animation for the UI screenshots comment on PRs, which shows changed clips as GIFs
 * next to main's (docs/specs/2026-12-14-motion-clips-on-prs.md).
 *
 * Pauses the Compose test clock, runs [start] (a tap that starts the animation), then saves a frame every
 * [MOTION_FRAME_MS] for [durationMs], so the same code gives the same frames on every run. The frames are
 * `frames-<name>.40ms-NNN.webp`, the pattern `collectUiEvidence` already copies into the CI artifact.
 * Without an output folder (a local run) the animation still plays on the test clock, so the test behaves
 * the same. The clock runs on its own again afterwards.
 */
internal fun saveUiMotion(
    name: String,
    compose: ComposeTestRule,
    durationMs: Long = DEFAULT_MOTION_MS,
    captureDisplay: Boolean = false,
    start: () -> Unit,
) {
    val directory =
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it).apply { mkdirs() } }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    try {
        start()
        val frames = (durationMs / MOTION_FRAME_MS).toInt()
        for (frame in 0..frames) {
            if (frame > 0) compose.mainClock.advanceTimeBy(MOTION_FRAME_MS)
            if (directory != null) {
                val file = File(directory, "frames-$name.${MOTION_FRAME_MS}ms-%03d.webp".format(frame))
                val image = if (captureDisplay) captureVisibleDisplay() else compose.onRoot().captureToImage().asAndroidBitmap()
                saveFrame(image, file)
                if (captureDisplay) image.recycle()
            }
        }
    } finally {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }
}

/** A full-screen dialog can cover the activity completely. Compose waits for that hidden
 * window to redraw, so capture the visible windows together for these clips. */
private fun captureVisibleDisplay(): Bitmap {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.waitForIdleSync()
    return checkNotNull(instrumentation.uiAutomation.takeScreenshot())
}

private fun saveFrame(
    image: Bitmap,
    file: File,
) {
    val height = (image.height.toLong() * MOTION_WIDTH_PX / image.width).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(image, MOTION_WIDTH_PX, height, true)
    file.outputStream().use {
        @Suppress("DEPRECATION")
        scaled.compress(Bitmap.CompressFormat.WEBP, MOTION_QUALITY, it)
    }
    if (scaled !== image) scaled.recycle()
}

/** 25 frames a second: smooth enough to judge a slide or a fade, small enough for a PR comment. */
internal const val MOTION_FRAME_MS = 40L
private const val DEFAULT_MOTION_MS = 640L
private const val MOTION_WIDTH_PX = 360
private const val MOTION_QUALITY = 80
