package com.kienhoang.dualsubreplay.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** How the app last closed by itself. Its label is English, like the rest of a problem report. */
internal enum class CrashKind(
    val label: String,
) {
    CRASH("Last crash"),
    FREEZE("Last freeze (app not responding)"),
    NATIVE_CRASH("Last native crash"),
}

/** One time the app closed unexpectedly: when, in which version, and where in the code. */
internal data class CrashRecord(
    val timeMs: Long,
    val kind: CrashKind,
    val appVersion: String,
    val details: String,
)

/** A crash shows in Report a problem for this long after it happened. */
internal const val CRASH_REPORT_DAYS = 7

internal const val MAX_CRASH_DETAIL_CHARS = 2_500
private const val MAX_CRASH_MESSAGE_CHARS = 160
private const val FRAMES_PER_CAUSE = 8
private const val EXTRA_APP_FRAMES = 4
private const val MAX_CAUSES = 4
private const val MAX_ANR_LINES = 25
private const val APP_PACKAGE = "com.kienhoang.dualsubreplay"

/**
 * Errors whose message is the library's or the app's own wording (indexes, states, sizes). Any other
 * message, such as a JSON, number or file error, can quote subtitle text, a word or an address, so it is
 * left out and only the error's name is kept.
 */
private val MESSAGE_SAFE_ERRORS =
    setOf(
        "java.lang.IndexOutOfBoundsException",
        "java.lang.ArrayIndexOutOfBoundsException",
        "java.lang.StringIndexOutOfBoundsException",
        "java.lang.IllegalStateException",
        "java.lang.IllegalArgumentException",
        "java.lang.NullPointerException",
        "java.lang.ClassCastException",
        "java.lang.ArithmeticException",
        "java.lang.UnsupportedOperationException",
        "java.lang.OutOfMemoryError",
        "java.lang.StackOverflowError",
        "java.util.ConcurrentModificationException",
        "java.util.NoSuchElementException",
        "kotlin.KotlinNullPointerException",
        "kotlin.UninitializedPropertyAccessException",
    )

private val ADDRESS = Regex("""[A-Za-z][A-Za-z0-9+.-]*://\S+""")
private val QUOTED = Regex("\"[^\"]*\"|'[^']*'|“[^”]*”|「[^」]*」")
private val CONTROL = Regex("""\s+""")

/**
 * The message of [errorClass], or null when it may carry personal text: only [MESSAGE_SAFE_ERRORS] keep
 * one, with addresses and quoted text taken out and at most [MAX_CRASH_MESSAGE_CHARS] characters.
 */
internal fun crashMessage(
    errorClass: String,
    message: String?,
): String? {
    if (message.isNullOrBlank() || errorClass !in MESSAGE_SAFE_ERRORS) return null
    return message
        .replace(ADDRESS, "<address>")
        .replace(QUOTED, "<text>")
        .replace(CONTROL, " ")
        .trim()
        .take(MAX_CRASH_MESSAGE_CHARS)
        .ifBlank { null }
}

private fun StackTraceElement.line(): String = "    at $className.$methodName(${fileName ?: "Unknown"}:$lineNumber)"

/**
 * Where [error] happened: each cause's name, its safe message and its first frames, plus the app's own
 * frames further down, at most [MAX_CRASH_DETAIL_CHARS]. Thread names are left out (a network thread's
 * name can hold an address).
 */
internal fun crashDetails(
    error: Throwable,
    onMainThread: Boolean,
): String =
    buildString {
        appendLine(if (onMainThread) "Thread: main" else "Thread: background")
        var current: Throwable? = error
        var causes = 0
        val seen = mutableSetOf<Throwable>()
        while (current != null && causes < MAX_CAUSES && seen.add(current)) {
            val name = current.javaClass.name
            val message = crashMessage(name, current.message)
            if (causes > 0) append("Caused by: ")
            appendLine(if (message != null) "$name: $message" else name)
            val frames = current.stackTrace
            val shown = frames.take(FRAMES_PER_CAUSE).toMutableList()
            frames
                .drop(FRAMES_PER_CAUSE)
                .filter { it.className.startsWith(APP_PACKAGE) }
                .take(EXTRA_APP_FRAMES)
                .let(shown::addAll)
            shown.forEach { appendLine(it.line()) }
            if (frames.size > shown.size) appendLine("    ... ${frames.size - shown.size} more")
            current = current.cause
            causes++
        }
    }.trimEnd().take(MAX_CRASH_DETAIL_CHARS)

/**
 * The main thread's part of an ANR trace (Android 11+): its header and stack lines, at most
 * [MAX_ANR_LINES]. Other threads, the process's open files and memory are left out.
 */
internal fun anrMainThread(trace: String): String {
    val lines = trace.lines()
    val start = lines.indexOfFirst { it.startsWith("\"main\"") }
    if (start < 0) return "Main thread not found in the trace."
    return lines
        .drop(start)
        .takeWhile { it.isNotBlank() }
        .filter { it.startsWith("\"main\"") || it.trimStart().startsWith("at ") || it.trimStart().startsWith("- ") }
        .take(MAX_ANR_LINES)
        .joinToString("\n") { if (it.startsWith("\"main\"")) it else it.replace(ADDRESS, "<address>").replace(QUOTED, "<text>") }
        .take(MAX_CRASH_DETAIL_CHARS)
}

internal fun encodeCrash(crash: CrashRecord): String =
    "${crash.timeMs}\t${crash.kind.name}\t${problemCode(crash.appVersion)}\n${crash.details}"

/** A saved crash; null when the file is damaged. */
internal fun decodeCrash(text: String): CrashRecord? {
    val header = text.substringBefore('\n').split('\t')
    if (header.size != 3) return null
    val time = header[0].toLongOrNull() ?: return null
    val kind = CrashKind.entries.firstOrNull { it.name == header[1] } ?: return null
    return CrashRecord(time, kind, header[2], text.substringAfter('\n', "").take(MAX_CRASH_DETAIL_CHARS))
}

/** Whether Report a problem still includes [crash]. */
internal fun crashIsRecent(
    crash: CrashRecord,
    nowMs: Long,
): Boolean = nowMs - crash.timeMs in 0..CRASH_REPORT_DAYS * DAY_MS

/**
 * The newest freeze or native crash among Android's records of how the app closed (Android 11+), after
 * [sinceMs]. Plain crashes are left out: the app's own catcher saves those with more detail.
 */
@RequiresApi(Build.VERSION_CODES.R)
private fun newestExit(
    exits: List<ApplicationExitInfo>,
    packageName: String,
    sinceMs: Long,
    appVersion: String,
): CrashRecord? {
    val exit =
        exits
            .filter { it.timestamp > sinceMs && it.processName == packageName }
            .filter { it.reason == ApplicationExitInfo.REASON_ANR || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
            .maxByOrNull { it.timestamp } ?: return null
    return if (exit.reason == ApplicationExitInfo.REASON_ANR) {
        val trace = runCatching { exit.traceInputStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
        CrashRecord(exit.timestamp, CrashKind.FREEZE, appVersion, trace?.let(::anrMainThread) ?: "No trace from Android.")
    } else {
        CrashRecord(exit.timestamp, CrashKind.NATIVE_CRASH, appVersion, "Signal ${exit.status}")
    }
}

/**
 * Crash reports (owner pick 2026-12-08): no library, no server and no automatic upload. When the app
 * crashes, it saves where in the code that happened, in its cache folder; Android 11+ also tells it
 * about freezes (ANR) and native crashes. The next time the app opens, one card offers Send report,
 * which opens Report a problem with the crash in it for the person to send themselves.
 */
internal object CrashReports {
    private const val FOLDER = "crash-report"
    private const val PENDING = "pending.txt"
    private const val LAST = "last.txt"
    private const val EXITS_CHECKED_PREFERENCE = "crash_exits_checked_at"
    private const val SAFE_START = "safe-start"

    private val mutablePending = MutableStateFlow<CrashRecord?>(null)

    /** A crash the person has not been asked about yet: the card shows while this is set. */
    val pending: StateFlow<CrashRecord?> = mutablePending.asStateFlow()

    private val mutableLast = MutableStateFlow<CrashRecord?>(null)

    /** The newest crash, which Report a problem includes for [CRASH_REPORT_DAYS] days. */
    val last: StateFlow<CrashRecord?> = mutableLast.asStateFlow()

    @Volatile private var folder: File? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Catches crashes from now on and reads the one saved last time. Only the first call does anything. */
    fun install(
        context: Context,
        appVersion: String,
    ) {
        if (folder != null) return
        val directory = File(context.cacheDir, FOLDER)
        folder = directory
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val onMain = thread === Looper.getMainLooper().thread
                save(PENDING, CrashRecord(System.currentTimeMillis(), CrashKind.CRASH, appVersion, crashDetails(error, onMain)))
            }
            runCatching { File(directory, SAFE_START).createNewFile() }
            previous?.uncaughtException(thread, error)
        }
        val app = context.applicationContext
        io.launch { load(app, appVersion) }
    }

    private fun load(
        context: Context,
        appVersion: String,
    ) {
        var pending = read(PENDING)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val exit = readExit(context, appVersion)
            if (exit != null && (pending == null || exit.timeMs > pending.timeMs)) {
                pending = exit
                save(PENDING, exit)
            }
        }
        val last = pending ?: read(LAST)
        mutableLast.value = last?.takeIf { crashIsRecent(it, System.currentTimeMillis()) }
        mutablePending.value = pending
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun readExit(
        context: Context,
        appVersion: String,
    ): CrashRecord? {
        val preferences = context.getSharedPreferences("dual_sub_preferences", 0)
        val since = preferences.getLong(EXITS_CHECKED_PREFERENCE, 0L)
        val now = System.currentTimeMillis()
        preferences.edit().putLong(EXITS_CHECKED_PREFERENCE, now).apply()
        // The first check only sets the starting point, so exits from before this version are not shown.
        if (since == 0L) return null
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val exits = runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, 10) }.getOrNull() ?: return null
        return newestExit(exits, context.packageName, since, appVersion)
    }

    /**
     * True once after the app crashed (owner OK 2026-12-08): the next start opens YouTube's home page
     * instead of the last page, so a page that crashes the app can't do it again on every start.
     */
    fun takeSafeStart(): Boolean {
        val mark = folder?.let { File(it, SAFE_START) } ?: return false
        return runCatching { mark.exists() && mark.delete() }.getOrDefault(false)
    }

    /** The card was answered (Send report or Not now): it does not show again for this crash. */
    fun answered() {
        val crash = mutablePending.value ?: return
        mutablePending.value = null
        io.launch {
            save(LAST, crash)
            folder?.let { File(it, PENDING).delete() }
        }
    }

    /** For tests: shows the card for [crash] without a real crash. */
    internal fun showForTest(crash: CrashRecord?) {
        mutablePending.value = crash
        mutableLast.value = crash
    }

    private fun read(name: String): CrashRecord? {
        val file = folder?.let { File(it, name) } ?: return null
        return runCatching { if (file.exists()) decodeCrash(file.readText()) else null }.getOrNull()
    }

    private fun save(
        name: String,
        crash: CrashRecord,
    ) {
        val directory = folder ?: return
        runCatching {
            directory.mkdirs()
            File(directory, name).writeText(encodeCrash(crash))
        }
    }
}
