package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AppMessage
import com.kienhoang.dualsubreplay.data.MailboxEntry
import com.kienhoang.dualsubreplay.data.MailboxState
import com.kienhoang.dualsubreplay.data.PLAY_TEST_DISCUSSION_URL
import com.kienhoang.dualsubreplay.data.PLAY_TEST_GROUP_URL
import com.kienhoang.dualsubreplay.data.PLAY_TEST_JOIN_URL
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import java.text.DateFormat
import java.util.Date

/** A button under a message, and the page it opens. */
internal data class MessageLink(
    @StringRes val label: Int,
    val url: String,
    val tag: String,
)

internal val AppMessage.titleRes: Int
    get() =
        when (this) {
            AppMessage.PLAY_TESTERS -> R.string.message_play_testers_title
        }

internal val AppMessage.bodyRes: Int
    get() =
        when (this) {
            AppMessage.PLAY_TESTERS -> R.string.message_play_testers_body
        }

internal val AppMessage.links: List<MessageLink>
    get() =
        when (this) {
            AppMessage.PLAY_TESTERS ->
                listOf(
                    MessageLink(R.string.message_play_testers_group, PLAY_TEST_GROUP_URL, "message_play_testers_group"),
                    MessageLink(R.string.message_play_testers_join, PLAY_TEST_JOIN_URL, "message_play_testers_join"),
                    MessageLink(R.string.message_play_testers_discuss, PLAY_TEST_DISCUSSION_URL, "message_play_testers_discuss"),
                )
        }

/** Keeps the mailbox in step with the switches: a newly listed message arrives as unread. */
@Composable
internal fun MailboxUpdates() {
    val context = LocalContext.current
    val switches by RemoteSwitchState.switches.collectAsState()
    LaunchedEffect(switches.messages) { MailboxState.update(context, switches.messages) }
}

/** The small dot on the menu button and the mail icon while a message is unread. */
@Composable
internal fun UnreadDot(
    modifier: Modifier = Modifier,
    tag: String,
) {
    // A plain box, not a Surface: a Surface would take the taps meant for the button under it.
    Box(modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape).testTag(tag))
}

/**
 * The mail icon at the top of the menu (owner request 2026-12-01): faint while nothing is new, in
 * colour with a dot when a message is unread. It opens the messages, newest first.
 */
@Composable
internal fun MailboxButton() {
    val context = LocalContext.current
    val mailbox by MailboxState.mailbox.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    val description =
        if (mailbox.unread) {
            stringResource(R.string.mailbox_open_unread)
        } else {
            stringResource(R.string.mailbox_open)
        }
    IconButton(onClick = { open = true }, modifier = Modifier.testTag("open_mailbox")) {
        Box {
            Icon(
                Icons.Outlined.Mail,
                contentDescription = description,
                tint =
                    if (mailbox.unread) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
            )
            if (mailbox.unread) UnreadDot(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp), "mailbox_unread_dot")
        }
    }
    if (open) {
        LaunchedEffect(Unit) { MailboxState.markRead(context) }
        MailboxDialog(mailbox.entries, onDismiss = { open = false })
    }
}

@Composable
private fun MailboxDialog(
    entries: List<MailboxEntry>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("mailbox_dialog"),
        title = { DialogTitle(stringResource(R.string.mailbox_title), onDismiss) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (entries.isEmpty()) {
                    Text(stringResource(R.string.mailbox_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                entries.forEach { MessageCard(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("mailbox_close")) { Text(stringResource(R.string.notice_close)) }
        },
    )
}

@Composable
private fun MessageCard(entry: MailboxEntry) {
    val context = LocalContext.current
    val date = remember(entry.receivedAtMs) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.receivedAtMs)) }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("mailbox_message_${entry.message.id}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(entry.message.titleRes), style = MaterialTheme.typography.titleSmall)
            Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(entry.message.bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 8.dp),
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                entry.message.links.forEach { link ->
                    TextButton(onClick = { openExternalPage(context, link.url) }, modifier = Modifier.testTag(link.tag)) {
                        Text(stringResource(link.label))
                    }
                }
            }
        }
    }
}
