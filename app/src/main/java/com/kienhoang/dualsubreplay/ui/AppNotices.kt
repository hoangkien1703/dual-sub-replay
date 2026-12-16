package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AppUpdate
import com.kienhoang.dualsubreplay.data.CrashKind
import com.kienhoang.dualsubreplay.data.CrashRecord
import com.kienhoang.dualsubreplay.data.CrashReports
import com.kienhoang.dualsubreplay.data.PROBLEM_REPORT_EMAIL
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.RemoteNotice
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.RemoteSwitches
import com.kienhoang.dualsubreplay.data.UpdateReminder
import com.kienhoang.dualsubreplay.data.problemEmailSubject
import com.kienhoang.dualsubreplay.data.problemEmailUri
import com.kienhoang.dualsubreplay.data.problemIssueUrl
import com.kienhoang.dualsubreplay.data.problemReport
import com.kienhoang.dualsubreplay.data.reminderVisible
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.update.AppUpdater
import com.kienhoang.dualsubreplay.update.PlayUpdateRestart
import com.kienhoang.dualsubreplay.update.UpdateState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The remote notice last closed, as `id:key`, so it stays closed until a different one arrives. */
internal const val REMOTE_NOTICE_CLOSED_PREFERENCE = "remote_notice_closed"

/** Which notice, and which sending of it, so a notice sent again shows again after Close. */
private fun remoteNoticeId(switches: RemoteSwitches): String? = switches.notice?.let { "${it.id}:${switches.noticeKey}" }

private fun saveClosedNotice(
    context: Context,
    noticeId: String?,
) {
    context
        .getSharedPreferences("dual_sub_preferences", 0)
        .edit()
        .putString(REMOTE_NOTICE_CLOSED_PREFERENCE, noticeId)
        .apply()
}

private val RemoteNotice.textRes: Int
    get() =
        when (this) {
            RemoteNotice.YOUTUBE_CHANGED -> R.string.notice_youtube_changed
            RemoteNotice.GOOGLE_TRANSLATE_LIMITED -> R.string.notice_google_translate_limited
            RemoteNotice.UPDATE_RECOMMENDED -> R.string.notice_update_recommended
        }

/**
 * The update reminder, the security update dialog and a remote notice (owner request 2026-10-30), the
 * Google Play build's restart card for a downloaded update (owner pick 2026-12-06), and the card after a
 * crash (owner pick 2026-12-08), and the one-time Ocean theme card (owner request 2026-12-15). They sit
 * over the main screen at the bottom. The security dialog, a remote notice and the crash card show where they
 * happen, never over a playing video; the update banner, the restart card, the Ocean card and the celebrations
 * show only on the YouTube home page and stay until tapped or for [HOME_CARD_SHOW_MS] (owner rule 2026-12-16).
 */
@Composable
internal fun AppNoticesHost() {
    val context = LocalContext.current
    val reminder by AppUpdater.reminder.collectAsState()
    val state by AppUpdater.state.collectAsState()
    // Only whether a video plays: the playback position changes several times a second. Until the first
    // value arrives a video counts as playing, so nothing can flash over one.
    val playing by remember { WebVideoBridge.playback.map { it.isPlaying() }.distinctUntilChanged() }
        .collectAsState(initial = true)
    val switches by RemoteSwitchState.switches.collectAsState()
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var closedNotice by remember { mutableStateOf(preferences.getString(REMOTE_NOTICE_CLOSED_PREFERENCE, null)) }
    val onHome by YouTubeHomePage.onHome.collectAsState()
    val update = (state as? UpdateState.Available)?.update
    // Important notices show where they happen (never over a playing video); the rest only on the YouTube home page.
    val showSecurity = update != null && reminder == UpdateReminder.SECURITY && reminderVisible(reminder, playing)
    val showBanner =
        rememberHomeCardShows(ready = update != null && reminder == UpdateReminder.BANNER, onHome = onHome, key = update?.versionName)
    val showReminder = showSecurity || showBanner
    LaunchedEffect(showReminder, update?.versionName) {
        if (showReminder) AppUpdater.onReminderShown(context)
    }
    if (showSecurity && update != null) SecurityUpdateDialog(update)
    val notice = switches.notice
    val noticeId = remoteNoticeId(switches)
    val showNotice = notice != null && !playing && noticeId != closedNotice
    val restartReady by PlayUpdateRestart.ready.collectAsState()
    val showRestart = rememberHomeCardShows(ready = restartReady, onHome = onHome)
    val crashNotice = rememberCrashNotice(visible = !playing && !showSecurity)
    val showOther = showNotice || showBanner || showRestart || crashNotice != null
    // The Ocean card, then the star and milestone cards, wait until nothing else is shown.
    val lastCard = rememberLastNoticeCard(onHome = onHome, othersShown = showOther || showSecurity)
    if (!showOther && lastCard == null) return
    Box(
        Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CrashCard(crashNotice)
            if (showNotice && notice != null) {
                RemoteNoticeCard(notice) {
                    closedNotice = noticeId
                    saveClosedNotice(context, noticeId)
                }
            }
            if (showBanner && update != null) UpdateBannerCard(update)
            if (showRestart) PlayUpdateRestartCard()
            lastCard?.invoke()
        }
    }
}

@Composable
private fun RemoteNoticeCard(
    notice: RemoteNotice,
    onClose: () -> Unit,
) {
    NoticeCard(Icons.Default.Info, stringResource(notice.textRes), "remote_notice") {
        TextButton(onClick = onClose, modifier = Modifier.testTag("remote_notice_close")) { Text(stringResource(R.string.notice_close)) }
    }
}

/** A crash to ask about, and what Send report does. */
private class CrashNotice(
    val crash: CrashRecord,
    val send: () -> Unit,
)

/**
 * The crash card's state (owner pick 2026-12-08): the crash not asked about yet while [visible], and
 * Report a problem, which Send report opens and which stays open after the card goes.
 */
@Composable
private fun rememberCrashNotice(visible: Boolean): CrashNotice? {
    val crash by CrashReports.pending.collectAsState()
    var reporting by remember { mutableStateOf(false) }
    if (reporting) ReportProblemDialog(onDismiss = { reporting = false })
    val shown = crash?.takeIf { visible } ?: return null
    return CrashNotice(shown) {
        CrashReports.answered()
        reporting = true
    }
}

/** The app closed unexpectedly last time: Not now, or Send report, which opens Report a problem with the crash. */
@Composable
private fun CrashCard(notice: CrashNotice?) {
    if (notice == null) return
    val text = stringResource(if (notice.crash.kind == CrashKind.FREEZE) R.string.crash_notice_froze else R.string.crash_notice_closed)
    NoticeCard(Icons.Default.BugReport, text, "crash_notice") {
        TextButton(onClick = { CrashReports.answered() }, modifier = Modifier.testTag("crash_notice_not_now")) {
            Text(stringResource(R.string.updates_not_now))
        }
        TextButton(onClick = notice.send, modifier = Modifier.testTag("crash_notice_send")) {
            Text(stringResource(R.string.crash_notice_send))
        }
    }
}

/** A newer GitHub version: Skip this version, Not now, or Update. */
@Composable
private fun UpdateBannerCard(update: AppUpdate) {
    val context = LocalContext.current
    NoticeCard(Icons.Default.SystemUpdate, stringResource(R.string.updates_banner, update.versionName), "update_banner") {
        TextButton(onClick = { AppUpdater.skipReminderVersion(context) }, modifier = Modifier.testTag("update_banner_skip")) {
            Text(stringResource(R.string.updates_skip_version))
        }
        TextButton(onClick = { AppUpdater.dismissReminder() }, modifier = Modifier.testTag("update_banner_not_now")) {
            Text(stringResource(R.string.updates_not_now))
        }
        TextButton(onClick = { AppUpdater.updateFromReminder(context) }, modifier = Modifier.testTag("update_banner_update")) {
            Text(stringResource(R.string.updates_update))
        }
    }
}

/** The Google Play build's downloaded update: Restart lets Play install it and open the app again. */
@Composable
private fun PlayUpdateRestartCard() {
    NoticeCard(Icons.Default.SystemUpdate, stringResource(R.string.updates_play_ready), "play_update_ready") {
        TextButton(onClick = { PlayUpdateRestart.notNow() }, modifier = Modifier.testTag("play_update_not_now")) {
            Text(stringResource(R.string.updates_not_now))
        }
        TextButton(onClick = { PlayUpdateRestart.restart() }, modifier = Modifier.testTag("play_update_restart")) {
            Text(stringResource(R.string.updates_restart))
        }
    }
}

@Composable
internal fun NoticeCard(
    icon: ImageVector,
    text: String,
    tag: String,
    actions: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
        }
    }
}

/**
 * A security update: shown at once, then daily for its first days and weekly after; it can always be
 * declined. What was fixed opens the release page (owner request 2026-10-30), so people can check the
 * warning themselves; the dialog stays for when they come back.
 */
@Composable
private fun SecurityUpdateDialog(update: AppUpdate) {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { AppUpdater.dismissReminder() },
        icon = { Icon(Icons.Default.Security, contentDescription = null) },
        title = { Text(stringResource(R.string.updates_security_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.updates_security_message, update.versionName, BuildConfig.VERSION_NAME),
                    modifier = Modifier.testTag("security_update_message"),
                )
                TextButton(
                    onClick = { noBrowser = !openExternalPage(context, update.pageUrl) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.testTag("security_update_details"),
                ) {
                    Text(stringResource(R.string.updates_security_details), style = MaterialTheme.typography.labelLarge)
                }
                if (noBrowser) Text(stringResource(R.string.navigation_no_browser), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { AppUpdater.updateFromReminder(context) }, modifier = Modifier.testTag("security_update_update")) {
                Text(stringResource(R.string.updates_update))
            }
        },
        dismissButton = {
            TextButton(onClick = { AppUpdater.dismissReminder() }, modifier = Modifier.testTag("security_update_not_now")) {
                Text(stringResource(R.string.updates_not_now))
            }
        },
    )
}

/**
 * Menu → Report a problem (owner decision 2026-10-30, no server): shows exactly what would be sent, and
 * Open GitHub fills a new bug report with it for the person to read, change and send themselves.
 */
@Composable
internal fun ReportProblemDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val entries by ProblemLog.entries.collectAsState()
    val crash by CrashReports.last.collectAsState()
    val device = "${Build.MANUFACTURER} ${Build.MODEL}"
    val android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val report = remember(entries, crash) { problemReport(BuildConfig.VERSION_NAME, android, device, entries, crash) }
    var copied by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var noBrowser by remember { mutableStateOf(false) }
    var noEmailApp by remember { mutableStateOf(false) }
    val copy = {
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("DualSub Replay", report)))
            copied = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(stringResource(R.string.report_problem_title), onClose = onDismiss) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_problem_intro), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.size(12.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        report,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(8.dp).testTag("problem_report_text"),
                    )
                }
                if (opened) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(R.string.report_problem_also_copied),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("report_problem_also_copied"),
                    )
                }
                if (noBrowser) {
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.navigation_no_browser), style = MaterialTheme.typography.bodySmall)
                }
                if (noEmailApp) {
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.report_problem_no_email), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { noEmailApp = !sendProblemEmail(context, report) },
                modifier = Modifier.testTag("report_problem_email"),
            ) { Text(stringResource(R.string.report_problem_email)) }
            TextButton(
                onClick = {
                    // Copied too: an app that takes GitHub links (such as GitHub's own) shows an empty form.
                    copy()
                    opened = true
                    noBrowser = !openInBrowser(context, problemIssueUrl(report, BuildConfig.VERSION_NAME, device))
                },
                modifier = Modifier.testTag("report_problem_open"),
            ) { Text(stringResource(R.string.report_problem_open)) }
        },
        dismissButton = {
            TextButton(
                onClick = { copy() },
                modifier = Modifier.testTag("report_problem_copy"),
            ) { Text(stringResource(if (copied) R.string.report_problem_copied else R.string.report_problem_copy)) }
        },
    )
}

/** Chrome first for the in-app tab, so a GitHub sign-in made in Chrome is already there (owner choice 2026-10-30). */
private const val CHROME_PACKAGE = "com.android.chrome"

/**
 * Opens [url] in a browser rather than an app that claims GitHub links: GitHub's own app opens a new
 * issue without the details the address fills in. It prefers an in-app tab of Chrome, then of the
 * default browser (a tab shares that browser's sign-ins), then the default browser itself, then any app;
 * false when nothing can open it.
 */
internal fun openInBrowser(
    context: Context,
    url: String,
): Boolean {
    val tabBrowser =
        CustomTabsClient.getPackageName(context, listOf(CHROME_PACKAGE), true)
            ?: CustomTabsClient.getPackageName(context, emptyList(), false)
    if (tabBrowser != null) {
        try {
            val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
            tab.intent.setPackage(tabBrowser)
            tab.launchUrl(context, url.toUri())
            return true
        } catch (_: ActivityNotFoundException) {
            // Falls through to a plain browser.
        }
    }
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val browser = Intent(view).apply { selector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER) }
    return try {
        context.startActivity(browser)
        true
    } catch (_: ActivityNotFoundException) {
        openExternalPage(context, url)
    }
}

/**
 * Send by email: the phone's mail app with the project's address, subject and report filled in; the
 * person reads and sends it. False when no mail app is set up.
 */
private fun sendProblemEmail(
    context: Context,
    report: String,
): Boolean {
    val email =
        Intent(Intent.ACTION_SENDTO, problemEmailUri(report, BuildConfig.VERSION_NAME).toUri())
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(PROBLEM_REPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, problemEmailSubject(BuildConfig.VERSION_NAME))
            .putExtra(Intent.EXTRA_TEXT, report)
    return try {
        context.startActivity(email)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
