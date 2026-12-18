package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.data.UPDATE_PREVIEW_PAGE_URL
import com.kienhoang.dualsubreplay.data.UPDATE_RELEASES_PAGE_URL
import com.kienhoang.dualsubreplay.data.UpdateChannel
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.update.APP_AUTO_UPDATE_PREFERENCE
import com.kienhoang.dualsubreplay.update.AppUpdater
import com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE
import com.kienhoang.dualsubreplay.update.UpdateProblem
import com.kienhoang.dualsubreplay.update.UpdateState
import com.kienhoang.dualsubreplay.update.canUpdateItself

/** The drawer's Check for updates row: it asks GitHub only when tapped; the Play build asks Google Play. */
@Composable
internal fun CheckForUpdatesRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val available =
        when (val current = state) {
            is UpdateState.Available -> current.update.versionName
            is UpdateState.Ready -> current.update.versionName
            else -> null
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .clickable(role = Role.Button) {
                    onOpen()
                    // Google Play updates the Play build: it asks Play, which offers a waiting update or opens the Play Store page.
                    if (AppUpdater.channel(context) == UpdateChannel.GooglePlay) {
                        AppUpdater.check(context)
                        return@clickable
                    }
                    AppUpdater.showDialog()
                    if (state !is UpdateState.Available && state !is UpdateState.Ready && state !is UpdateState.Downloading) {
                        AppUpdater.check(context)
                    }
                }.testTag("check_for_updates")
                .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.SystemUpdate,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(stringResource(R.string.updates_check), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (available != null) {
                    stringResource(R.string.updates_available_short, available)
                } else {
                    stringResource(R.string.updates_version, BuildConfig.VERSION_NAME)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (available != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The update dialog, shown from the drawer or when an automatic update waits for a tap. */
@Composable
internal fun AppUpdateDialogHost(channel: UpdateChannel = AppUpdater.channel(LocalContext.current)) {
    if (IS_PLAY_BUILD) return
    val visible by AppUpdater.dialogVisible.collectAsState()
    if (!visible) return
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    var noBrowser by remember { mutableStateOf(false) }
    val close = { AppUpdater.hideDialog() }
    val open = { url: String -> noBrowser = !openExternalPage(context, url) }
    if (!canUpdateItself(channel)) {
        val why = if (channel == UpdateChannel.UnsupportedDevice) R.string.updates_unsupported_device else R.string.updates_unsupported
        AlertDialog(
            onDismissRequest = close,
            title = { DialogTitle(stringResource(R.string.updates_check), onClose = close) },
            text = { UpdateMessage(stringResource(why), noBrowser) },
            confirmButton = { UpdateButton(R.string.updates_open_github, "update_open_github") { open(UPDATE_RELEASES_PAGE_URL) } },
        )
        return
    }
    val current = state
    AlertDialog(
        onDismissRequest = close,
        // The X hides the dialog like Not now; a download or a ready update carries on.
        title = { DialogTitle(stringResource(R.string.updates_check), onClose = close) },
        text = { UpdateDialogText(current, noBrowser) },
        confirmButton = { UpdateConfirmButton(current, close) },
        dismissButton = {
            when (current) {
                is UpdateState.Available ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        UpdateButton(R.string.updates_whats_new, "update_whats_new") { open(current.update.pageUrl) }
                        UpdateButton(R.string.updates_not_now, "update_not_now", close)
                    }
                is UpdateState.Ready, is UpdateState.Failed -> UpdateButton(R.string.updates_not_now, "update_not_now", close)
                UpdateState.UpToDate ->
                    UpdateButton(R.string.updates_whats_new, "update_whats_new") {
                        open(if (channel is UpdateChannel.Preview) UPDATE_PREVIEW_PAGE_URL else UPDATE_RELEASES_PAGE_URL)
                    }
                else -> Unit
            }
        },
    )
}

@Composable
private fun UpdateButton(
    label: Int,
    tag: String,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(stringResource(label)) }
}

@Composable
private fun UpdateDialogText(
    current: UpdateState,
    noBrowser: Boolean,
) {
    val context = LocalContext.current
    when (current) {
        UpdateState.Idle, UpdateState.Checking -> Busy(stringResource(R.string.updates_checking), null)
        UpdateState.UpToDate -> UpdateMessage(stringResource(R.string.updates_up_to_date, BuildConfig.VERSION_NAME), noBrowser)
        is UpdateState.Available ->
            UpdateMessage(
                stringResource(R.string.updates_available, current.update.versionName, BuildConfig.VERSION_NAME) +
                    sizeLine(context, current.update.downloadBytes) + "\n\n" + stringResource(R.string.updates_first_time_note),
                noBrowser,
            )
        is UpdateState.Downloading ->
            Busy(stringResource(R.string.updates_downloading, current.update.versionName), current.progress ?: -1f)
        is UpdateState.Ready -> UpdateMessage(stringResource(R.string.updates_ready, current.update.versionName), noBrowser)
        is UpdateState.Installing -> Busy(stringResource(R.string.updates_installing), null)
        is UpdateState.Failed -> UpdateMessage(stringResource(current.problem.messageRes), noBrowser)
    }
}

@Composable
private fun UpdateConfirmButton(
    current: UpdateState,
    close: () -> Unit,
) {
    val context = LocalContext.current
    when (current) {
        is UpdateState.Available ->
            UpdateButton(R.string.updates_update, "update_download") { AppUpdater.download(context, current.update) }
        is UpdateState.Ready ->
            UpdateButton(R.string.updates_install, "update_install") { AppUpdater.install(context, current.update, current.file) }
        is UpdateState.Failed ->
            UpdateButton(R.string.updates_try_again, "update_try_again") {
                when {
                    current.file != null && current.update != null -> AppUpdater.install(context, current.update, current.file)
                    // GitHub first: a newer version replaces a half download of an older one.
                    current.update != null -> AppUpdater.retryDownload(context)
                    else -> AppUpdater.check(context)
                }
            }
        // Up to date: only What's new is left beside the X.
        UpdateState.UpToDate -> Unit
        // Hiding keeps a download or an install going.
        else -> UpdateButton(R.string.updates_hide, "update_hide", close)
    }
}

private fun sizeLine(
    context: android.content.Context,
    bytes: Long,
): String = if (bytes > 0) " (" + Formatter.formatShortFileSize(context, bytes) + ")" else ""

private val UpdateProblem.messageRes: Int
    get() =
        when (this) {
            UpdateProblem.OFFLINE -> R.string.updates_problem_offline
            UpdateProblem.INTERRUPTED -> R.string.updates_problem_interrupted
            UpdateProblem.GITHUB_BUSY -> R.string.updates_problem_busy
            UpdateProblem.GITHUB_ERROR -> R.string.updates_problem_github
            UpdateProblem.CHECKSUM -> R.string.updates_problem_checksum
            UpdateProblem.WRONG_APP -> R.string.updates_problem_wrong_app
            UpdateProblem.INSTALL_FAILED -> R.string.updates_problem_install
            UpdateProblem.CANCELLED -> R.string.updates_problem_cancelled
        }

@Composable
private fun UpdateMessage(
    text: String,
    noBrowser: Boolean,
) {
    Column {
        Text(text, modifier = Modifier.testTag("update_message"))
        if (noBrowser) {
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.navigation_no_browser), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** [progress] null spins; below 0 is a download of unknown size. */
@Composable
private fun Busy(
    text: String,
    progress: Float?,
) {
    Column {
        Text(text, modifier = Modifier.testTag("update_message"))
        Spacer(Modifier.size(12.dp))
        when {
            progress == null -> CircularProgressIndicator(Modifier.size(28.dp))
            progress < 0f -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Settings → Updates & messages. The Play build shows only Messages from us: Google Play updates it
 * (owner request 2026-12-09: a way to turn our messages off in both builds).
 */
@Composable
internal fun AppUpdateSettingsSection(playStore: Boolean = IS_PLAY_BUILD) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    if (!playStore) GitHubUpdateSwitches(preferences)
    var messages by remember { mutableStateOf(preferences.getBoolean(MESSAGES_FROM_US_PREFERENCE, true)) }
    SettingsSwitchRow(
        title = stringResource(R.string.messages_from_us_title),
        description = stringResource(R.string.messages_from_us_description),
        checked = messages,
        onCheckedChange = {
            messages = it
            preferences.edit().putBoolean(MESSAGES_FROM_US_PREFERENCE, it).apply()
        },
        testTag = "messages_from_us_switch",
    )
    HolidayEffectsSetting()
}

@Composable
private fun GitHubUpdateSwitches(preferences: SharedPreferences) {
    val context = LocalContext.current
    var reminders by remember { mutableStateOf(preferences.getBoolean(UPDATE_REMINDERS_PREFERENCE, true)) }
    var auto by remember { mutableStateOf(preferences.getBoolean(APP_AUTO_UPDATE_PREFERENCE, false)) }
    val channel = remember(context) { AppUpdater.channel(context) }
    SettingsSwitchRow(
        title = stringResource(R.string.updates_reminders_title),
        description = stringResource(R.string.updates_reminders_description),
        checked = reminders,
        onCheckedChange = {
            reminders = it
            preferences.edit().putBoolean(UPDATE_REMINDERS_PREFERENCE, it).apply()
            if (!it) AppUpdater.dismissReminder()
        },
        testTag = "update_reminders_switch",
    )
    if (!reminders) SettingsHint(stringResource(R.string.updates_reminders_off_hint))
    SettingsSwitchRow(
        title = stringResource(R.string.updates_auto_title),
        description = stringResource(R.string.updates_auto_description),
        checked = auto,
        onCheckedChange = {
            auto = it
            preferences.edit().putBoolean(APP_AUTO_UPDATE_PREFERENCE, it).apply()
        },
        testTag = "auto_update_switch",
    )
    if (!canUpdateItself(channel)) SettingsHint(stringResource(R.string.updates_auto_unavailable))
}
