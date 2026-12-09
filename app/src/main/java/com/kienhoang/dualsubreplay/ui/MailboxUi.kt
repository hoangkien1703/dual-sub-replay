package com.kienhoang.dualsubreplay.ui

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AppMessage
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.data.MailboxEntry
import com.kienhoang.dualsubreplay.data.MailboxState
import com.kienhoang.dualsubreplay.data.PLAY_TEST_DISCUSSION_URL
import com.kienhoang.dualsubreplay.data.PLAY_TEST_GROUP_URL
import com.kienhoang.dualsubreplay.data.PLAY_TEST_JOIN_URL
import com.kienhoang.dualsubreplay.data.REMOTE_ID_PREFIX
import com.kienhoang.dualsubreplay.data.RemoteMessage
import com.kienhoang.dualsubreplay.data.RemoteMessageState
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.availableRemoteMessages
import com.kienhoang.dualsubreplay.data.builtInMessage
import com.kienhoang.dualsubreplay.data.forLocale
import com.kienhoang.dualsubreplay.data.messagesForBuild
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** How often the mailbox looks at start and end dates again while the app is open. */
private const val MAILBOX_RECHECK_MS = 60L * 60 * 1000

/** A button under a built-in message, and the page it opens. */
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

/** A message as the inbox shows it, in the interface language. */
private data class InboxItem(
    val entry: MailboxEntry,
    val title: String,
    val body: String,
    val links: List<ShownLink>,
)

private data class ShownLink(
    val label: String,
    val url: String,
    val tag: String,
)

/**
 * Keeps the mailbox in step with the messages on offer: the app's own ones the switches turn on, and the
 * signed ones whose arrival days include today. Looks again every hour, so a letter dated for a day arrives on it.
 */
@Composable
internal fun MailboxUpdates() {
    val context = LocalContext.current
    val switches by RemoteSwitchState.switches.collectAsState()
    val remote by RemoteMessageState.messages.collectAsState()
    val messagesOn by rememberStoredSetting(MESSAGES_FROM_US_PREFERENCE) { it.getBoolean(MESSAGES_FROM_US_PREFERENCE, true) }
    LaunchedEffect(switches.messages, remote, messagesOn) {
        MailboxState.setMuted(!messagesOn)
        val signed = remote ?: return@LaunchedEffect
        while (true) {
            // Off, nothing new arrives; what is already in the inbox stays.
            val builtIn = if (messagesOn) messagesForBuild(switches.messages).map { it.id } else emptyList()
            val offered =
                if (messagesOn) {
                    availableRemoteMessages(signed.messages, LocalDate.now(), BuildConfig.VERSION_CODE.toLong())
                } else {
                    emptyList()
                }
            MailboxState.update(context, offered.map { REMOTE_ID_PREFIX + it.id } + builtIn, offered, signed.withdrawn)
            delay(MAILBOX_RECHECK_MS)
        }
    }
}

/** The small dot on the menu button while a message is unread. */
@Composable
internal fun UnreadDot(
    modifier: Modifier = Modifier,
    tag: String,
) {
    // A plain box, not a Surface: a Surface would take the taps meant for the button under it.
    Box(modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape).testTag(tag))
}

/**
 * The mail icon at the top of the menu: faint while nothing is new, in colour with the number of unread
 * messages otherwise (owner picks 2026-12-01 and 2026-12-08). It opens the inbox.
 */
@Composable
internal fun MailboxButton() {
    val mailbox by MailboxState.mailbox.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    val count = mailbox.unreadCount
    val description =
        if (count > 0) {
            stringResource(R.string.mailbox_open_unread, count)
        } else {
            stringResource(R.string.mailbox_open)
        }
    IconButton(onClick = { open = true }, modifier = Modifier.testTag("open_mailbox")) {
        BadgedBox(
            badge = {
                if (count > 0) Badge(Modifier.testTag("mailbox_unread_count")) { Text(if (count > 9) "9+" else count.toString()) }
            },
        ) {
            Icon(
                Icons.Outlined.Mail,
                contentDescription = description,
                tint =
                    if (count > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
            )
        }
    }
    if (open) MailboxPage(onDismiss = { open = false })
}

@Composable
private fun inboxItems(
    entries: List<MailboxEntry>,
    signed: Map<String, RemoteMessage>,
): List<InboxItem> {
    val locale = currentInterfaceLocale()
    return entries.mapNotNull { entry ->
        val builtIn = builtInMessage(entry.id)
        if (builtIn != null) {
            InboxItem(
                entry,
                stringResource(builtIn.titleRes),
                stringResource(builtIn.bodyRes),
                builtIn.links.map { ShownLink(stringResource(it.label), it.url, it.tag) },
            )
        } else {
            val message = signed[entry.id] ?: return@mapNotNull null
            InboxItem(
                entry,
                message.title.forLocale(locale),
                message.body.forLocale(locale),
                message.links.mapIndexed { index, link -> ShownLink(link.label.forLocale(locale), link.url, "message_link_$index") },
            )
        }
    }
}

/** The inbox: a list of messages, newest first; tapping one opens it on its own page. */
@Composable
private fun MailboxPage(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mailbox by MailboxState.mailbox.collectAsState()
    val items = inboxItems(mailbox.entries, mailbox.signed)
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedText = stringResource(R.string.mailbox_deleted)
    val undoText = stringResource(R.string.mailbox_undo)
    val delete: (MailboxEntry) -> Unit = { entry ->
        MailboxState.delete(context, entry)
        if (openId == entry.id) openId = null
        scope.launch {
            snackbars.currentSnackbarData?.dismiss()
            val result = snackbars.showSnackbar(deletedText, actionLabel = undoText, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) MailboxState.restore(context, entry)
        }
    }
    FullScreenPage(onDismiss = onDismiss, backClosesPage = openId == null, onBackStep = { openId = null }) { close ->
        Surface(
            Modifier.fillMaxSize().testTag("mailbox_page"),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.safeDrawingPadding()) {
                val open = items.firstOrNull { it.entry.id == openId }
                if (open == null) {
                    InboxList(items, mailbox.unreadIds, onOpen = { openId = it.entry.id }, onDelete = delete, onClose = close)
                } else {
                    LaunchedEffect(open.entry.id) { MailboxState.markRead(context, open.entry.id) }
                    MessageReader(open, onBack = { openId = null }, onDelete = { delete(open.entry) }, onClose = close)
                }
                SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun InboxList(
    items: List<InboxItem>,
    unreadIds: Set<String>,
    onOpen: (InboxItem) -> Unit,
    onDelete: (MailboxEntry) -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mailbox_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            CloseIconButton(onClose, tag = "mailbox_close")
        }
        if (items.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(bottom = 64.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.Mail,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.mailbox_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().testTag("mailbox_list")) {
                items(items, key = { it.entry.id }) { item ->
                    key(item.entry.id) {
                        SwipeToDelete(onDelete = { onDelete(item.entry) }) {
                            InboxRow(item, unread = item.entry.id in unreadIds, onClick = { onOpen(item) })
                        }
                    }
                }
            }
        }
    }
}

/** Swiping a row either way deletes it, as in Gmail; the Undo bar can bring it back. */
@Composable
private fun SwipeToDelete(
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        onDismiss = { if (it != SwipeToDismissBoxValue.Settled) onDelete() },
        backgroundContent = {
            val towardsStart = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = if (towardsStart) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) { content() }
}

@Composable
private fun InboxRow(
    item: InboxItem,
    unread: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val date =
        remember(item.entry.receivedAtMs) {
            DateUtils.formatDateTime(context, item.entry.receivedAtMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
        }
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
                .testTag("mailbox_message_${item.entry.id}"),
        ) {
            Box(Modifier.padding(top = 7.dp).size(8.dp)) {
                if (unread) {
                    Box(
                        Modifier
                            .size(
                                8.dp,
                            ).background(MaterialTheme.colorScheme.primary, CircleShape)
                            .testTag("mailbox_unread_${item.entry.id}"),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        date,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MessageReader(
    item: InboxItem,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val date = remember(item.entry.receivedAtMs) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.entry.receivedAtMs)) }
    Column(Modifier.fillMaxSize().testTag("mailbox_reader")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("mailbox_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.mailbox_back))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDelete, modifier = Modifier.testTag("mailbox_delete")) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.mailbox_delete))
            }
            CloseIconButton(onClose, tag = "mailbox_reader_close")
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Text(item.body, style = MaterialTheme.typography.bodyLarge)
            if (item.links.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.links.forEach { link ->
                        OutlinedButton(onClick = { openExternalPage(context, link.url) }, modifier = Modifier.testTag(link.tag)) {
                            Text(link.label)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
