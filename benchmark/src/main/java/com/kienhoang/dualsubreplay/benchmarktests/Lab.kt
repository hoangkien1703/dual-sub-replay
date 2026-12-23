package com.kienhoang.dualsubreplay.benchmarktests

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private const val APP = "com.kienhoang.dualsubreplay"

/** Arm order: turned by [shift], and turned round in every second round, so no arm always comes first. */
private fun plan(shift: Int): List<Array<Any>> {
    val arms = listOf("benchmark", "labnew", "labwhole", "lablayout")
    val turned = arms.drop(shift) + arms.take(shift)
    return (0 until 3).flatMap { round -> (if (round % 2 == 0) turned else turned.reversed()).map { arrayOf<Any>("$round-$it", it) } }
}

/** TEMPORARY, perf-lab branch only: four profiles of the same app, in turn on one emulator. */
abstract class Lab(
    private val arm: String,
) {
    @get:Rule val benchmark = MacrobenchmarkRule()

    private val pkg = "$APP.$arm"

    @Test fun firstScreen() =
        benchmark.measureRepeated(
            packageName = pkg,
            metrics = listOf(StartupTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { pressHome() },
        ) { startActivityAndWait() }

    @Test fun player() =
        benchmark.measureRepeated(
            packageName = pkg,
            metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait(Intent().setClassName(pkg, "$APP.ui.BenchmarkActivity").putExtra("journey", "player"))
            check(device.wait(Until.hasObject(By.res("subtitle_timeline")), 20_000))
            check(device.wait(Until.hasObject(By.textContains("line number")), 20_000))
            val panel = device.findObject(By.res("subtitle_timeline"))
            panel.setGestureMargin(device.displayWidth / 5)
            panel.scroll(Direction.DOWN, 0.8f)
            device.waitForIdle()
        }

    companion object {
        @JvmStatic
        @BeforeClass
        fun installArms() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            listOf("labnew", "labwhole", "lablayout").forEach { arm ->
                instrumentation.context.assets.openFd("$arm.apk").use { apk ->
                    val (out, input, err) =
                        instrumentation.uiAutomation.executeShellCommandRwe("pm install -r -t -S ${apk.length}")
                    ParcelFileDescriptor.AutoCloseOutputStream(input).use { sink -> apk.createInputStream().use { it.copyTo(sink) } }
                    val said = ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
                    val complained = ParcelFileDescriptor.AutoCloseInputStream(err).use { it.readBytes().decodeToString() }
                    Log.i("Benchmark", "lab install $arm: $said $complained")
                    check("Success" in said) { "$arm: $said $complained" }
                }
            }
        }
    }
}

@RunWith(Parameterized::class)
class LabTurnA(name: String, arm: String) : Lab(arm) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun arms() = plan(0)
    }
}

@RunWith(Parameterized::class)
class LabTurnB(name: String, arm: String) : Lab(arm) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun arms() = plan(1)
    }
}

@RunWith(Parameterized::class)
class LabTurnC(name: String, arm: String) : Lab(arm) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun arms() = plan(2)
    }
}

@RunWith(Parameterized::class)
class LabTurnD(name: String, arm: String) : Lab(arm) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun arms() = plan(3)
    }
}
