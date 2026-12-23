package com.kienhoang.dualsubreplay.benchmarktests

import android.content.Intent
import android.os.SystemClock
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

private const val PACKAGE = "com.kienhoang.dualsubreplay.benchmark"

private fun fixture(journey: String) =
    Intent()
        .setClassName(
            PACKAGE,
            "com.kienhoang.dualsubreplay.ui.BenchmarkActivity",
        ).putExtra("journey", journey)

private val SUBTITLE_PANEL = By.res("subtitle_timeline")

class AppBenchmarks {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Test fun startup() =
        benchmark.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { pressHome() },
        ) { startActivityAndWait() }

    /** Cold start straight into the player with its subtitle panel, as after setup. */
    @Test fun playerStartup() =
        benchmark.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait(fixture("player"))
            check(device.wait(Until.hasObject(SUBTITLE_PANEL), 20_000))
        }

    @Test fun practiceScroll() = scroll("practice")

    @Test fun subtitleScroll() = scroll("subtitles")

    private fun scroll(journey: String) =
        benchmark.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            iterations = 5,
            compilationMode = CompilationMode.Partial(),
            setupBlock = {
                startActivityAndWait(fixture(journey))
                check(device.wait(Until.hasObject(By.scrollable(true)), 10_000))
            },
        ) {
            val list = device.findObject(By.scrollable(true))
            list.setGestureMargin(device.displayWidth / 5)
            repeat(3) { list.scroll(Direction.DOWN, 0.8f) }
            device.waitForIdle()
        }
}

class AppBaselineProfile {
    @get:Rule val profile = BaselineProfileRule()

    @Test fun generate() =
        profile.collect(
            packageName = PACKAGE,
            filterPredicate = { it.contains("Lcom/kienhoang/dualsubreplay/") },
        ) {
            pressHome()
            startActivityAndWait()
            listOf("subtitles", "practice").forEach { journey ->
                startActivityAndWait(fixture(journey))
                check(device.wait(Until.hasObject(By.scrollable(true)), 10_000))
                val list = device.findObject(By.scrollable(true))
                list.setGestureMargin(device.displayWidth / 5)
                list.scroll(Direction.DOWN, 0.8f)
                device.waitForIdle()
            }
            player()
        }

    /** What a learner does most: opens a video, reads along the panel, taps a word, looks into the settings. */
    private fun MacrobenchmarkScope.player() {
        startActivityAndWait(fixture("player"))
        check(device.wait(Until.hasObject(SUBTITLE_PANEL), 20_000))
        // The first lines, their translation and the word splitting come in after the panel.
        check(device.wait(Until.hasObject(By.textContains("line number")), 20_000))
        SystemClock.sleep(PLAY_MS)
        val panel = device.findObject(SUBTITLE_PANEL)
        panel.setGestureMargin(device.displayWidth / 5)
        panel.scroll(Direction.DOWN, 0.8f)
        device.waitForIdle()
        device.findObject(By.textContains("line number"))?.click()
        SystemClock.sleep(SETTLE_MS)
        device.pressBack()
        device.waitForIdle()
        device.findObject(By.desc("Subtitle settings"))?.click()
        SystemClock.sleep(SETTLE_MS)
        device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f)
        device.waitForIdle()
    }

    private companion object {
        const val PLAY_MS = 6_000L
        const val SETTLE_MS = 2_000L
    }
}
