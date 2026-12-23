package com.kienhoang.dualsubreplay.benchmarktests

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Test
import java.io.File

/** TEMPORARY, perf-lab branch only: method samples of a cold start, in the test's additional outputs. */
class LabTrace {
    private val pkg = "com.kienhoang.dualsubreplay.benchmark"
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Test fun main() = trace("main", "monkey -p $pkg -c android.intent.category.LAUNCHER 1")

    @Test fun player() = trace("player", "am start -W -n $pkg/com.kienhoang.dualsubreplay.ui.BenchmarkActivity --es journey player")

    private fun trace(name: String, start: String) {
        val dir = "/sdcard/Android/data/$pkg/files"
        println(device.executeShellCommand("cmd package compile -m speed-profile -f $pkg"))
        repeat(2) { round ->
            device.executeShellCommand("am force-stop $pkg")
            device.executeShellCommand("rm -rf $dir/lab.trace $dir/lab.trace.done")
            // The first round fills caches, the second is the one that counts.
            device.executeShellCommand("setprop debug.dualsub.trace ${if (round == 0) 0 else 5000}")
            device.executeShellCommand(start)
            Thread.sleep(if (round == 0) 8_000 else 20_000)
        }
        val out = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")!!, "$name-prof.trace")
        out.parentFile?.mkdirs()
        device.executeShellCommand("cp $dir/lab.trace ${out.path}")
        Log.i("Benchmark", "lab trace $name: ${device.executeShellCommand("ls -la $dir ${out.parent}")}")
        device.executeShellCommand("setprop debug.dualsub.trace 0")
        check(out.length() > 0 || device.executeShellCommand("ls -la ${out.path}").contains("prof"))
    }
}
