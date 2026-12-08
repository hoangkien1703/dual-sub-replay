package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.MailboxState
import com.kienhoang.dualsubreplay.ui.theme.brandBackground
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** True while the side menu is open: the page's own Back waits, so Back closes the menu. */
internal val navigationMenuOpen = MutableStateFlow(false)

@Composable
internal fun AppNavigation(
    onPractice: () -> Unit,
    onSettings: () -> Unit,
    onProgress: () -> Unit = {},
    onVisibilityChange: (Boolean) -> Unit = {},
    tabs: BrowserTabs? = null,
    differentTabAccounts: Boolean = false,
    tabActions: BrowserTabActions = BrowserTabActions(),
    content: @Composable (menuButton: @Composable () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val drawerScrollState = rememberScrollState()
    var draggingTab by remember { mutableStateOf(false) }
    var viewportTop by remember { mutableFloatStateOf(0f) }
    var viewportBottom by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(drawer.currentValue, drawer.targetValue) {
        val open = drawer.currentValue == DrawerValue.Open || drawer.targetValue == DrawerValue.Open
        navigationMenuOpen.value = open
        onVisibilityChange(open)
    }
    DisposableEffect(Unit) {
        onDispose {
            navigationMenuOpen.value = false
            onVisibilityChange(false)
        }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen && !draggingTab,
        drawerContent = {
            ModalDrawerSheet {
                BoxWithConstraints(
                    Modifier.fillMaxHeight().onGloballyPositioned { coords ->
                        val top = coords.positionInRoot().y
                        viewportTop = top
                        viewportBottom = top + coords.size.height
                    },
                ) {
                    Column(
                        Modifier.verticalScroll(drawerScrollState).heightIn(min = maxHeight).padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            DrawerHeader(onClose = { scope.launch { drawer.close() } })
                            Spacer(Modifier.height(8.dp))
                            if (tabs != null) {
                                DrawerTabsSection(
                                    tabs = tabs,
                                    differentAccounts = differentTabAccounts,
                                    actions = tabActions,
                                    closeDrawer = { scope.launch { drawer.close() } },
                                    drawerScrollState = drawerScrollState,
                                    drawerViewportTop = viewportTop,
                                    drawerViewportBottom = viewportBottom,
                                    onDraggingChange = { draggingTab = it },
                                )
                            }
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.School, contentDescription = null) },
                                label = { Text(stringResource(R.string.navigation_practice)) }, selected = false,
                                modifier = Modifier.testTag("open_saved_words"),
                                onClick = { scope.launch { drawer.close(); onPractice() } },
                            )
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.Insights, contentDescription = null) },
                                label = { Text(stringResource(R.string.navigation_progress)) },
                                selected = false,
                                modifier = Modifier.testTag("open_progress"),
                                onClick = {
                                    scope.launch {
                                        drawer.close()
                                        onProgress()
                                    }
                                },
                            )
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text(stringResource(R.string.navigation_settings)) }, selected = false,
                                onClick = { scope.launch { drawer.close(); onSettings() } },
                            )
                        }
                        Column(Modifier.padding(horizontal = 4.dp)) {
                            HorizontalDivider(Modifier.padding(vertical = 16.dp))
                            AppLanguageButton()
                            DrawerFooter(beforeOpen = { drawer.close() })
                        }
                    }
                }
            }
        },
    ) {
        AppUpdateDialogHost()
        MailboxUpdates()
        // TV home holds the menu's places; a remote that reached the menu could not leave it.
        val tvLayout = LocalTvLayout.current
        content {
            if (!tvLayout) NavigationMenuButton { scope.launch { drawer.open() } }
        }
        AppNoticesHost()
    }
}

/** The ☰ button, with a dot while a message in the mailbox is unread. */
@Composable
private fun NavigationMenuButton(onClick: () -> Unit) {
    val mailbox by MailboxState.mailbox.collectAsState()
    Box(
        modifier = Modifier.size(width = TOP_BAR_BUTTON_WIDTH, height = TOP_BAR_BUTTON_HEIGHT)
            .testTag("navigation_menu_button")
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.padding(start = 12.dp)) {
            Icon(
                Icons.Default.Menu,
                contentDescription =
                    if (mailbox.unread) {
                        stringResource(R.string.navigation_open_menu_unread)
                    } else {
                        stringResource(R.string.navigation_open_menu)
                    },
                modifier = Modifier.size(24.dp),
            )
            if (mailbox.unread) UnreadDot(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp), "menu_unread_dot")
        }
    }
}

@Composable
private fun DrawerHeader(onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The app logo, as on the launcher and in the README: a rounded square in the logo's gradient
        // (owner pick 2026-11-21: only the logo changes, the header stays as it was). Hat and snow Dec 15 to Jan 1.
        val holiday = rememberHolidayLogoLayers(withSnowflakes = true)
        Surface(
            modifier =
                Modifier
                    .size(40.dp)
                    .holidayLogo(holiday, markSize = DRAWER_LOGO_MARK_SIZE)
                    .brandBackground(brandColors(), RoundedCornerShape(10.dp)),
            shape = RoundedCornerShape(10.dp),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_app_logo_mark),
                    contentDescription = null,
                    modifier = Modifier.size(DRAWER_LOGO_MARK_SIZE),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("DualSub Replay", style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.navigation_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MailboxButton()
        IconButton(onClick = onClose, modifier = Modifier.testTag("close_navigation_menu")) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.navigation_close_menu))
        }
    }
}

private val DRAWER_LOGO_MARK_SIZE = 26.dp
