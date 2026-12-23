package com.kienhoang.dualsubreplay.benchmarktests

import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/** TEMPORARY, perf-lab branch only. */
abstract class Lab(private val mode: CompilationMode) {
    @get:Rule val benchmark = MacrobenchmarkRule()
    private val pkg = "com.kienhoang.dualsubreplay.benchmark"

    private fun journey(name: String) =
        Intent().setClassName(pkg, "com.kienhoang.dualsubreplay.ui.BenchmarkActivity").putExtra("journey", name)

    @Test fun firstScreen() =
        benchmark.measureRepeated(
            packageName = pkg, metrics = listOf(StartupTimingMetric()), iterations = 12,
            startupMode = StartupMode.COLD, compilationMode = mode, setupBlock = { pressHome() },
        ) { startActivityAndWait() }

    @Test fun player() =
        benchmark.measureRepeated(
            packageName = pkg, metrics = listOf(StartupTimingMetric(), FrameTimingMetric()), iterations = 12,
            startupMode = StartupMode.COLD, compilationMode = mode, setupBlock = { pressHome() },
        ) {
            startActivityAndWait(journey("player"))
            check(device.wait(Until.hasObject(By.res("subtitle_timeline")), 20_000))
            check(device.wait(Until.hasObject(By.textContains("line number")), 20_000))
            val panel = device.findObject(By.res("subtitle_timeline"))
            panel.setGestureMargin(device.displayWidth / 5)
            panel.scroll(Direction.DOWN, 0.8f)
            device.waitForIdle()
        }
}

// The app/build.gradle.kts of this branch picks the profile from the class name.
class LabOldA : Lab(CompilationMode.Partial())

class LabOldB : Lab(CompilationMode.Partial())

class LabNewA : Lab(CompilationMode.Partial())

class LabNewB : Lab(CompilationMode.Partial())

class LabWholeA : Lab(CompilationMode.Partial())

class LabWholeB : Lab(CompilationMode.Partial())

class LabLayoutA : Lab(CompilationMode.Partial())

class LabLayoutB : Lab(CompilationMode.Partial())
