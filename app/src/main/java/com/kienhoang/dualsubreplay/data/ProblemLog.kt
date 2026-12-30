package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.URLEncoder
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Which part of the app a problem came from. Its label is English: the report goes to the project's GitHub. */
internal enum class ProblemArea(
    val label: String,
) {
    GOOGLE_TRANSLATE("Google Translate"),
    AI_TRANSLATION("AI translation"),
    CAPTIONS("Captions"),
    APP_UPDATE("App update"),
    REMOTE_SWITCHES("Remote switches"),
    VIDEO_OPEN("Slow video open"),
    EARPHONE_BUTTON("Earphone button"),
    BLANK_PAGE("Blank YouTube page"),
    ROW_SWIPE("Video row swipe"),
}

/** One problem, [count] times in a row, the last at [timeMs]. */
internal data class ProblemEntry(
    val timeMs: Long,
    val area: ProblemArea,
    val code: String,
    val count: Int = 1,
)

internal const val MAX_PROBLEM_ENTRIES = 50
private const val MAX_PROBLEM_CODE_CHARS = 280

/** Report a problem's GitHub address stays well under what browsers and GitHub accept. */
internal const val MAX_PROBLEM_REPORT_URL_CHARS = 6_000

/** The problems shown in a report; older ones stay in the log only. */
private const val PROBLEMS_IN_REPORT = 20

private val UNSAFE_CODE_CHARS = Regex("[^A-Za-z0-9 _.:/()=,;+-]")

/**
 * A problem's code: callers pass only step names, HTTP statuses, exception class names and Google
 * addresses (never video IDs, titles, subtitle or translated text); this also drops any other
 * character and long text, so a code stays a short technical label.
 */
internal fun problemCode(raw: String): String = raw.replace(UNSAFE_CODE_CHARS, "_").trim().take(MAX_PROBLEM_CODE_CHARS)

/**
 * Why a video got no full transcript: the page's [problem], the download's error kind, then where the
 * page looked ([PageTranscriptSource.problemDetail]: fixed words and counts), so a report that comes
 * without a screenshot still shows which step failed.
 */
internal fun captionProblemCode(
    problem: PageTranscriptProblem?,
    detail: String?,
    download: String,
): String = listOfNotNull("page ${problem?.name ?: "none"}", "download $download", detail).joinToString("; ")

/** [entries] with one more problem; the same problem again only counts up. */
internal fun withProblem(
    entries: List<ProblemEntry>,
    area: ProblemArea,
    code: String,
    nowMs: Long,
    max: Int = MAX_PROBLEM_ENTRIES,
): List<ProblemEntry> {
    val last = entries.lastOrNull()
    if (last != null && last.area == area && last.code == code) {
        return entries.dropLast(1) + last.copy(timeMs = nowMs, count = last.count + 1)
    }
    return (entries + ProblemEntry(nowMs, area, code)).takeLast(max)
}

internal fun encodeProblems(entries: List<ProblemEntry>): String =
    entries.joinToString("") { "${it.timeMs}\t${it.area.name}\t${it.count}\t${it.code}\n" }

/** The saved log; a damaged line is left out. */
internal fun decodeProblems(text: String): List<ProblemEntry> =
    text
        .lineSequence()
        .mapNotNull { line ->
            val parts = line.split('\t', limit = 4)
            if (parts.size != 4) return@mapNotNull null
            val area = ProblemArea.entries.firstOrNull { it.name == parts[1] } ?: return@mapNotNull null
            val time = parts[0].toLongOrNull() ?: return@mapNotNull null
            val count = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            ProblemEntry(time, area, problemCode(parts[3]), count)
        }.toList()
        .takeLast(MAX_PROBLEM_ENTRIES)

/**
 * What Report a problem shows and sends: the app, Android and phone, the last crash from the past
 * [CRASH_REPORT_DAYS] days (where in the code, never what was on screen), then the recent problems.
 */
internal fun problemReport(
    appVersion: String,
    androidVersion: String,
    device: String,
    entries: List<ProblemEntry>,
    crash: CrashRecord? = null,
): String =
    buildString {
        appendLine("App: $appVersion")
        appendLine("Android: $androidVersion")
        appendLine("Phone: $device")
        appendLine()
        if (crash != null) {
            val time = Instant.ofEpochMilli(crash.timeMs).truncatedTo(ChronoUnit.MINUTES)
            appendLine("${crash.kind.label} (UTC): $time, app ${crash.appVersion}")
            appendLine(crash.details)
            appendLine()
        }
        if (entries.isEmpty()) {
            appendLine("No problems recorded recently.")
        } else {
            appendLine("Recent problems (UTC, newest last):")
            entries.takeLast(PROBLEMS_IN_REPORT).forEach { entry ->
                val time = Instant.ofEpochMilli(entry.timeMs).truncatedTo(ChronoUnit.MINUTES)
                val times = if (entry.count > 1) " (x${entry.count})" else ""
                appendLine("- $time ${entry.area.label}: ${entry.code}$times")
            }
        }
    }.trimEnd()

/**
 * Report a problem → Send by email goes here (owner decision 2026-10-30: most people have no GitHub
 * account). The project's own inbox for app reports, not a personal one; it is in every APK, so keep it.
 */
internal const val PROBLEM_REPORT_EMAIL = "dualsubreplay.help@gmail.com"

/** A `mailto:` address with the report as subject and body, for mail apps that ignore the intent's extras. */
internal fun problemEmailUri(
    report: String,
    appVersion: String,
): String = "mailto:$PROBLEM_REPORT_EMAIL?subject=${urlEncoded(problemEmailSubject(appVersion))}&body=${urlEncoded(report)}"

/** English, like the report: it is for the project, not the person sending it. */
internal fun problemEmailSubject(appVersion: String): String = "Linami problem report ($appVersion)"

/**
 * Report this answer (Google Play's rules for AI apps, owner pick 2026-11-21): the AI answer the person
 * flagged, at most [MAX_REPORTED_ANSWER_CHARS] of it, and why. English, like a problem report.
 */
internal fun aiAnswerReportBody(
    reason: String,
    answer: String,
    appVersion: String,
): String {
    val shown = if (answer.length > MAX_REPORTED_ANSWER_CHARS) answer.take(MAX_REPORTED_ANSWER_CHARS) + "…" else answer
    return "Reason: $reason\nApp version: $appVersion\n\nAI answer:\n$shown"
}

internal fun aiAnswerReportSubject(appVersion: String): String = "Linami AI answer report ($appVersion)"

/** A `mailto:` address for an AI answer report, for mail apps that ignore the intent's extras. */
internal fun aiAnswerReportEmailUri(
    body: String,
    appVersion: String,
): String = "mailto:$PROBLEM_REPORT_EMAIL?subject=${urlEncoded(aiAnswerReportSubject(appVersion))}&body=${urlEncoded(body)}"

/** Keeps the `mailto:` address short enough for every mail app. */
internal const val MAX_REPORTED_ANSWER_CHARS = 1_500

private fun urlEncoded(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/**
 * A new GitHub issue from the bug report form with [report] filled in. The person reads and sends it
 * themselves; the oldest problems are left out until the address fits [MAX_PROBLEM_REPORT_URL_CHARS].
 */
internal fun problemIssueUrl(
    report: String,
    appVersion: String,
    device: String,
): String {
    val base =
        "https://github.com/$UPDATE_REPOSITORY/issues/new?template=bug_report.yml" +
            "&app-version=${urlEncoded(appVersion)}&device=${urlEncoded(device)}&evidence="
    val lines = report.lines().toMutableList()
    while (base.length + urlEncoded(lines.joinToString("\n")).length > MAX_PROBLEM_REPORT_URL_CHARS) {
        val oldest = lines.indexOfFirst { it.startsWith("- ") }
        if (oldest < 0) break
        lines.removeAt(oldest)
    }
    return (base + urlEncoded(lines.joinToString("\n"))).take(MAX_PROBLEM_REPORT_URL_CHARS)
}

/**
 * The app's private problem log (owner decision 2026-10-30): no server and no automatic upload. It
 * keeps the last [MAX_PROBLEM_ENTRIES] problems in the cache folder, which Android leaves out of
 * backups and may clear; Report a problem shows them so a person can send them on GitHub.
 */
internal object ProblemLog {
    private val mutableEntries = MutableStateFlow<List<ProblemEntry>>(emptyList())
    val entries: StateFlow<List<ProblemEntry>> = mutableEntries.asStateFlow()

    @Volatile private var file: File? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Reads the saved log once; problems recorded before this are kept after it. */
    fun init(cacheDirectory: File) {
        if (file != null) return
        val saved = File(cacheDirectory, "problem-log.txt")
        file = saved
        writer.launch {
            val loaded = runCatching { if (saved.exists()) decodeProblems(saved.readText()) else emptyList() }.getOrDefault(emptyList())
            mutableEntries.update { (loaded + it).takeLast(MAX_PROBLEM_ENTRIES) }
        }
    }

    fun record(
        area: ProblemArea,
        code: String,
    ) {
        mutableEntries.update { withProblem(it, area, problemCode(code), System.currentTimeMillis()) }
        save()
    }

    fun clear() {
        mutableEntries.value = emptyList()
        save()
    }

    private fun save() {
        val saved = file ?: return
        writer.launch { runCatching { saved.writeText(encodeProblems(entries.value)) } }
    }
}
