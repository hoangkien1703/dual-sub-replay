package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class CrashReportsTest {
    private val time = 1_800_000_000_000L

    private fun frame(
        className: String,
        line: Int,
    ) = StackTraceElement(className, "run", "${className.substringAfterLast('.')}.kt", line)

    @Test
    fun onlyLibraryWordedMessagesAreKeptAndScrubbed() {
        assertEquals(
            "Index 5 out of bounds for length 3",
            crashMessage("java.lang.IndexOutOfBoundsException", "Index 5 out of bounds for length 3"),
        )
        assertEquals(
            "Could not open <address> for <text>",
            crashMessage("java.lang.IllegalStateException", "Could not open https://www.youtube.com/watch?v=abc for \"こんにちは\""),
        )
        // A JSON or number error can quote subtitle text: only its name is kept.
        assertNull(crashMessage("org.json.JSONException", "Expected ':' after Hello world at character 12"))
        assertNull(crashMessage("java.lang.NumberFormatException", "For input string: secret"))
        assertNull(crashMessage("java.lang.IllegalStateException", "   "))
        assertEquals(160, crashMessage("java.lang.IllegalStateException", "x".repeat(500))!!.length)
        assertFalse(crashMessage("java.lang.IllegalStateException", "a\nb\tc")!!.contains('\n'))
    }

    @Test
    fun detailsListCausesTheirFirstFramesAndTheAppsOwnFrames() {
        val cause = IllegalStateException("Check failed.")
        cause.stackTrace = arrayOf(frame("com.kienhoang.dualsubreplay.data.SubtitleStore", 12))
        val error = RuntimeException("Wrapped https://example.com/private", cause)
        val library = (1..20).map { frame("androidx.compose.runtime.Recomposer", it) }
        error.stackTrace = (library + frame("com.kienhoang.dualsubreplay.ui.AppViewModel", 99)).toTypedArray()
        val details = crashDetails(error, onMainThread = true)
        val lines = details.lines()
        assertEquals("Thread: main", lines[0])
        // RuntimeException's message is not on the safe list, so the address never shows.
        assertEquals("java.lang.RuntimeException", lines[1])
        assertEquals("    at androidx.compose.runtime.Recomposer.run(Recomposer.kt:1)", lines[2])
        assertTrue("    at com.kienhoang.dualsubreplay.ui.AppViewModel.run(AppViewModel.kt:99)" in lines)
        assertTrue("    ... 12 more" in lines)
        assertTrue("Caused by: java.lang.IllegalStateException: Check failed." in lines)
        assertTrue(lines.last().endsWith("SubtitleStore.run(SubtitleStore.kt:12)"))
        assertFalse(details.contains("example.com"))
        assertTrue(crashDetails(error, onMainThread = false).startsWith("Thread: background"))
    }

    @Test
    fun detailsStayShortEvenForDeepOrLoopingCauses() {
        val first = IllegalStateException("a")
        val second = IllegalStateException("b", first)
        first.initCause(second)
        first.stackTrace = Array(500) { frame("com.kienhoang.dualsubreplay.X", it) }
        val details = crashDetails(first, onMainThread = true)
        assertTrue(details.length <= MAX_CRASH_DETAIL_CHARS)
        assertEquals(2, details.lines().count { it.startsWith("java.lang") || it.startsWith("Caused by") })
    }

    @Test
    fun anANRTraceKeepsOnlyTheMainThread() {
        val trace =
            """
            ----- pid 123 at 2027-01-15 08:00:00 -----
            Cmd line: com.kienhoang.dualsubreplay
            open files: /data/user/0/com.kienhoang.dualsubreplay/cache/secret.txt

            "main" prio=5 tid=1 Blocked
              | group="main" sCount=1 ucsCount=0 flags=1 obj=0x72d1e5b8 self=0xb4000071
              at com.kienhoang.dualsubreplay.data.SubtitleStore.load(SubtitleStore.kt:40)
              - waiting to lock <0x0c3f> (a java.lang.Object) held by thread 12
              at com.kienhoang.dualsubreplay.ui.AppViewModel.open(AppViewModel.kt:10)

            "OkHttp https://www.youtube.com/watch?v=abc" prio=5 tid=12 Runnable
              at okhttp3.internal.Foo.bar(Foo.kt:1)
            """.trimIndent()
        val main = anrMainThread(trace)
        assertEquals(
            listOf(
                "\"main\" prio=5 tid=1 Blocked",
                "  at com.kienhoang.dualsubreplay.data.SubtitleStore.load(SubtitleStore.kt:40)",
                "  - waiting to lock <0x0c3f> (a java.lang.Object) held by thread 12",
                "  at com.kienhoang.dualsubreplay.ui.AppViewModel.open(AppViewModel.kt:10)",
            ),
            main.lines(),
        )
        assertEquals("Main thread not found in the trace.", anrMainThread("nothing"))
    }

    @Test
    fun aSavedCrashReadsBackAndADamagedOneIsIgnored() {
        val crash = CrashRecord(time, CrashKind.FREEZE, "1.9.40", "Thread: main\njava.lang.IllegalStateException")
        assertEquals(crash, decodeCrash(encodeCrash(crash)))
        assertNull(decodeCrash("garbage"))
        assertNull(decodeCrash("1\tNOPE\t1.0\nx"))
        assertNull(decodeCrash("x\tCRASH\t1.0\nx"))
    }

    @Test
    fun aCrashStaysInReportsForAWeek() {
        val crash = CrashRecord(time, CrashKind.CRASH, "1.9.40", "x")
        assertTrue(crashIsRecent(crash, time + 6L * 24 * 60 * 60 * 1000))
        assertFalse(crashIsRecent(crash, time + 8L * 24 * 60 * 60 * 1000))
        assertFalse(crashIsRecent(crash, time - 1))
    }

    @Test
    fun theReportPutsTheCrashBeforeTheProblemsAndGitHubKeepsIt() {
        val crash =
            CrashRecord(
                time,
                CrashKind.CRASH,
                "1.9.40",
                "Thread: main\njava.lang.IllegalStateException\n    at com.kienhoang.dualsubreplay.X.run(X.kt:1)",
            )
        val problems =
            (1..20).map {
                ProblemEntry(time + it, ProblemArea.GOOGLE_TRANSLATE, "translate.googleapis.com: HTTP 429 number $it ".repeat(3))
            }
        val report = problemReport("1.9.40", "16 (API 36)", "Google Pixel 8", problems, crash)
        assertTrue(report.contains("Phone: Google Pixel 8\n\nLast crash (UTC): 2027-01-15T08:00:00Z, app 1.9.40\nThread: main\n"))
        assertTrue(report.indexOf("Last crash") < report.indexOf("Recent problems"))
        val url = problemIssueUrl(report, "1.9.40", "Google Pixel 8")
        assertTrue(url.length <= MAX_PROBLEM_REPORT_URL_CHARS)
        // Oldest problems are dropped to fit; the crash stays.
        assertTrue(URLDecoder.decode(url.substringAfter("&evidence="), "UTF-8").contains("X.run(X.kt:1)"))
        assertFalse(problemReport("1", "2", "3", emptyList()).contains("Last crash"))
    }
}
