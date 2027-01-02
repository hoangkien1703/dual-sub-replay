package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.MailboxState
import com.kienhoang.dualsubreplay.ui.theme.brandBackground
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.kienhoang.dualsubreplay.ui.theme.IconButton

/** True while the side menu is open: the page's own Back waits, so Back closes the menu. */
internal val navigationMenuOpen = MutableStateFlow(false)

@Composable
internal fun AppNavigation(
    onPractice: () -> Unit,
    onSettings: () -> Unit,
    onExplore: () -> Unit = {},
    onProgress: () -> Unit = {},
    onVisibilityChange: (Boolean) -> Unit = {},
    tabs: BrowserTabs? = null,
    differentTabAccounts: Boolean = false,
    tabActions: BrowserTabActions = BrowserTabActions(),
    content: @Composable (menuButton: @Composable () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var draggingTab by remember { mutableStateOf(false) }
    var pendingSponsorThankYou by rememberSaveable { mutableStateOf(false) }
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
    // Practice, Settings and the rest open while the menu slides away, so the slower slide adds no wait.
    val closeMenu: () -> Unit = { scope.launch { drawer.close() } }
    val appMotion = MaterialTheme.motionScheme
    // Only ModalNavigationDrawer itself reads the menu's motion; the menu and the page keep the app's.
    MaterialTheme(motionScheme = MenuMotionScheme) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen && !draggingTab,
            drawerContent = {
                MaterialTheme(motionScheme = appMotion) {
                    MenuSheet(
                        closeMenu = closeMenu,
                        tabs = tabs,
                        differentTabAccounts = differentTabAccounts,
                        tabActions = tabActions,
                        draggingTab = draggingTab,
                        onDraggingTabChange = { draggingTab = it },
                        onPractice = onPractice,
                        onExplore = onExplore,
                        onProgress = onProgress,
                        onSettings = onSettings,
                        onSponsorOpened = { pendingSponsorThankYou = true },
                    )
                }
            },
        ) {
            MaterialTheme(motionScheme = appMotion) {
                AppUpdateDialogHost()
                MailboxUpdates()
                // TV home holds the menu's places; a remote that reached the menu could not leave it.
                val tvLayout = LocalTvLayout.current
                content {
                    if (!tvLayout) NavigationMenuButton { scope.launch { drawer.open() } }
                }
                AppNoticesHost()
                SponsorReturnThankYouHost(
                    pending = pendingSponsorThankYou,
                    onConsumed = { pendingSponsorThankYou = false },
                )
            }
        }
    }
}

/** The menu itself: the tabs, the app's places and the footer. */
@Composable
private fun MenuSheet(
    closeMenu: () -> Unit,
    tabs: BrowserTabs?,
    differentTabAccounts: Boolean,
    tabActions: BrowserTabActions,
    draggingTab: Boolean,
    onDraggingTabChange: (Boolean) -> Unit,
    onPractice: () -> Unit,
    onExplore: () -> Unit,
    onProgress: () -> Unit,
    onSettings: () -> Unit,
    onSponsorOpened: () -> Unit = {},
) {
    val drawerScrollState = rememberScrollState()
    var viewportTop by remember { mutableFloatStateOf(0f) }
    var viewportBottom by remember { mutableFloatStateOf(0f) }
    // Narrower than the screen, like the AI assistant panel, so the dimmed page stays in view while
    // the menu slides and a tap there closes it. No drawerState here: Material's predictive-back
    // handler then takes Back and its close is cut short, leaving the menu open (CI, 2026-12-10).
    BoxWithConstraints {
        ModalDrawerSheet(
            Modifier.widthIn(max = maxWidth * MENU_WIDTH_FRACTION).testTag("navigation_menu_sheet"),
        ) {
            // The menu scrolls above the link bar, which stays pinned at the bottom so Discord, GitHub and
            // Report a problem are in view however many tabs are open (owner pick 2026-12-16).
            Column(Modifier.fillMaxHeight()) {
                BoxWithConstraints(
                    Modifier.weight(1f).onGloballyPositioned { coords ->
                        val top = coords.positionInRoot().y
                        viewportTop = top
                        viewportBottom = top + coords.size.height
                    },
                ) {
                    Column(
                        Modifier
                            // While a tab is held, only its edge scroller should move the menu.
                            .verticalScroll(drawerScrollState, enabled = !draggingTab)
                            .heightIn(min = maxHeight)
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            DrawerHeader(onClose = closeMenu)
                            // A row of its own, so the app's name keeps its width; the open-source app draws nothing.
                            CloudAccountButton()
                            if (tabs != null) {
                                DrawerTabsSection(
                                    tabs = tabs,
                                    differentAccounts = differentTabAccounts,
                                    actions = tabActions,
                                    closeDrawer = closeMenu,
                                    drawerScrollState = drawerScrollState,
                                    drawerViewportTop = viewportTop,
                                    drawerViewportBottom = viewportBottom,
                                    onDraggingChange = onDraggingTabChange,
                                )
                            }
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.School, contentDescription = null) },
                                label = { MenuRowName(stringResource(R.string.navigation_practice)) },
                                selected = false,
                                modifier = Modifier.menuRowHeight().testTag("open_saved_words"),
                                onClick = {
                                    closeMenu()
                                    onPractice()
                                },
                            )
                            // In the Play build Explore has the YouTube videos only (owner 2026-12-31).
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                                label = {
                                    ExploreMenuName()
                                },
                                selected = false,
                                modifier = Modifier.menuRowHeight().testTag("open_explore"),
                                onClick = {
                                    closeMenu()
                                    onExplore()
                                },
                            )
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.Insights, contentDescription = null) },
                                label = { MenuRowName(stringResource(R.string.navigation_progress)) },
                                selected = false,
                                modifier = Modifier.menuRowHeight().testTag("open_progress"),
                                onClick = {
                                    closeMenu()
                                    onProgress()
                                },
                            )
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { MenuRowName(stringResource(R.string.navigation_settings)) },
                                selected = false,
                                modifier = Modifier.menuRowHeight(),
                                onClick = {
                                    closeMenu()
                                    onSettings()
                                },
                            )
                        }
                        Column(Modifier.padding(horizontal = 4.dp)) {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            DrawerFooter(beforeOpen = { closeMenu() })
                        }
                    }
                }
                DrawerLinkBar(
                    showDivider = drawerScrollState.canScrollForward,
                    beforeOpen = { closeMenu() },
                    onSponsorOpened = onSponsorOpened,
                )
            }
        }
    }
}

/**
 * The side menu's motion: one soft spring for opening, closing, swiping and Back, the same one the
 * AI assistant panel slides with (spring, no bounce, medium-low stiffness). Material's drawer opens
 * with a stiffer spring and closes with its "fast effects" spring, about 80 ms, which made the menu
 * feel abrupt next to the panel (owner, 2026-12-10).
 *
 * Only ModalNavigationDrawer reads this scheme (its Float offset), so the 1 px threshold is safe.
 */
private object MenuMotionScheme : MotionScheme by MotionScheme.standard() {
    private val slide =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f)

    @Suppress("UNCHECKED_CAST")
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = slide as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = slide as FiniteAnimationSpec<T>
}

/**
 * A menu row's height: 48 dp, Android's smallest comfortable touch size, instead of Material's 56 dp, so the whole menu
 * fits with a few tabs open (owner pick 2026-12-24). With very large text the row keeps Material's height and can grow.
 */
@Composable
internal fun Modifier.menuRowHeight(): Modifier = if (LocalDensity.current.fontScale <= MENU_ROW_MAX_FONT_SCALE) height(48.dp) else this

private const val MENU_ROW_MAX_FONT_SCALE = 1.5f

/**
 * The name on a menu row, a little bigger than Material's 16 sp (owner, 2026-12-24). It stays on one line: with very large
 * text a long name gets smaller instead of breaking in two, as [MenuTitle] does.
 */
@Composable
internal fun MenuRowName(
    text: String,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge.copy(color = LocalContentColor.current, fontSize = MENU_NAME_SIZE),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = MENU_NAME_MIN_SIZE, maxFontSize = MENU_NAME_SIZE),
    )
}

/** Explore's name with its small "(beta)", both standing on the same line of text. */
@Composable
private fun ExploreMenuName() {
    Row {
        MenuRowName(stringResource(R.string.explore_title), Modifier.weight(1f, fill = false).alignByBaseline())
        ExploreBetaLabel(Modifier.alignByBaseline().padding(start = 6.dp))
    }
}

internal val MENU_NAME_SIZE = 18.sp
private val MENU_NAME_MIN_SIZE = 10.sp

/** The menu's widest share of the screen, as for the AI assistant panel; never wider than Material's 360 dp. */
private const val MENU_WIDTH_FRACTION = 0.88f

/** The ☰ button, with a dot while a message came after the inbox was last opened and is still unread. */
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
                    if (mailbox.hasNew) {
                        stringResource(R.string.navigation_open_menu_unread)
                    } else {
                        stringResource(R.string.navigation_open_menu)
                    },
                modifier = Modifier.size(24.dp),
            )
            if (mailbox.hasNew) UnreadDot(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp), "menu_unread_dot")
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
            MenuTitle()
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

/**
 * The app's name on one line: the menu is narrower than the screen (as the AI panel), so with large
 * text the name gets smaller instead of breaking in two (owner, 2026-12-11).
 */
@Composable
private fun MenuTitle() {
    val style = MaterialTheme.typography.titleLarge
    BasicText(
        "Linami",
        modifier = Modifier.testTag("navigation_menu_title"),
        style = style.copy(color = style.color.takeOrElse { LocalContentColor.current }),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = MENU_TITLE_MIN_SIZE, maxFontSize = style.fontSize),
    )
}

private val MENU_TITLE_MIN_SIZE = 14.sp
