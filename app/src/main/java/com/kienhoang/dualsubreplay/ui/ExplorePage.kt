package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.LocalVideo
import com.kienhoang.dualsubreplay.data.LocalVideoStore
import com.kienhoang.dualsubreplay.data.localVideoId
import com.kienhoang.dualsubreplay.data.withOpenedVideo
import com.kienhoang.dualsubreplay.data.withVideoPosition
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where Explore keeps its recent list and subtitles: the app's own files, left out of backups. */
internal fun exploreStore(context: Context): LocalVideoStore = LocalVideoStore(File(context.noBackupFilesDir, "explore"))

/** The recent list is read and written one step at a time, in order, and a write outlives the page that asked for it. */
private val recentListIo = Dispatchers.IO.limitedParallelism(1)
private val recentListWrites = CoroutineScope(SupervisorJob() + recentListIo)

/**
 * Explore: YouTube videos by level and topic, and in the GitHub build ([filesAndWeb], owner pick 2026-12-19) videos
 * saved on the phone with dual subtitles, from their subtitle file or written by Gemini from their sound on a tap.
 * Opening a file asks no permission: the system file picker gives the app that one file.
 */
@Composable
internal fun ExplorePage(
    state: DualSubUiState,
    actions: ExploreActions,
    pronouncer: WordPronouncer? = null,
    aiOverlay: (@Composable () -> Unit)? = null,
    onCurrentLine: (AiScreenLine?) -> Unit = {},
    onOpenWebBrowser: () -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    onOpenVideo: (String) -> Unit = {},
    onTab: (Long) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onPlayerSettings: (layout: Boolean) -> Unit = {},
    filesAndWeb: Boolean = !IS_PLAY_BUILD,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var dictionary by remember { mutableStateOf(false) }
    if (dictionary) {
        ExploreDictionary(state.targetLanguage, actions.selectWord) { dictionary = false }
    }
    val store = remember(context) { exploreStore(context) }
    var recent by remember { mutableStateOf<List<LocalVideo>>(emptyList()) }
    var open by remember { mutableStateOf<LocalVideo?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    val aiPanelOpen = rememberAiPanelOpen()
    LaunchedEffect(store) { recent = withContext(recentListIo) { store.recent() } }
    LaunchedEffect(open) { if (open == null) onCurrentLine(null) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onCurrentLine(null) } }
    val keep: (List<LocalVideo>) -> Unit = { videos ->
        recent = videos
        recentListWrites.launch { store.saveRecent(videos) }
    }
    val play: (LocalVideo) -> Unit = { video ->
        val (videos, dropped) = withOpenedVideo(recent, video.copy(openedAtMs = System.currentTimeMillis()))
        dropped.forEach { forgetVideo(context, store, it) }
        keep(videos)
        open = videos.first()
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content") {
                keepReadAccess(context, uri)
                play(LocalVideo(localVideoId(uri.toString()), uri.toString(), displayName(context, uri).orEmpty()))
            }
        }
    val back = {
        if (fullscreen) fullscreen = false else open = null
    }
    FullScreenPage(onDismiss, backClosesPage = open == null && !aiPanelOpen, onBackStep = back) { close ->
        Box(Modifier.fillMaxSize()) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    val video = open
                    if (video == null) {
                        ExploreHome(
                            state = state,
                            onDictionary = { dictionary = true },
                            recent = recent,
                            onTab = {
                                onTab(it)
                                close()
                            },
                            onOpenLink = {
                                onOpenLink(it)
                                close()
                            },
                            onOpenVideo = {
                                onOpenVideo(it)
                                close()
                            },
                            onOpenFile = { pick.launch(LOCAL_MEDIA_TYPES) },
                            onOpenWebBrowser = {
                                onOpenWebBrowser()
                                close()
                            },
                            onPlay = play,
                            onRemove = { removed ->
                                // Opened again from its file while its Undo still showed: it stays.
                                if (removed.id != open?.id) {
                                    forgetVideo(context, store, removed)
                                    keep(recent.filter { it.id != removed.id })
                                }
                            },
                            onOpenSettings = onOpenSettings,
                            filesAndWeb = filesAndWeb,
                            onClose = close,
                        )
                    } else {
                        ExploreVideo(
                            onBack = { open = null },
                            onPlayerSettings = onPlayerSettings,
                            state = state,
                            actions = actions,
                            store = store,
                            video = video,
                            fullscreen = fullscreen,
                            onToggleFullscreen = { fullscreen = !fullscreen },
                            onPosition = { positionMs, durationMs -> keep(withVideoPosition(recent, video.id, positionMs, durationMs)) },
                            pronouncer = pronouncer,
                            onCurrentLine = onCurrentLine,
                        )
                    }
                }
            }
            aiOverlay?.invoke()
        }
    }
}

@Composable
private fun ExploreHome(
    onDictionary: () -> Unit,
    state: DualSubUiState,
    recent: List<LocalVideo>,
    onTab: (Long) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenFile: () -> Unit,
    onOpenWebBrowser: () -> Unit,
    onPlay: (LocalVideo) -> Unit,
    onRemove: (LocalVideo) -> Unit,
    onOpenSettings: () -> Unit,
    filesAndWeb: Boolean,
    onClose: () -> Unit,
) {
    ExploreHomeTabs(
        sourcePreference = state.sourcePreference,
        targetLanguage = state.targetLanguage,
        onOpenVideo = onOpenVideo,
        // The gear opens Settings at the Explore group, which only files and web sites need.
        header = { ExploreHomeHeader(onOpenSettings.takeIf { filesAndWeb }, onClose) },
        files =
            if (filesAndWeb) {
                {
                    ExploreFilesAndWeb(
                        onDictionary,
                        recent,
                        state.browserTabs.tabs,
                        onTab,
                        onOpenLink,
                        onOpenFile,
                        onOpenWebBrowser,
                        onPlay,
                        onRemove,
                    )
                }
            } else {
                null
            },
    )
}

@Composable
private fun ExploreHomeHeader(
    onOpenSettings: (() -> Unit)?,
    onClose: () -> Unit,
) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.explore_title), style = MaterialTheme.typography.headlineSmall)
        ExploreBetaLabel(Modifier.padding(start = 8.dp).weight(1f))
        // Opens Settings at the Explore group (suggested 2026-12-20; easy to drop if the owner prefers no gear here).
        if (onOpenSettings != null) {
            IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("explore_settings")) {
                Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.navigation_settings))
            }
        }
        CloseIconButton(onClose)
    }
}

/** Files from the phone, Explore's web browser, mods, and where the learner left off. */
@Composable
private fun ExploreFilesAndWeb(
    onDictionary: () -> Unit,
    recent: List<LocalVideo>,
    tabs: List<BrowserTab>,
    onTab: (Long) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenFile: () -> Unit,
    onOpenWebBrowser: () -> Unit,
    onPlay: (LocalVideo) -> Unit,
    onRemove: (LocalVideo) -> Unit,
) {
    val pending = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val latestRemove by androidx.compose.runtime.rememberUpdatedState(onRemove)
    val latestRecent by androidx.compose.runtime.rememberUpdatedState(recent)
    // Leaving before the Undo time is up still removes them.
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { latestRecent.filter { it.id in pending }.forEach(latestRemove) }
    }
    pending.toList().forEach { id ->
        androidx.compose.runtime.key(id) {
            LaunchedEffect(id) {
                delay(5000)
                recent.firstOrNull { it.id == id }?.let(latestRemove)
                pending.remove(id)
            }
        }
    }
    val context = LocalContext.current
    var links by remember { mutableStateOf(ExplorePlaces.links(context)) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_home"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        exploreActions(onOpenFile, onOpenWebBrowser, onDictionary)
        if (recent.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.explore_recent),
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(recent, key = { it.id }) { video ->
                Box(Modifier.animateItem()) {
                    RecentVideoRow(video, { onPlay(video) }, video.id in pending, { pending.remove(video.id) }, { pending.add(video.id) })
                }
            }
        }
        val continuableTabs = tabs.filterNot { it.startPage }
        if (links.isNotEmpty() || continuableTabs.isNotEmpty()) {
            item { Text(stringResource(R.string.explore_continue), style = MaterialTheme.typography.titleMedium) }
            items(links) { url ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Star, null)
                    TextButton(onClick = { onOpenLink(url) }, modifier = Modifier.weight(1f)) {
                        Text(url.substringBefore('?'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        ExplorePlaces.remove(context, url)
                        links = links - url
                    }) {
                        Icon(Icons.Default.Close, stringResource(R.string.my_transcript_remove))
                    }
                }
            }
            items(continuableTabs.reversed()) { tab ->
                TextButton(onClick = { onTab(tab.id) }) {
                    val webIcon = if (tab.webBrowser) rememberWebTabIcon(tab.url) else null
                    if (webIcon != null) {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            WebTabLogo(
                                icon = webIcon,
                                size = 22.dp,
                                modifier = Modifier.testTag("explore_continue_tab_logo_${tab.id}"),
                            )
                        }
                    } else {
                        Icon(if (tab.webBrowser) Icons.Default.Public else Icons.Default.OndemandVideo, null)
                    }
                    Text(
                        tab.title.ifBlank { tab.url.substringBefore('?') },
                        Modifier.padding(start = 10.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.exploreActions(
    onOpenFile: () -> Unit,
    onOpenWebBrowser: () -> Unit,
    onDictionary: () -> Unit,
) {
    item {
        ExploreCard(
            onOpenFile,
            "explore_open_video",
            Icons.Default.OndemandVideo,
            R.string.explore_open_video,
            R.string.explore_open_video_body,
        )
    }
    item {
        ExploreCard(
            onOpenWebBrowser,
            "explore_browse_web",
            Icons.Default.Public,
            R.string.explore_browse_web,
            R.string.explore_browse_web_body,
        )
    }
    item {
        ExploreCard(
            onDictionary,
            "explore_dictionary",
            Icons.AutoMirrored.Filled.MenuBook,
            R.string.explore_dictionary,
            R.string.explore_dictionary_body,
        )
    }
    if (EXPLORE_MODS_BUILT) item { ExploreModsCard() }
}

@Composable
private fun RecentVideoRow(
    video: LocalVideo,
    onPlay: () -> Unit,
    pending: Boolean,
    onUndo: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    if (pending) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(video.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onUndo) { Text(stringResource(R.string.mailbox_undo)) }
        }
        return
    }
    val context = LocalContext.current
    val preview by produceState<android.graphics.Bitmap?>(null, video.uri) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.loadThumbnail(
                            Uri.parse(video.uri),
                            android.util.Size(176, 108),
                            null,
                        )
                    }.getOrNull()
                }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(vertical = 4.dp)
            .testTag("explore_recent_${video.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val image = preview
        if (image != null) {
            Image(image.asImageBitmap(), null, Modifier.padding(end = 10.dp).size(76.dp, 48.dp))
        } else {
            Icon(Icons.Default.OndemandVideo, null, Modifier.padding(end = 12.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(
                video.name
                    .replace(
                        Regex("_[a-fA-F0-9]{16,}(?=[.])"),
                        "",
                    ).replace("_", " ")
                    .ifBlank { stringResource(R.string.explore_title) },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val stopped =
                if (video.positionMs > 0) {
                    stringResource(R.string.explore_stopped_at, clockTime(video.positionMs))
                } else {
                    stringResource(R.string.explore_not_started)
                }
            Text(stopped, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (video.durationMs > 0) {
                LinearProgressIndicator(
                    progress = { (video.positionMs.toFloat() / video.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Box {
            IconButton(
                onClick = { menu = true },
            ) { Icon(Icons.Default.MoreVert, stringResource(R.string.explore_remove_recent, video.name)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                TextButton(onClick = {
                    menu = false
                    onRemove()
                }) { Text(stringResource(R.string.my_transcript_remove)) }
            }
        }
    }
}

@Composable
internal fun ExploreHeader(
    name: String,
    onBack: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("explore_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.explore_recent))
        }
        Text(
            name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        menu()
    }
}

/** Keeps the picked file readable after the app restarts, so the recent list can open it again. */
private fun keepReadAccess(
    context: Context,
    uri: Uri,
) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // Some file apps give a one-time grant only; the video still plays now.
    }
}

/** Gives the file back and forgets its subtitles, once it leaves the recent list. */
private fun forgetVideo(
    context: Context,
    store: LocalVideoStore,
    video: LocalVideo,
) {
    try {
        context.contentResolver.releasePersistableUriPermission(Uri.parse(video.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // Never held, or already given back.
    }
    store.deleteTranscript(video.id)
    context
        .getSharedPreferences("explore_places", Context.MODE_PRIVATE)
        .edit()
        .remove("sync_${video.id}")
        .remove("speed_${video.id}")
        .remove("layout_${video.id}")
        .remove("layout_${video.id}mode")
        .apply()
}

/** The picked file's name as the file app shows it. */
internal fun displayName(
    context: Context,
    uri: Uri,
): String? =
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

/** The small "(beta)" next to Explore, on its page and in the menu (owner, 2026-12-19). */
@Composable
internal fun ExploreBetaLabel(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.explore_beta),
        modifier.testTag("explore_beta"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun ExploreCard(
    onClick: () -> Unit,
    tag: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: Int,
    body: Int,
) {
    val press = remember { MutableInteractionSource() }
    Card(
        onClick = onClick,
        interactionSource = press,
        modifier = Modifier.fillMaxWidth().pressScaled(rememberPressScale(press)).testTag(tag),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                null,
                Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
