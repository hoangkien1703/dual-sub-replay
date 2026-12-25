package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.kienhoang.dualsubreplay.data.messageDestination
import com.kienhoang.dualsubreplay.data.messagesForBuild
import com.kienhoang.dualsubreplay.data.withdrawnBuiltIn
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CoroutineScope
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

private fun ShownLink.forBuild(): ShownLink? = messageDestination(url)?.let { copy(url = it) }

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
            // Off, nothing new arrives; what is already in the inbox stays, unless it was taken back.
            val listed = messagesForBuild(switches.messages)
            val builtIn = if (messagesOn) listed.map { it.id } else emptyList()
            val offered =
                if (messagesOn) {
                    availableRemoteMessages(signed.messages, LocalDate.now(), BuildConfig.VERSION_CODE.toLong())
                } else {
                    emptyList()
                }
            MailboxState.update(
                context,
                offered.map { REMOTE_ID_PREFIX + it.id } + builtIn,
                offered,
                signed.withdrawn,
                withdrawnBuiltIn(listed),
            )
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
 * The mail icon at the top of the menu: faint while nothing is new, in colour with the number of new messages
 * otherwise (owner picks 2026-12-01 and 2026-12-08). It opens the inbox; once the inbox has been open, the number
 * goes even for messages still unread (owner request 2026-12-14).
 */
@Composable
internal fun MailboxButton() {
    val mailbox by MailboxState.mailbox.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    val count = mailbox.newCount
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
                builtIn.links.map { ShownLink(stringResource(it.label), it.url, it.tag) }.mapNotNull { it.forBuild() },
            )
        } else {
            val message = signed[entry.id] ?: return@mapNotNull null
            InboxItem(
                entry,
                message.title.forLocale(locale),
                message.body.forLocale(locale),
                message.links.mapIndexedNotNull { index, link ->
                    ShownLink(link.label.forLocale(locale), link.url, "message_link_$index").forBuild()
                },
            )
        }
    }
}

/** An Undo bar: [message] with an Undo button that runs [undo]. */
private class UndoBar(
    private val snackbars: SnackbarHostState,
    private val scope: CoroutineScope,
    private val undoText: String,
) {
    fun show(
        message: String,
        undo: () -> Unit,
    ) {
        scope.launch {
            snackbars.currentSnackbarData?.dismiss()
            val result = snackbars.showSnackbar(message, actionLabel = undoText, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }
}

/** What can be done to a message, from its long-press menu, the reader's top bar or a swipe. */
private class MessageActions(
    private val context: Context,
    private val undoBar: UndoBar,
    private val movedText: String,
    private val deletedText: String,
    private val emptiedText: String,
) {
    fun setRead(
        id: String,
        read: Boolean,
    ) = MailboxState.setRead(context, id, read)

    fun moveToTrash(id: String) {
        MailboxState.setTrashed(context, id, trashed = true)
        undoBar.show(movedText) { MailboxState.setTrashed(context, id, trashed = false) }
    }

    fun restore(id: String) = MailboxState.setTrashed(context, id, trashed = false)

    fun deleteForever(ids: Set<String>) {
        if (ids.isEmpty()) return
        val removed = MailboxState.deleteForever(context, ids)
        undoBar.show(if (ids.size == 1) deletedText else emptiedText) { MailboxState.undoDelete(context, removed) }
    }
}

/**
 * The inbox: a list of messages, newest first; tapping one opens it on its own page, holding one opens its menu
 * (owner request 2026-12-10). Deleted messages wait a week in Trash.
 */
@Composable
private fun MailboxPage(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mailbox by MailboxState.mailbox.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undoBar = UndoBar(snackbars, scope, stringResource(R.string.mailbox_undo))
    val actions =
        MessageActions(
            context,
            undoBar,
            stringResource(R.string.mailbox_moved_to_trash),
            stringResource(R.string.mailbox_deleted),
            stringResource(R.string.mailbox_trash_emptied),
        )
    val items = inboxItems(if (showTrash) mailbox.trash else mailbox.inbox, mailbox.signed)
    // Seeing the list is enough to clear the number and the dot, also for messages that arrive while it is open.
    LaunchedEffect(mailbox.entries) { MailboxState.markSeen(context) }
    FullScreenPage(
        onDismiss = onDismiss,
        backClosesPage = openId == null && !showTrash,
        onBackStep = { if (openId != null) openId = null else showTrash = false },
        swipeToClose = true,
    ) { close ->
        Surface(
            Modifier.fillMaxSize().testTag("mailbox_page"),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.safeDrawingPadding()) {
                val open = items.firstOrNull { it.entry.id == openId }
                when {
                    open != null -> {
                        LaunchedEffect(open.entry.id) { MailboxState.setRead(context, open.entry.id, read = true) }
                        MessageReader(open, inTrash = showTrash, actions, onBack = { openId = null }, onClose = close)
                    }
                    showTrash ->
                        TrashList(items, actions, onOpen = { openId = it }, onBack = { showTrash = false }, onClose = close)
                    else ->
                        InboxList(
                            items,
                            mailbox.unreadIds,
                            actions,
                            onMarkAllRead = { MailboxState.markAllRead(context) },
                            onOpen = { openId = it },
                            onTrash = { showTrash = true },
                            onClose = close,
                        )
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
    actions: MessageActions,
    onMarkAllRead: () -> Unit,
    onOpen: (String) -> Unit,
    onTrash: () -> Unit,
    onClose: () -> Unit,
) {
    var confirmMarkAll by rememberSaveable { mutableStateOf(false) }
    val anyUnread = items.any { it.entry.id in unreadIds }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mailbox_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (anyUnread) {
                IconButton(onClick = { confirmMarkAll = true }, modifier = Modifier.testTag("mailbox_mark_all_read")) {
                    Icon(Icons.Outlined.DoneAll, contentDescription = stringResource(R.string.mailbox_mark_all_read))
                }
            }
            IconButton(onClick = onTrash, modifier = Modifier.testTag("mailbox_open_trash")) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.mailbox_trash))
            }
            CloseIconButton(onClose, tag = "mailbox_close")
        }
        if (items.isEmpty()) {
            EmptyFolder(Icons.Outlined.Mail, stringResource(R.string.mailbox_empty))
        } else {
            MessageList(items, onSwipe = { actions.moveToTrash(it) }) { item ->
                val unread = item.entry.id in unreadIds
                InboxRow(item, unread, onClick = { onOpen(item.entry.id) }) { closeMenu ->
                    MenuAction(
                        if (unread) R.string.mailbox_mark_read else R.string.mailbox_mark_unread,
                        if (unread) Icons.Outlined.Drafts else Icons.Outlined.MarkEmailUnread,
                        "mailbox_menu_read",
                    ) {
                        closeMenu()
                        actions.setRead(item.entry.id, read = unread)
                    }
                    MenuAction(R.string.mailbox_move_to_trash, Icons.Outlined.Delete, "mailbox_menu_trash") {
                        closeMenu()
                        actions.moveToTrash(item.entry.id)
                    }
                }
            }
        }
    }
    if (confirmMarkAll && anyUnread) {
        MarkAllReadDialog(
            onConfirm = {
                confirmMarkAll = false
                onMarkAllRead()
            },
            onDismiss = { confirmMarkAll = false },
        )
    }
}

/** Asks before Mark all as read, which can't be undone in one tap (owner request 2026-12-14). A confirmation: no X. */
@Composable
private fun MarkAllReadDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mailbox_mark_all_read_question)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("mailbox_mark_all_read_confirm")) {
                Text(stringResource(R.string.mailbox_mark_all_read_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("mailbox_mark_all_read_cancel")) {
                Text(stringResource(R.string.mailbox_cancel))
            }
        },
        modifier = Modifier.testTag("mailbox_mark_all_read_dialog"),
    )
}

@Composable
private fun TrashList(
    items: List<InboxItem>,
    actions: MessageActions,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag("mailbox_trash")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("mailbox_trash_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.mailbox_back))
            }
            Text(stringResource(R.string.mailbox_trash), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) {
                TextButton(
                    onClick = { actions.deleteForever(items.map { it.entry.id }.toSet()) },
                    Modifier.testTag("mailbox_empty_trash"),
                ) {
                    Text(stringResource(R.string.mailbox_empty_trash))
                }
            }
            CloseIconButton(onClose, tag = "mailbox_trash_close")
        }
        if (items.isEmpty()) {
            EmptyFolder(Icons.Outlined.Delete, stringResource(R.string.mailbox_trash_is_empty))
        } else {
            MessageList(items, onSwipe = { actions.deleteForever(setOf(it)) }) { item ->
                InboxRow(item, unread = false, onClick = { onOpen(item.entry.id) }) { closeMenu ->
                    MenuAction(R.string.mailbox_restore, Icons.Outlined.RestoreFromTrash, "mailbox_menu_restore") {
                        closeMenu()
                        actions.restore(item.entry.id)
                    }
                    MenuAction(R.string.mailbox_delete_forever, Icons.Outlined.DeleteForever, "mailbox_menu_delete_forever") {
                        closeMenu()
                        actions.deleteForever(setOf(item.entry.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFolder(
    icon: ImageVector,
    text: String,
) {
    Column(
        Modifier.fillMaxSize().padding(bottom = 64.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Spacer(Modifier.height(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MessageList(
    items: List<InboxItem>,
    onSwipe: (String) -> Unit,
    row: @Composable (InboxItem) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().testTag("mailbox_list")) {
        items(items, key = { it.entry.id }) { item ->
            key(item.entry.id) {
                SwipeToDelete(onDelete = { onSwipe(item.entry.id) }) { row(item) }
            }
        }
    }
}

@Composable
private fun MenuAction(
    @StringRes label: Int,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}

/** Swiping a row either way deletes it, as in Gmail; the Undo bar can bring it back. */
@Composable
private fun SwipeToDelete(
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    // The list keeps a swiped row's state by its id, so a message brought back by Undo or Restore would come back
    // still swiped away (blank); put it back in place each time the row shows (owner's test, 2026-12-11).
    LaunchedEffect(Unit) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.snapTo(SwipeToDismissBoxValue.Settled)
    }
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

/** A message in a list: tap opens it, holding it opens [menu] under the row (its items get a close lambda). */
@Composable
private fun InboxRow(
    item: InboxItem,
    unread: Boolean,
    onClick: () -> Unit,
    menu: @Composable (closeMenu: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val date =
        remember(item.entry.receivedAtMs) {
            DateUtils.formatDateTime(context, item.entry.receivedAtMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
        }
    Surface(color = if (menuOpen) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background) {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                    .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
                    .testTag("mailbox_message_${item.entry.id}"),
            ) {
                Box(Modifier.padding(top = 7.dp).size(8.dp)) {
                    if (unread) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .testTag("mailbox_unread_${item.entry.id}"),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                InboxRowText(item, unread, date)
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.testTag("mailbox_menu")) {
                    menu { menuOpen = false }
                }
            }
        }
    }
}

@Composable
private fun RowScope.InboxRowText(
    item: InboxItem,
    unread: Boolean,
    date: String,
) {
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

@Composable
private fun ReaderAction(
    @StringRes label: Int,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Icon(icon, contentDescription = stringResource(label))
    }
}

@Composable
private fun MessageReader(
    item: InboxItem,
    inTrash: Boolean,
    actions: MessageActions,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val id = item.entry.id
    val date = remember(item.entry.receivedAtMs) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.entry.receivedAtMs)) }
    Column(Modifier.fillMaxSize().testTag("mailbox_reader")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("mailbox_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.mailbox_back))
            }
            Spacer(Modifier.weight(1f))
            if (inTrash) {
                ReaderAction(R.string.mailbox_restore, Icons.Outlined.RestoreFromTrash, "mailbox_restore") {
                    onBack()
                    actions.restore(id)
                }
                ReaderAction(R.string.mailbox_delete_forever, Icons.Outlined.DeleteForever, "mailbox_delete_forever") {
                    onBack()
                    actions.deleteForever(setOf(id))
                }
            } else {
                ReaderAction(R.string.mailbox_mark_unread, Icons.Outlined.MarkEmailUnread, "mailbox_mark_unread") {
                    onBack()
                    actions.setRead(id, read = false)
                }
                ReaderAction(R.string.mailbox_move_to_trash, Icons.Outlined.Delete, "mailbox_delete") {
                    onBack()
                    actions.moveToTrash(id)
                }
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
