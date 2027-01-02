package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.height
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Menu → Tabs (N), the empty page once every tab is closed, and the account tags (owner request 2026-10-27). */
class YouTubeTabsUiTest {
    @get:Rule val compose = createComposeRule()

    private val video = "https://m.youtube.com/watch?v=dQw4w9WgXcQ"
    private val secondVideo = "https://m.youtube.com/watch?v=M7lc1UVf-VE"
    private val search = "https://m.youtube.com/results?search_query=japanese"

    @Before fun foldTheTabList() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        WebTabIcons.clear(context)
        studyPreferences(context)
            .edit()
            .remove(DRAWER_TABS_OPEN_PREFERENCE)
            .remove(NEW_TAB_DEFAULT_PREFERENCE)
            .commit()
        context
            .getSharedPreferences("dual_sub_preferences", 0)
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    @After fun clearThemeOverride() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        WebTabIcons.clear(context)
        studyPreferences(context).edit().remove(NEW_TAB_DEFAULT_PREFERENCE).commit()
        context
            .getSharedPreferences("dual_sub_preferences", 0)
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    private fun twoTabs() =
        BrowserTabs()
            .opened(video)!!
            .withActive { it.copy(title = "Learn Japanese with anime") }
            .opened(search)!!

    private fun mixedHeightTabs() =
        BrowserTabs()
            .opened(YOUTUBE_HOME_URL)!!
            .opened(video)!!
            .withActive { it.copy(title = "SQL Full Course for Beginners (30 Hours) — From Zero to Hero") }
            .opened(secondVideo, account = 2)!!
            .withActive { it.copy(title = "N4 Japanese Listening Practice — Let's go on a trip!") }
            .switchedTo(2)

    @Test fun tabsSitAbovePracticeAndUnfoldIntoTheList() {
        var tabs by mutableStateOf(twoTabs())
        var opened = 0
        val switched = mutableListOf<Long>()
        val actions =
            BrowserTabActions(
                switchTo = { id ->
                    switched += id
                    tabs = tabs.switchedTo(id)
                },
                close = { id -> tabs = tabs.closed(id) },
                openNew = { account ->
                    assertEquals(MAIN_TAB_ACCOUNT, account)
                    opened++
                    true
                },
            )
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}, tabs = tabs, tabActions = actions) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithText("Tabs (2)").assertIsDisplayed()
        val tabsTop =
            compose
                .onNodeWithTag("open_tabs")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val practiceTop =
            compose
                .onNodeWithTag("open_saved_words")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertTrue("Tabs must sit above Practice", tabsTop < practiceTop)

        compose.onNodeWithTag("open_tabs").performClick()
        compose.onNodeWithText("Learn Japanese with anime").assertIsDisplayed()
        compose.onNodeWithText("YouTube search").assertIsDisplayed()
        compose.onNodeWithTag("browser_tab_2").assertIsSelected()
        saveUiEvidence("tabs-drawer")

        compose.onNodeWithTag("close_browser_tab_2").performClick()
        compose.onNodeWithText("Tabs (1)").assertIsDisplayed()
        compose.onNodeWithTag("new_tab").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opened) }

        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("browser_tab_1").performClick()
        compose.runOnIdle { assertEquals(listOf(1L), switched) }
    }

    @Test fun otherAccountsShowOnlyWhenTheSettingIsOn() {
        var accountsOn by mutableStateOf(false)
        val tabs = twoTabs().withActive { it.copy(account = 2) }
        val requested = mutableListOf<Int>()
        val actions =
            BrowserTabActions(openNew = { account ->
                requested += account
                true
            })
        compose.setContent {
            DualSubTheme {
                AppNavigation(
                    onPractice = {},
                    onSettings = {},
                    tabs = tabs,
                    differentTabAccounts = accountsOn,
                    tabActions = actions,
                ) { menu ->
                    menu()
                }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()
        compose.onNodeWithTag("new_tab").assertIsDisplayed()
        // The account name is a Text inside the clickable tab row, so it is in the unmerged tree.
        compose.onNodeWithTag("browser_tab_account_2", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("new_tab_other_account").assertDoesNotExist()

        accountsOn = true
        compose.onNodeWithTag("browser_tab_account_2", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Account 2").assertIsDisplayed()
        compose.onNodeWithTag("new_tab_other_account").performScrollTo().performClick()
        saveUiEvidence("tabs-other-account")
        compose.onNodeWithTag("new_tab_account_3").performClick()
        compose.runOnIdle { assertEquals(listOf(3), requested) }
    }

    // Phone test of build 544: the picture stayed on the first video after the tab moved on.
    @Test fun theTabPictureFollowsTheTabsPage() {
        TabThumbnails.put(browserTabThumbnailUrl(video)!!, ImageBitmap(16, 9))
        var tabs by mutableStateOf(BrowserTabs().opened(video)!!)
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}, tabs = tabs) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()
        val picture = compose.onNodeWithTag("browser_tab_thumbnail", useUnmergedTree = true)
        picture.assertIsDisplayed()

        compose.runOnIdle { tabs = tabs.withActiveUrl(search) }
        picture.assertDoesNotExist()

        compose.runOnIdle { tabs = tabs.withActiveUrl(video) }
        picture.assertIsDisplayed()
    }

    @Test fun aFullListSaysSoInsteadOfOfferingANewTab() {
        val full = (1..MAX_BROWSER_TABS).fold(BrowserTabs()) { state, _ -> state.opened(video)!! }
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}, tabs = full) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithText("Tabs (10)").performClick()
        compose.onNodeWithTag("new_tab").assertDoesNotExist()
        compose.onNodeWithText("Up to 10 tabs can be open. Close one to open another.").performScrollTo().assertIsDisplayed()
    }

    @Test fun everyTabClosedShowsTheEmptyPage() {
        var opened = 0
        compose.setContent {
            DualSubTheme {
                Column {
                    Text("top bar")
                    EmptyTabsPage(onOpenNewTab = { opened++ }, modifier = Modifier.fillMaxSize())
                }
            }
        }
        compose.onNodeWithText("No YouTube tabs open").assertIsDisplayed()
        compose.onNodeWithText("You closed every tab. Open a new YouTube tab to keep watching with dual subtitles.").assertIsDisplayed()
        saveUiEvidence("tabs-empty-page")
        compose.onNodeWithTag("empty_tabs_open_new").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun longPressMenuOpensTheVideoInANewTabOrHere() {
        var link by mutableStateOf<LongPressedVideoLink?>(LongPressedVideoLink(video, 40f, 80f))
        val newTabs = mutableListOf<String>()
        val here = mutableListOf<String>()
        compose.setContent {
            DualSubTheme {
                OpenInNewTabMenu(link, onOpenInNewTab = { newTabs += it }, onOpenHere = { here += it }, onDismiss = { link = null })
            }
        }
        compose.onNodeWithText("Open in new tab").assertIsDisplayed()
        saveUiEvidence("tabs-long-press-menu")
        compose.onNodeWithTag("open_in_new_tab").performClick()
        compose.runOnIdle { assertEquals(listOf(video), newTabs) }
        compose.runOnIdle { link = LongPressedVideoLink(video, 40f, 80f) }
        compose.onNodeWithTag("open_link_here").performClick()
        compose.runOnIdle { assertEquals(listOf(video), here) }
    }

    /** A page with the tab actions' message area and one button that opens [secondVideo] in a new tab. */
    private fun setOpenInNewTabPage(
        tabs: () -> BrowserTabs,
        actions: BrowserTabActions,
    ) {
        compose.setContent {
            DualSubTheme {
                val snackbars = remember { SnackbarHostState() }
                val pageActions = rememberPageTabActions(actions, tabs(), snackbars)
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Button(
                        onClick = { pageActions.openInNew(secondVideo) },
                        Modifier.align(Alignment.Center).testTag("open_second_video"),
                    ) { Text("open") }
                    SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }

    /** Bug 2026-12-11: "Opened in a new tab · Show" stayed on screen until dismissed. */
    @Test fun openedInNewTabMessageClosesByItself() {
        var tabs by mutableStateOf(twoTabs())
        val actions = BrowserTabActions(openInNew = { url -> tabs.opened(url, activate = false)?.also { tabs = it } != null })
        setOpenInNewTabPage({ tabs }, actions)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("open_second_video").performClick()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.onNodeWithText("Opened in a new tab").assertIsDisplayed()
        // The composition's own picture: a device screenshot can still show the message fading in.
        saveUiEvidence("tabs-opened-in-new-tab-message", compose.onRoot().captureToImage())
        compose.mainClock.advanceTimeBy(5_000L)
        compose.onNodeWithText("Opened in a new tab").assertDoesNotExist()
        compose.runOnIdle { assertEquals(2L, tabs.activeId) }
    }

    @Test fun openedInNewTabMessageShowsTheTabOrClosesOnATabSwitch() {
        var tabs by mutableStateOf(twoTabs())
        val actions =
            BrowserTabActions(
                switchTo = { id -> tabs = tabs.switchedTo(id) },
                openInNew = { url -> tabs.opened(url, activate = false)?.also { tabs = it } != null },
            )
        setOpenInNewTabPage({ tabs }, actions)
        compose.mainClock.autoAdvance = false

        // Show opens the new tab.
        compose.onNodeWithTag("open_second_video").performClick()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.onNodeWithText("Show").performClick()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.runOnIdle { assertEquals(3L, tabs.activeId) }
        compose.onNodeWithText("Opened in a new tab").assertDoesNotExist()

        // Switching to another tab closes the message.
        compose.onNodeWithTag("open_second_video").performClick()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.onNodeWithText("Opened in a new tab").assertIsDisplayed()
        compose.runOnIdle { tabs = tabs.switchedTo(1L) }
        compose.mainClock.advanceTimeBy(1_000L)
        compose.onNodeWithText("Opened in a new tab").assertDoesNotExist()
    }

    @Test fun holdingAndDraggingATabReordersWithoutSwitchingOrClosingDrawer() {
        var tabs by mutableStateOf(mixedHeightTabs())
        val switched = mutableListOf<Long>()
        val actions =
            BrowserTabActions(
                switchTo = { id ->
                    switched += id
                    tabs = tabs.switchedTo(id)
                },
                close = { id -> tabs = tabs.closed(id) },
                move = { from, to -> tabs = tabs.moved(from, to) },
            )
        compose.setContent {
            DualSubTheme {
                AppNavigation(
                    onPractice = {},
                    onSettings = {},
                    tabs = tabs,
                    differentTabAccounts = true,
                    tabActions = actions,
                ) { menu ->
                    menu()
                }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()
        compose.waitForIdle()

        val listBounds = compose.onNodeWithTag("browser_tabs_list").fetchSemanticsNode().boundsInRoot
        val tab1Bounds = compose.onNodeWithTag("browser_tab_1").fetchSemanticsNode().boundsInRoot
        val tab1CenterY = tab1Bounds.center.y - listBounds.top
        val tab3Bounds = compose.onNodeWithTag("browser_tab_3").fetchSemanticsNode().boundsInRoot
        val tab3Start = Offset(x = listBounds.width * 0.3f, y = tab3Bounds.center.y - listBounds.top)
        val tab1Target = Offset(x = listBounds.width * 0.3f, y = tab1CenterY)

        val list = compose.onNodeWithTag("browser_tabs_list")
        val insideScrollableMenu = hasAnyAncestor(hasScrollAction())
        list.assert(insideScrollableMenu)

        // Hold and drag the bottom Account 2 tab up to the top slot, capturing mid-drag evidence.
        compose.onNodeWithTag("browser_tabs_list").performTouchInput {
            down(tab3Start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
            moveTo(Offset(tab3Start.x, (tab3Start.y + tab1Target.y) / 2f))
        }
        compose.waitForIdle()
        list.assert(!insideScrollableMenu)
        saveUiEvidence("tabs-reorder-dragging-dark")

        compose.onNodeWithTag("browser_tabs_list").performTouchInput {
            moveTo(tab1Target)
            moveTo(Offset(tab1Target.x, -tab1CenterY))
        }
        compose.waitForIdle()
        list.assert(!insideScrollableMenu)
        list.performTouchInput { up() }
        list.assert(insideScrollableMenu)
        compose.waitForIdle()

        compose.runOnIdle {
            assertEquals(listOf(3L, 1L, 2L), tabs.tabs.map { it.id })
            assertEquals(2L, tabs.activeId)
            assertTrue("Reordering must not switch tabs", switched.isEmpty())
        }
        compose.onNodeWithTag("browser_tab_3").assertIsDisplayed()

        // Holding a tab without moving must not switch to it.
        val tab1BoundsAfter = compose.onNodeWithTag("browser_tab_1").fetchSemanticsNode().boundsInRoot
        val tab1Hold = Offset(x = listBounds.width * 0.3f, y = tab1BoundsAfter.center.y - listBounds.top)
        compose.onNodeWithTag("browser_tabs_list").performTouchInput {
            down(tab1Hold)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
            up()
        }
        compose.runOnIdle { assertTrue("Stationary hold must not switch tabs", switched.isEmpty()) }

        // Holding the close button and dragging must not reorder.
        val closeBounds = compose.onNodeWithTag("close_browser_tab_3", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val closeStart = Offset(x = closeBounds.center.x - listBounds.left, y = closeBounds.center.y - listBounds.top)
        compose.onNodeWithTag("browser_tabs_list").performTouchInput {
            down(closeStart)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
            moveTo(Offset(closeStart.x, listBounds.height - 10f))
            up()
        }
        compose.runOnIdle { assertEquals(listOf(3L, 1L, 2L), tabs.tabs.map { it.id }) }
    }

    @Test fun lightThemeDragAndTalkBackActionsReorderTabs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context
            .getSharedPreferences("dual_sub_preferences", 0)
            .edit()
            .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
            .commit()
        var tabs by mutableStateOf(mixedHeightTabs())
        val actions = BrowserTabActions(move = { from, to -> tabs = tabs.moved(from, to) })
        compose.setContent {
            DualSubTheme {
                AppNavigation(
                    onPractice = {},
                    onSettings = {},
                    tabs = tabs,
                    differentTabAccounts = true,
                    tabActions = actions,
                ) { menu ->
                    menu()
                }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()
        compose.waitForIdle()

        // Verify TalkBack custom actions reflect each tab's position.
        val firstActions = compose.onNodeWithTag("browser_tab_1").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move tab down"), firstActions.map { it.label })
        val middleActions = compose.onNodeWithTag("browser_tab_2").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move tab up", "Move tab down"), middleActions.map { it.label })
        val lastActions = compose.onNodeWithTag("browser_tab_3").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move tab up"), lastActions.map { it.label })

        // Invoke TalkBack "Move tab up" on the last tab.
        compose.runOnIdle { assertTrue(lastActions.single().action()) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(1L, 3L, 2L), tabs.tabs.map { it.id }) }

        // Capture a Light-theme mid-drag screenshot to verify lifted styling on Light theme too.
        val listBounds = compose.onNodeWithTag("browser_tabs_list").fetchSemanticsNode().boundsInRoot
        val tab3Bounds = compose.onNodeWithTag("browser_tab_3").fetchSemanticsNode().boundsInRoot
        val start = Offset(x = listBounds.width * 0.3f, y = tab3Bounds.center.y - listBounds.top)
        compose.onNodeWithTag("browser_tabs_list").performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
            moveTo(Offset(start.x, start.y - 30f))
        }
        compose.waitForIdle()
        saveUiEvidence("tabs-reorder-dragging-light")
        compose.onNodeWithTag("browser_tabs_list").performTouchInput { up() }
    }

    @Test
    fun exploreWebTabsShowSiteLogosAndDropOldLogoOnHostChange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        TabThumbnails.put(browserTabThumbnailUrl(video)!!, syntheticVideoThumbnail())
        WebTabIcons.put("https://anime.example.org/episode-1", syntheticOpaqueLogo())
        WebTabIcons.put("https://www.google.com/search?q=japanese", syntheticMulticolorLogo())
        WebTabIcons.put("https://github.com/hoangkien1703/dual-sub-replay", syntheticDarkTransparentLogo())

        var tabs by mutableStateOf(
            BrowserTabs()
                .opened(video, account = 2)!!
                .withActiveTitle("Lord of the Mysteries Audiobook | Chapters 211-215")
                .opened("https://anime.example.org/episode-1", webBrowser = true)!!
                .withActiveTitle("Lord of Mysteries Specials - Episode 1")
                .opened("https://www.google.com/search?q=japanese", webBrowser = true)!!
                .withActiveTitle("Google")
                .opened("https://github.com/hoangkien1703/dual-sub-replay", webBrowser = true)!!
                .withActiveTitle("GitHub")
                .opened("https://noicon.example.net/", webBrowser = true)!!
                .withActiveTitle("No icon site")
                .switchedTo(3L),
        )
        compose.setContent {
            DualSubTheme {
                AppNavigation(
                    onPractice = {},
                    onSettings = {},
                    tabs = tabs,
                    differentTabAccounts = true,
                ) { menu ->
                    menu()
                }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("browser_tab_thumbnail", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("browser_tab_web_logo_2", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("browser_tab_web_logo_3", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("browser_tab_web_logo_4", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("browser_tab_web_logo_5", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("tabs-web-logos-dark")

        // Switch to Light theme to verify contrast backing and logo legibility on light backgrounds.
        compose.runOnIdle {
            context
                .getSharedPreferences("dual_sub_preferences", 0)
                .edit()
                .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
                .commit()
        }
        compose.waitForIdle()
        saveUiEvidence("tabs-web-logos-light")

        // Navigating to a host without an icon immediately drops the old host's logo.
        compose.runOnIdle { tabs = tabs.withActiveUrl("https://noicon.example.net/article") }
        compose.waitForIdle()
        compose.onNodeWithTag("browser_tab_web_logo_3", useUnmergedTree = true).assertDoesNotExist()

        // Navigating to google.com without www shares the normalized host key with www.google.com.
        compose.runOnIdle { tabs = tabs.withActiveUrl("https://google.com/") }
        compose.waitForIdle()
        compose.onNodeWithTag("browser_tab_web_logo_3", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun newTabStartPageOffersYouTubeWebSearchAndBookmarksInDarkAndLightThemes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        WebTabIcons.put("syosetu.com", syntheticOpaqueLogo())
        val openedYouTube = mutableListOf<String>()
        val openedWeb = mutableListOf<String>()
        val bookmarks = listOf("https://syosetu.com/novel/123", "https://nhk.or.jp/news/easy")
        compose.setContent {
            DualSubTheme {
                NewTabStartPage(
                    onOpenYouTube = { openedYouTube += it },
                    onOpenWeb = { openedWeb += it },
                    initialBookmarks = bookmarks,
                    modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                )
            }
        }
        compose.onNodeWithTag("new_tab_start_page").assertIsDisplayed()
        compose.onNodeWithTag("start_page_youtube").assertIsDisplayed()
        compose.onNodeWithTag("start_page_web").assertIsDisplayed()
        compose.onNodeWithTag("start_page_bookmarks").assertIsDisplayed()
        val youtubeHeight = compose.onNodeWithTag("start_page_youtube").getUnclippedBoundsInRoot().height
        val webHeight = compose.onNodeWithTag("start_page_web").getUnclippedBoundsInRoot().height
        assertTrue(
            "Expected YouTube hero card ($youtubeHeight) to be much taller than Browse the web ($webHeight)",
            youtubeHeight >= webHeight * 1.6f,
        )
        saveUiEvidence("start-page-dark")

        compose.runOnIdle {
            context
                .getSharedPreferences("dual_sub_preferences", 0)
                .edit()
                .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
                .commit()
        }
        compose.waitForIdle()
        saveUiEvidence("start-page-light")

        compose.onNodeWithTag("start_page_youtube").performClick()
        compose.onNodeWithTag("start_page_web").performClick()
        compose.onNodeWithTag("start_page_search").performTextInput("japanese light novel")
        compose.onNodeWithTag("start_page_search_go").performClick()
        compose.onNodeWithTag("start_page_search").performTextClearance()
        compose.onNodeWithTag("start_page_search").performTextInput("https://youtu.be/dQw4w9WgXcQ")
        compose.onNodeWithTag("start_page_search_go").performClick()
        compose.onNodeWithTag("start_page_bookmark_syosetu.com/novel/123").performClick()
        compose.runOnIdle {
            assertEquals(listOf(YOUTUBE_HOME_URL, "https://www.youtube.com/watch?v=dQw4w9WgXcQ"), openedYouTube)
            assertEquals(
                listOf(
                    WEB_BROWSER_HOME_URL,
                    "https://www.google.com/search?q=japanese+light+novel",
                    "https://syosetu.com/novel/123",
                ),
                openedWeb,
            )
        }
    }

    @Test
    fun newTabDefaultSettingAndLongPressMenuControlNewTabBehavior() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = studyPreferences(context)
        var startOpens = 0
        var youtubeOpens = 0
        val siteOpens = mutableListOf<String>()
        val siteAccounts = mutableListOf<Int>()
        val actions =
            BrowserTabActions(
                openNew = {
                    youtubeOpens++
                    true
                },
                openStartPage = {
                    startOpens++
                    true
                },
                openSite = { url, account ->
                    siteOpens += url
                    siteAccounts += account
                    true
                },
            )
        compose.setContent {
            DualSubTheme {
                AppNavigation(
                    onPractice = {},
                    onSettings = {},
                    tabs = twoTabs(),
                    differentTabAccounts = true,
                    tabActions = actions,
                ) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_tabs").performClick()

        // Default opens Start page.
        compose.onNodeWithTag("new_tab").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, startOpens) }

        // Long-press shows the quick menu with Start page, YouTube, and Browse the web.
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("new_tab").performScrollTo().performTouchInput { longClick() }
        compose.onNodeWithTag("new_tab_choice_start_page").assertIsDisplayed()
        compose.onNodeWithTag("new_tab_choice_youtube").assertIsDisplayed()
        compose.onNodeWithTag("new_tab_choice_web_browser").assertIsDisplayed()
        saveUiEvidence("tabs-new-tab-quick-menu")
        compose.onNodeWithTag("new_tab_choice_web_browser").performClick()
        compose.runOnIdle { assertEquals(listOf(WEB_BROWSER_HOME_URL), siteOpens) }

        // Changing the setting to YouTube makes tap open YouTube directly.
        compose.runOnIdle {
            prefs.edit().putString(NEW_TAB_DEFAULT_PREFERENCE, NewTabDefault.YOUTUBE.storageValue).commit()
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("new_tab").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, youtubeOpens) }

        // Changing the setting to Browse the web makes tap open Google directly.
        compose.runOnIdle {
            prefs.edit().putString(NEW_TAB_DEFAULT_PREFERENCE, NewTabDefault.WEB_BROWSER.storageValue).commit()
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("new_tab").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(WEB_BROWSER_HOME_URL, WEB_BROWSER_HOME_URL), siteOpens) }

        // "New tab with another account" keeps the picked account in Browse the web too.
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("new_tab_other_account").performScrollTo().performClick()
        compose.onNodeWithTag("new_tab_account_2").performClick()
        compose.runOnIdle { assertEquals(listOf(MAIN_TAB_ACCOUNT, MAIN_TAB_ACCOUNT, 2), siteAccounts) }
    }

    @Test
    fun webYouTubePromptBarShowsInDarkAndLightAndTriggersOpenOrDismiss() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var opened = 0
        var dismissed = 0
        compose.setContent {
            DualSubTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        WebYouTubePromptBar(
                            onOpen = { opened++ },
                            onDismiss = { dismissed++ },
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("web_youtube_prompt_bar").assertIsDisplayed()
        saveUiEvidence("web-youtube-prompt-dark")

        compose.runOnIdle {
            context
                .getSharedPreferences("dual_sub_preferences", 0)
                .edit()
                .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
                .commit()
        }
        compose.waitForIdle()
        saveUiEvidence("web-youtube-prompt-light")

        compose.onNodeWithTag("web_youtube_prompt_open").performClick()
        compose.onNodeWithTag("web_youtube_prompt_dismiss").performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(1, dismissed)
        }
    }

    private fun syntheticVideoThumbnail(): ImageBitmap {
        val bitmap = Bitmap.createBitmap(128, 72, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(24, 34, 52))
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 146, 56) }
        canvas.drawCircle(64f, 36f, 22f, accent)
        return bitmap.asImageBitmap()
    }

    private fun syntheticOpaqueLogo(): WebTabIcon {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(244, 117, 33))
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(24f, 24f, 12f, white)
        return WebTabIcon(bitmap.asImageBitmap(), WebIconContrast.OPAQUE)
    }

    private fun syntheticMulticolorLogo(): WebTabIcon {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val arcRect = RectF(6f, 6f, 42f, 42f)
        val stroke =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 8f
            }
        stroke.color = Color.rgb(234, 67, 53)
        canvas.drawArc(arcRect, 200f, 110f, false, stroke)
        stroke.color = Color.rgb(251, 188, 5)
        canvas.drawArc(arcRect, 125f, 75f, false, stroke)
        stroke.color = Color.rgb(52, 168, 83)
        canvas.drawArc(arcRect, 30f, 95f, false, stroke)
        stroke.color = Color.rgb(66, 133, 244)
        canvas.drawArc(arcRect, 350f, 50f, false, stroke)
        return WebTabIcon(bitmap.asImageBitmap(), WebIconContrast.NEUTRAL)
    }

    private fun syntheticDarkTransparentLogo(): WebTabIcon {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 23, 23) }
        canvas.drawCircle(24f, 24f, 18f, dark)
        return WebTabIcon(bitmap.asImageBitmap(), WebIconContrast.DARK_ON_TRANSPARENT)
    }
}
