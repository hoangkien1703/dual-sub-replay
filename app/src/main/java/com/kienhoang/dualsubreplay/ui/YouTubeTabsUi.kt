package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.MotionEvent
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.data.Releasable
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.accentLabelColor
import com.kienhoang.dualsubreplay.ui.theme.selectedRowBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val THUMBNAIL_CACHE_SIZE = 48
private const val THUMBNAIL_MAX_BYTES = 256 * 1024L
private const val THUMBNAIL_TIMEOUT_MS = 8_000L
private const val DRAG_ROW_SCALE = 1.02f
private val DRAG_ROW_ELEVATION = 8.dp
private val DRAG_AUTO_SCROLL_EDGE = 56.dp
private val DRAG_AUTO_SCROLL_MAX_STEP = 10.dp

/** What the menu's Tabs list and the YouTube page can do with tabs (AppViewModel does the work). */
internal class BrowserTabActions(
    val switchTo: (Long) -> Unit = {},
    val close: (Long) -> Unit = {},
    val move: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    /** False when [MAX_BROWSER_TABS] are open. */
    val openNew: (account: Int) -> Boolean = { false },
    /** Opens the GitHub-build Start page tab, or null when a caller only uses [openNew]. */
    val openStartPage: ((account: Int) -> Boolean)? = null,
    val openInNew: (url: String) -> Boolean = { false },
    /** New tab → Bilibili or Browse the web: a new tab at a site's home page, opened at once. */
    val openSite: (url: String, account: Int) -> Boolean = { _, _ -> false },
    /** Start page → YouTube / Beta site: replaces the open Start page tab in place. */
    val chooseYouTube: (url: String) -> Unit = {},
    /** Start page → Browse the web / bookmark / search: replaces the open Start page tab in place. */
    val chooseWeb: (url: String) -> Unit = {},
    /** Browse the web → Open in main YouTube banner. */
    val openFromWebInYouTube: (url: String, positionMs: Long, closeCurrentWebTab: Boolean) -> Unit = { _, _, _ -> },
    /** The page at this address got this title. */
    val pageTitle: (url: String, title: String?) -> Unit = { _, _ -> },
)

internal fun browserTabActions(viewModel: AppViewModel) =
    BrowserTabActions(
        switchTo = viewModel::switchTab,
        close = viewModel::closeTab,
        move = viewModel::moveTab,
        openNew = { account -> viewModel.openNewTab(account) },
        openStartPage = { account -> viewModel.openStartPageTab(account) },
        openInNew = viewModel::openInNewTab,
        openSite = { url, account -> viewModel.openNewTabAt(url, account) },
        chooseYouTube = { url -> viewModel.openFromStartPageYouTube(url) },
        chooseWeb = { url -> viewModel.openFromStartPageWeb(url) },
        openFromWebInYouTube = { url, positionMs, closeCurrentWebTab ->
            viewModel.openFromWebBrowserInYouTube(url, positionMs, closeCurrentWebTab)
        },
        pageTitle = viewModel::onYouTubePageTitle,
    )

/** Menu → Tabs (N): tap to unfold the tabs; each tab opens with a tap, reorders on hold-and-drag, and closes with its X. */
@Composable
internal fun DrawerTabsSection(
    tabs: BrowserTabs,
    differentAccounts: Boolean,
    actions: BrowserTabActions,
    closeDrawer: () -> Unit,
    drawerScrollState: ScrollState? = null,
    drawerViewportTop: Float = 0f,
    drawerViewportBottom: Float = 0f,
    onDraggingChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    var open by remember { mutableStateOf(preferences.getBoolean(DRAWER_TABS_OPEN_PREFERENCE, false)) }
    val stateText = stringResource(if (open) R.string.tabs_list_shown else R.string.tabs_list_hidden)
    NavigationDrawerItem(
        icon = { Icon(Icons.Default.Tab, contentDescription = null) },
        label = { MenuRowName(stringResource(R.string.tabs_menu_title, tabs.tabs.size)) },
        badge = { Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null) },
        selected = false,
        modifier = Modifier.menuRowHeight().testTag("open_tabs").semantics { stateDescription = stateText },
        onClick = {
            open = !open
            preferences.edit().putBoolean(DRAWER_TABS_OPEN_PREFERENCE, open).apply()
        },
    )
    AnimatedVisibility(open) {
        Column(Modifier.padding(start = 8.dp)) {
            BrowserTabList(
                tabs = tabs,
                differentAccounts = differentAccounts,
                actions = actions,
                closeDrawer = closeDrawer,
                drawerScrollState = drawerScrollState,
                drawerViewportTop = drawerViewportTop,
                drawerViewportBottom = drawerViewportBottom,
                onDraggingChange = onDraggingChange,
            )
            NewTabRows(
                full = tabs.full,
                differentAccounts = differentAccounts,
                onNewTab = { account -> if (actions.openNew(account)) closeDrawer() },
                onStartPage = actions.openStartPage?.let { openStart -> { account -> if (openStart(account)) closeDrawer() } },
                onNewSite = { url, account -> if (actions.openSite(url, account)) closeDrawer() },
            )
        }
    }
}

@Composable
private fun BrowserTabList(
    tabs: BrowserTabs,
    differentAccounts: Boolean,
    actions: BrowserTabActions,
    closeDrawer: () -> Unit,
    drawerScrollState: ScrollState?,
    drawerViewportTop: Float,
    drawerViewportBottom: Float,
    onDraggingChange: (Boolean) -> Unit,
) {
    val reorderState = remember { BrowserTabReorderState() }
    val haptics = LocalHapticFeedback.current
    var listCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val latestTabs by rememberUpdatedState(tabs.tabs)
    val latestOnMove by rememberUpdatedState(actions.move)

    TabDragEffects(
        tabs = tabs.tabs,
        reorderState = reorderState,
        drawerScrollState = drawerScrollState,
        drawerViewportTop = drawerViewportTop,
        drawerViewportBottom = drawerViewportBottom,
        onDraggingChange = onDraggingChange,
    )

    val displayedTabs = reorderState.displayTabs(tabs.tabs)
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("browser_tabs_list")
            .onGloballyPositioned { coords ->
                listCoordinates = coords
                reorderState.listTopInRoot = coords.positionInRoot().y
            }.pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset -> reorderState.startDrag(offset, latestTabs, haptics) },
                    onDrag = { change, dragAmount ->
                        if (reorderState.isDragging) {
                            change.consume()
                            reorderState.dragBy(dragAmount.y, haptics)
                        }
                    },
                    onDragEnd = { reorderState.finishDrag(latestTabs, latestOnMove) },
                    onDragCancel = { reorderState.cancelDrag() },
                )
            },
    ) {
        displayedTabs.forEachIndexed { index, tab ->
            key(tab.id) {
                val isDragged = reorderState.draggingIndex == index
                val targetShift = reorderState.displacementFor(index)
                val siblingShift by animateFloatAsState(
                    targetValue = if (reorderState.isDragging && !isDragged) targetShift else 0f,
                    animationSpec = if (reorderState.isDragging) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
                    label = "tab_reorder_shift",
                )
                BrowserTabRow(
                    tab = tab,
                    active = tab.id == tabs.activeId,
                    showAccount = differentAccounts && tab.account != MAIN_TAB_ACCOUNT,
                    isDragged = isDragged,
                    isAnyDragging = reorderState.isDragging,
                    translationY = if (isDragged) targetShift else siblingShift,
                    canMoveUp = index > 0,
                    canMoveDown = index < displayedTabs.lastIndex,
                    onMoveUp = { actions.move(index, index - 1) },
                    onMoveDown = { actions.move(index, index + 1) },
                    onRowPositioned = { coords ->
                        if (!reorderState.isDragging) {
                            val top = listCoordinates?.localPositionOf(coords, Offset.Zero)?.y ?: coords.positionInParent().y
                            reorderState.recordRowBounds(tab.id, top, coords.size.height.toFloat())
                        }
                    },
                    onClosePositioned = { coords ->
                        if (!reorderState.isDragging) {
                            val left = listCoordinates?.localPositionOf(coords, Offset.Zero)?.x ?: coords.positionInParent().x
                            reorderState.recordCloseButtonRange(tab.id, left, left + coords.size.width)
                        }
                    },
                    onOpen = {
                        if (!reorderState.isDragging) {
                            actions.switchTo(tab.id)
                            closeDrawer()
                        }
                    },
                    onClose = {
                        if (!reorderState.isDragging) actions.close(tab.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun TabDragEffects(
    tabs: List<BrowserTab>,
    reorderState: BrowserTabReorderState,
    drawerScrollState: ScrollState?,
    drawerViewportTop: Float,
    drawerViewportBottom: Float,
    onDraggingChange: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val latestViewportTop by rememberUpdatedState(drawerViewportTop)
    val latestViewportBottom by rememberUpdatedState(drawerViewportBottom)
    val tabIds = tabs.map { it.id }

    LaunchedEffect(tabIds) { reorderState.syncTabs(tabs) }
    LaunchedEffect(reorderState.pendingBeforeIds) {
        if (reorderState.pendingBeforeIds != null) {
            withFrameNanos { }
            withFrameNanos { }
            reorderState.clearPending()
        }
    }
    LaunchedEffect(reorderState.isDragging) { latestOnDraggingChange(reorderState.isDragging) }
    DisposableEffect(Unit) { onDispose { latestOnDraggingChange(false) } }

    val edgeZone = with(density) { DRAG_AUTO_SCROLL_EDGE.toPx() }
    val maxStep = with(density) { DRAG_AUTO_SCROLL_MAX_STEP.toPx() }
    val shouldAutoScroll by
        remember(reorderState, drawerScrollState, edgeZone, maxStep) {
            derivedStateOf {
                val scroll = drawerScrollState ?: return@derivedStateOf false
                val step = reorderState.autoScrollStep(latestViewportTop, latestViewportBottom, edgeZone, maxStep)
                (step > 0f && scroll.canScrollForward) || (step < 0f && scroll.canScrollBackward)
            }
        }
    LaunchedEffect(shouldAutoScroll, drawerScrollState) {
        val scroll = drawerScrollState ?: return@LaunchedEffect
        if (!shouldAutoScroll) return@LaunchedEffect
        while (reorderState.isDragging) {
            withFrameNanos { }
            val step = reorderState.autoScrollStep(latestViewportTop, latestViewportBottom, edgeZone, maxStep)
            if (step == 0f) break
            val consumed = scroll.scrollBy(step)
            if (consumed == 0f) break
            reorderState.dragBy(consumed, haptics)
        }
    }
}

@Composable
private fun NewTabRows(
    full: Boolean,
    differentAccounts: Boolean,
    onNewTab: (account: Int) -> Unit,
    onStartPage: ((account: Int) -> Unit)? = null,
    onNewSite: (url: String, account: Int) -> Unit,
) {
    val betaSites by rememberBetaSitesOn()
    if (full) {
        Text(
            stringResource(R.string.tabs_full, MAX_BROWSER_TABS),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (WEB_BROWSER_BUILT && onStartPage != null) {
        val defaultChoice by rememberNewTabDefault()
        var quickMenu by remember { mutableStateOf(false) }
        val openDefault: (Int) -> Unit = { account ->
            when (defaultChoice) {
                NewTabDefault.START_PAGE -> onStartPage(account)
                NewTabDefault.YOUTUBE -> onNewTab(account)
                NewTabDefault.WEB_BROWSER -> onNewSite(WEB_BROWSER_HOME_URL, account)
            }
        }
        Box {
            TabMenuRow(
                icon = Icons.Default.Add,
                text = stringResource(R.string.tabs_new_tab),
                testTag = "new_tab",
                onClick = {
                    if (defaultChoice == NewTabDefault.YOUTUBE && betaSites.isNotEmpty()) {
                        quickMenu = true
                    } else {
                        openDefault(MAIN_TAB_ACCOUNT)
                    }
                },
                onLongClick = { quickMenu = true },
                longClickLabel = stringResource(R.string.tabs_new_tab_more_options),
            )
            NewTabQuickMenu(
                expanded = quickMenu,
                betaSites = betaSites,
                onDismiss = { quickMenu = false },
                onStartPage = { onStartPage(MAIN_TAB_ACCOUNT) },
                onYouTube = { onNewTab(MAIN_TAB_ACCOUNT) },
                onWebBrowser = { onNewSite(WEB_BROWSER_HOME_URL, MAIN_TAB_ACCOUNT) },
                onBetaSite = { url -> onNewSite(url, MAIN_TAB_ACCOUNT) },
            )
        }
        if (differentAccounts) {
            OtherAccountNewTabRow(onPick = openDefault)
        }
        return
    }
    if (betaSites.isNotEmpty()) {
        NewTabSiteMenu(betaSites, differentAccounts, onNewTab, onNewSite = { url -> onNewSite(url, MAIN_TAB_ACCOUNT) })
        return
    }
    TabMenuRow(Icons.Default.Add, stringResource(R.string.tabs_new_tab), "new_tab") { onNewTab(MAIN_TAB_ACCOUNT) }
    if (!differentAccounts) return
    OtherAccountNewTabRow(onPick = onNewTab)
}

@Composable
private fun OtherAccountNewTabRow(onPick: (account: Int) -> Unit) {
    var chooseAccount by remember { mutableStateOf(false) }
    Box {
        TabMenuRow(Icons.Default.ManageAccounts, stringResource(R.string.tabs_new_tab_other_account), "new_tab_other_account") {
            chooseAccount = true
        }
        DropdownMenu(expanded = chooseAccount, onDismissRequest = { chooseAccount = false }, offset = DpOffset(48.dp, 0.dp)) {
            (MAIN_TAB_ACCOUNT..TAB_ACCOUNT_COUNT).forEach { account ->
                DropdownMenuItem(
                    text = { Text(tabAccountName(account)) },
                    modifier = Modifier.testTag("new_tab_account_$account"),
                    onClick = {
                        chooseAccount = false
                        onPick(account)
                    },
                )
            }
        }
    }
}

@Composable
private fun NewTabQuickMenu(
    expanded: Boolean,
    betaSites: List<BetaSite>,
    onDismiss: () -> Unit,
    onStartPage: () -> Unit,
    onYouTube: () -> Unit,
    onWebBrowser: () -> Unit,
    onBetaSite: (String) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, offset = DpOffset(48.dp, 0.dp)) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.tabs_new_tab_start_page)) },
            leadingIcon = { Icon(Icons.Default.Tab, contentDescription = null) },
            modifier = Modifier.testTag("new_tab_choice_start_page"),
            onClick = {
                onDismiss()
                onStartPage()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.tabs_site_youtube)) },
            leadingIcon = { Icon(Icons.Default.OndemandVideo, contentDescription = null) },
            modifier = Modifier.testTag("new_tab_choice_youtube"),
            onClick = {
                onDismiss()
                onYouTube()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.explore_browse_web)) },
            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
            modifier = Modifier.testTag("new_tab_choice_web_browser"),
            onClick = {
                onDismiss()
                onWebBrowser()
            },
        )
        betaSites.forEach { site ->
            DropdownMenuItem(
                text = { Text(stringResource(site.title)) },
                leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
                modifier = Modifier.testTag("new_tab_site_${site.name.lowercase()}"),
                onClick = {
                    onDismiss()
                    onBetaSite(site.homeUrl)
                },
            )
        }
    }
}

/**
 * New tab with a Beta site on (owner pick 2026-11-17): a menu of YouTube (each account when
 * Different accounts is on) and the Bilibili sites that are on.
 */
@Composable
private fun NewTabSiteMenu(
    sites: List<BetaSite>,
    differentAccounts: Boolean,
    onNewTab: (account: Int) -> Unit,
    onNewSite: (url: String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val youtube = stringResource(R.string.tabs_site_youtube)
    Box {
        TabMenuRow(Icons.Default.Add, stringResource(R.string.tabs_new_tab), "new_tab") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = DpOffset(48.dp, 0.dp)) {
            val accounts = if (differentAccounts) (MAIN_TAB_ACCOUNT..TAB_ACCOUNT_COUNT).toList() else listOf(MAIN_TAB_ACCOUNT)
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text(if (differentAccounts) "$youtube · ${tabAccountName(account)}" else youtube) },
                    leadingIcon = { Icon(Icons.Default.OndemandVideo, contentDescription = null) },
                    modifier = Modifier.testTag("new_tab_youtube_$account"),
                    onClick = {
                        open = false
                        onNewTab(account)
                    },
                )
            }
            sites.forEach { site ->
                DropdownMenuItem(
                    text = { Text(stringResource(site.title)) },
                    leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
                    modifier = Modifier.testTag("new_tab_site_${site.name.lowercase()}"),
                    onClick = {
                        open = false
                        onNewSite(site.homeUrl)
                    },
                )
            }
        }
    }
}

@Composable
private fun tabAccountName(account: Int): String =
    if (account == MAIN_TAB_ACCOUNT) {
        stringResource(R.string.tabs_account_main)
    } else {
        stringResource(R.string.tabs_account, account)
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabMenuRow(
    icon: ImageVector,
    text: String,
    testTag: String,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    onClick: () -> Unit,
) {
    val clickModifier =
        if (onLongClick != null) {
            Modifier.combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = longClickLabel,
            )
        } else {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .then(clickModifier)
            .padding(horizontal = 16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun BrowserTabRow(
    tab: BrowserTab,
    active: Boolean,
    showAccount: Boolean,
    isDragged: Boolean,
    isAnyDragging: Boolean,
    translationY: Float,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRowPositioned: (LayoutCoordinates) -> Unit,
    onClosePositioned: (LayoutCoordinates) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val title = browserTabName(tab)
    val moveUpLabel = stringResource(R.string.tabs_move_up)
    val moveDownLabel = stringResource(R.string.tabs_move_down)
    val rowShape = RoundedCornerShape(16.dp)
    val dragScale by animateFloatAsState(if (isDragged) DRAG_ROW_SCALE else 1f, label = "tab_drag_scale")
    val targetElevationPx = with(LocalDensity.current) { if (isDragged) DRAG_ROW_ELEVATION.toPx() else 0f }
    val dragElevationPx by animateFloatAsState(targetElevationPx, label = "tab_drag_elevation")
    val containerBrush =
        when {
            active -> selectedRowBrush(MaterialTheme.colorScheme.secondaryContainer)
            isDragged -> SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest)
            else -> SolidColor(Color.Transparent)
        }
    Row(
        Modifier
            .fillMaxWidth()
            .zIndex(if (isDragged) 1f else 0f)
            .onGloballyPositioned(onRowPositioned)
            .padding(vertical = 2.dp)
            .graphicsLayer {
                this.translationY = translationY
                scaleX = dragScale
                scaleY = dragScale
                shadowElevation = dragElevationPx
                shape = rowShape
                clip = false
            }.clip(rowShape)
            .background(containerBrush)
            .clickable(enabled = !isAnyDragging, role = Role.Tab, onClick = onOpen)
            .semantics {
                selected = active
                val actions =
                    buildList {
                        if (canMoveUp) {
                            add(
                                CustomAccessibilityAction(moveUpLabel) {
                                    onMoveUp()
                                    true
                                },
                            )
                        }
                        if (canMoveDown) {
                            add(
                                CustomAccessibilityAction(moveDownLabel) {
                                    onMoveDown()
                                    true
                                },
                            )
                        }
                    }
                if (actions.isNotEmpty()) customActions = actions
            }.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
            .testTag("browser_tab_${tab.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabPicture(tab)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            )
            if (showAccount) {
                Text(
                    tabAccountName(tab.account),
                    style = MaterialTheme.typography.labelSmall,
                    color = accentLabelColor(onSelectedRow = active),
                    modifier = Modifier.testTag("browser_tab_account_${tab.id}"),
                )
            }
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.onGloballyPositioned(onClosePositioned).testTag("close_browser_tab_${tab.id}"),
        ) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.tabs_close, title))
        }
    }
}

/** The page's title, or a name for its kind of page while YouTube has not named it yet. */
@Composable
internal fun browserTabName(tab: BrowserTab): String =
    tab.title.ifBlank {
        if (tab.startPage) {
            stringResource(R.string.tabs_new_tab)
        } else if (tab.webBrowser) {
            webBrowserDisplayHost(tab.url).ifBlank { stringResource(R.string.tabs_name_web_browser) }
        } else {
            stringResource(
                when (browserTabKind(tab)) {
                    BrowserTabKind.VIDEO -> R.string.tabs_name_video
                    BrowserTabKind.HOME -> R.string.tabs_name_home
                    BrowserTabKind.SEARCH -> R.string.tabs_name_search
                    BrowserTabKind.OTHER -> R.string.tabs_name_page
                    BrowserTabKind.BILIBILI_VIDEO -> R.string.tabs_name_bilibili_video
                    BrowserTabKind.BILIBILI_PAGE -> R.string.tabs_name_bilibili_page
                    BrowserTabKind.WEB_BROWSER -> R.string.tabs_name_web_browser
                    BrowserTabKind.START_PAGE -> R.string.tabs_new_tab
                },
            )
        }
    }

@Composable
private fun TabPicture(tab: BrowserTab) {
    val thumbnailUrl = if (tab.webBrowser || tab.startPage) null else browserTabThumbnailUrl(tab.url)
    val picture by produceState(TabThumbnails.cached(thumbnailUrl), thumbnailUrl) {
        // The tab moved to another page: drop the old page's picture before loading the new one.
        value = TabThumbnails.cached(thumbnailUrl)
        if (value == null && thumbnailUrl != null) value = TabThumbnails.load(thumbnailUrl)
    }
    val webIcon = if (tab.webBrowser) rememberWebTabIcon(tab.url) else null
    Box(
        Modifier
            .size(width = 64.dp, height = 36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = picture
        when {
            image != null -> {
                Image(
                    image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().testTag("browser_tab_thumbnail"),
                )
            }
            webIcon != null -> {
                WebTabLogo(
                    icon = webIcon,
                    size = 24.dp,
                    modifier = Modifier.testTag("browser_tab_web_logo_${tab.id}"),
                )
            }
            else -> {
                val icon =
                    when (browserTabKind(tab)) {
                        BrowserTabKind.VIDEO, BrowserTabKind.BILIBILI_VIDEO -> Icons.Default.OndemandVideo
                        BrowserTabKind.HOME -> Icons.Default.Home
                        BrowserTabKind.SEARCH -> Icons.Default.Search
                        BrowserTabKind.START_PAGE -> Icons.Default.Tab
                        BrowserTabKind.OTHER, BrowserTabKind.BILIBILI_PAGE, BrowserTabKind.WEB_BROWSER -> Icons.Default.Public
                    }
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** YouTube's small video pictures for the Tabs list and Explore's shelves, kept in memory only. */
internal object TabThumbnails : Releasable {
    private val cache = LruCache<String, ImageBitmap>(THUMBNAIL_CACHE_SIZE)
    private val missing = ConcurrentHashMap.newKeySet<String>()

    init {
        BackgroundMemory.register(this)
    }

    /** Pictures load again from YouTube when the Tabs list shows them. */
    override fun releaseMemory() {
        cache.evictAll()
    }

    private val client by lazy {
        OkHttpClient
            .Builder()
            .callTimeout(THUMBNAIL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    fun cached(url: String?): ImageBitmap? = url?.let { cache.get(it) }

    /** YouTube said it has no picture at [url]: the video was taken down. Being offline never counts. */
    fun isMissing(url: String): Boolean = url in missing

    @VisibleForTesting
    fun put(
        url: String,
        picture: ImageBitmap,
    ) {
        missing -= url
        cache.put(url, picture)
    }

    /** As if YouTube had just answered that it has no picture at [url]. */
    @VisibleForTesting
    fun putMissing(url: String) {
        cache.remove(url)
        missing += url
    }

    suspend fun load(url: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://i.ytimg.com/vi/")) return@withContext null
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.code == 404) missing += url
                    val body = response.body
                    if (!response.isSuccessful || body.contentLength() > THUMBNAIL_MAX_BYTES) return@use null
                    val bytes = body.source().apply { request(THUMBNAIL_MAX_BYTES + 1) }.buffer
                    if (bytes.size > THUMBNAIL_MAX_BYTES) return@use null
                    val data = bytes.readByteArray()
                    BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
                }
            }.getOrNull()?.also { cache.put(url, it) }
        }
}

/** Shown instead of the YouTube page once every tab is closed. */
@Composable
internal fun EmptyTabsPage(
    onOpenNewTab: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSite: (String) -> Unit = {},
) {
    val betaSites by rememberBetaSitesOn()
    // Back leaves the app as on the YouTube page, keeping the app's state.
    val context = LocalContext.current
    BackHandler { (context as? Activity)?.leaveKeepingState() }
    Box(modifier.testTag("empty_tabs_page"), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Default.Tab, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.tabs_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.tabs_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onOpenNewTab, modifier = Modifier.testTag("empty_tabs_open_new")) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.tabs_open_new_youtube_tab))
            }
            betaSites.forEach { site ->
                OutlinedButton(
                    onClick = { onOpenSite(site.homeUrl) },
                    modifier = Modifier.testTag("empty_tabs_open_${site.name.lowercase()}"),
                ) {
                    Text(stringResource(R.string.tabs_open_new_site_tab, stringResource(site.title)))
                }
            }
        }
    }
}

/** A long-pressed video link and where it was pressed, for the Open in new tab menu. */
internal data class LongPressedVideoLink(
    val url: String,
    val x: Float,
    val y: Float,
)

/** The small menu at a long-pressed video: Open in new tab, or Open here. */
@Composable
internal fun OpenInNewTabMenu(
    link: LongPressedVideoLink?,
    onOpenInNewTab: (String) -> Unit,
    onOpenHere: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val shown = link ?: return
    val offset = with(density) { DpOffset(shown.x.toDp(), shown.y.toDp()) }
    Box(Modifier.padding(start = offset.x, top = offset.y)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tabs_open_in_new_tab)) },
                leadingIcon = { Icon(Icons.Default.Tab, contentDescription = null) },
                modifier = Modifier.testTag("open_in_new_tab"),
                onClick = {
                    onDismiss()
                    onOpenInNewTab(shown.url)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tabs_open_here)) },
                leadingIcon = { Icon(Icons.Default.OndemandVideo, contentDescription = null) },
                modifier = Modifier.testTag("open_link_here"),
                onClick = {
                    onDismiss()
                    onOpenHere(shown.url)
                },
            )
        }
    }
}

/** The address of a YouTube video link, or null for any other link. */
internal fun videoLinkOrNull(url: String?): String? = url?.takeIf { isYouTubeWebUrl(it) && browseVideoSelection(it) != null }

/** A long press on a video link (or its picture) in the page reports the link and where it was pressed. */
@SuppressLint("ClickableViewAccessibility")
internal fun WebView.listenForVideoLongPress(onLink: (LongPressedVideoLink) -> Unit) {
    var touchX = 0f
    var touchY = 0f
    setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchX = event.x
            touchY = event.y
        }
        false
    }
    setOnLongClickListener {
        val hit = hitTestResult
        when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                val link = videoLinkOrNull(hit.extra) ?: return@setOnLongClickListener false
                onLink(LongPressedVideoLink(link, touchX, touchY))
                true
            }
            // A video's picture: WebView gives the picture's address, so ask for the link around it.
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val x = touchX
                val y = touchY
                val handler =
                    Handler(Looper.getMainLooper()) { message ->
                        videoLinkOrNull(message.data.getString("url"))?.let { onLink(LongPressedVideoLink(it, x, y)) }
                        true
                    }
                requestFocusNodeHref(handler.obtainMessage())
                true
            }
            else -> false
        }
    }
}

/**
 * The YouTube page's tab actions: Open in new tab says where the tab went ("Show" opens it), or
 * that [MAX_BROWSER_TABS] are already open. Both messages close by themselves after a few seconds
 * (Material makes a message with an action stay until dismissed unless told otherwise), and on a
 * tab switch.
 */
@Composable
internal fun rememberPageTabActions(
    actions: BrowserTabActions,
    tabs: BrowserTabs,
    snackbars: SnackbarHostState,
): BrowserTabActions {
    val scope = rememberCoroutineScope()
    val latestTabs by rememberUpdatedState(tabs)
    val opened = stringResource(R.string.tabs_opened_in_new_tab)
    val show = stringResource(R.string.tabs_show)
    val full = stringResource(R.string.tabs_full, MAX_BROWSER_TABS)
    // A tab message is about the tab you were on: switching tabs closes it.
    LaunchedEffect(tabs.activeId) { snackbars.currentSnackbarData?.dismiss() }
    return remember(actions, opened, show, full) {
        BrowserTabActions(
            switchTo = actions.switchTo,
            close = actions.close,
            move = actions.move,
            openNew = actions.openNew,
            pageTitle = actions.pageTitle,
            openInNew = { url ->
                val done = actions.openInNew(url)
                scope.launch {
                    snackbars.currentSnackbarData?.dismiss()
                    if (!done) {
                        snackbars.showSnackbar(full)
                        return@launch
                    }
                    // Short: with an action, Material keeps the message until dismissed by default.
                    val result = snackbars.showSnackbar(opened, actionLabel = show, duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) {
                        latestTabs.tabs.lastOrNull()?.let { actions.switchTo(it.id) }
                    }
                }
                done
            },
        )
    }
}
