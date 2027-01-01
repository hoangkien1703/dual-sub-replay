package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTabsTest {
    private val video = "https://m.youtube.com/watch?v=dQw4w9WgXcQ"
    private val search = "https://m.youtube.com/results?search_query=japanese"

    private fun tabs(vararg urls: String) = urls.fold(BrowserTabs()) { state, url -> state.opened(url)!! }

    @Test
    fun aBrandNewUserStartsWithYouTubeHomeOpen() {
        val start = initialBrowserTabs(stored = null, lastUrl = null)
        assertEquals(listOf(YOUTUBE_HOME_URL), start.tabs.map { it.url })
        assertEquals(start.tabs.single().id, start.activeId)
    }

    @Test
    fun thePageOpenBeforeTabsExistedBecomesTheFirstTab() {
        val start = initialBrowserTabs(stored = null, lastUrl = video)
        assertEquals(video, start.active?.url)
        assertEquals(YOUTUBE_HOME_URL, initialBrowserTabs(null, "https://example.com/").active?.url)
    }

    @Test
    fun savedTabsComeBackAfterARestart() {
        val saved = tabs(video, search).withActive { it.copy(title = "Search", account = 2) }
        assertEquals(saved, decodeBrowserTabs(encodeBrowserTabs(saved)))
        assertEquals(saved, initialBrowserTabs(encodeBrowserTabs(saved), lastUrl = search))
    }

    @Test
    fun afterACrashTheOpenTabStartsOnYouTubeHomeAndTheOthersStay() {
        // Owner OK 2026-12-08: a page that crashes the app can't do it again on every start.
        val saved = tabs(search, video)
        val restored = initialBrowserTabs(encodeBrowserTabs(saved), lastUrl = video, afterCrash = true)
        assertEquals(listOf(search, YOUTUBE_HOME_URL), restored.tabs.map { it.url })
        assertEquals(saved.activeId, restored.activeId)
        assertEquals(YOUTUBE_HOME_URL, initialBrowserTabs(stored = null, lastUrl = video, afterCrash = true).active?.url)
    }

    @Test
    fun theOpenTabTakesTheLatestPageAddress() {
        val saved = tabs(video, search)
        val later = "https://m.youtube.com/results?search_query=korean"
        val restored = initialBrowserTabs(encodeBrowserTabs(saved), lastUrl = later)
        assertEquals(listOf(video, later), restored.tabs.map { it.url })
        assertEquals(saved, initialBrowserTabs(encodeBrowserTabs(saved), lastUrl = "https://example.com/"))
    }

    @Test
    fun closingEveryTabIsKept() {
        val none = tabs(video).let { it.closed(it.activeId!!) }
        assertNull(none.active)
        val restored = initialBrowserTabs(encodeBrowserTabs(none), lastUrl = video)
        assertTrue(restored.tabs.isEmpty())
        assertNull(restored.active)
    }

    @Test
    fun savedTabsDropAddressesOutsideYouTube() {
        val stored = """{"active":2,"tabs":[{"id":1,"url":"https://example.com/"},{"id":2,"url":"$video","account":9}]}"""
        val restored = decodeBrowserTabs(stored)!!
        assertEquals(listOf(video), restored.tabs.map { it.url })
        assertEquals(TAB_ACCOUNT_COUNT, restored.active?.account)
        assertNull(decodeBrowserTabs("not json"))
    }

    @Test
    fun aNewTabOpensAfterTheOthersAndBecomesTheOpenOne() {
        val two = tabs(video, search)
        assertEquals(listOf(1L, 2L), two.tabs.map { it.id })
        assertEquals(2L, two.activeId)
        val background = two.opened(video, activate = false)!!
        assertEquals(2L, background.activeId)
        assertEquals(3, background.tabs.size)
    }

    @Test
    fun noMoreThanTenTabs() {
        val full = tabs(*Array(MAX_BROWSER_TABS) { video })
        assertTrue(full.full)
        assertNull(full.opened(search))
    }

    @Test
    fun closingTheOpenTabOpensTheNextOneOrThePreviousWhenItWasLast() {
        val three = tabs(video, search, YOUTUBE_HOME_URL).switchedTo(2)
        assertEquals(3L, three.closed(2).activeId)
        assertEquals(2L, three.switchedTo(3).closed(3).activeId)
        assertEquals(2L, three.closed(1).activeId)
        assertEquals(three, three.closed(42))
    }

    @Test
    fun switchingOnlyOpensATabThatExists() {
        val two = tabs(video, search)
        assertEquals(1L, two.switchedTo(1).activeId)
        assertEquals(2L, two.switchedTo(9).activeId)
    }

    @Test
    fun theTabTitleDropsYouTubesEnding() {
        assertEquals("Learn Japanese in 10 minutes", browserTabTitle("Learn Japanese in 10 minutes - YouTube"))
        assertEquals("", browserTabTitle("YouTube"))
        assertEquals("", browserTabTitle(null))
    }

    @Test
    fun tabKindsAndPictures() {
        assertEquals(BrowserTabKind.VIDEO, browserTabKind(video))
        assertEquals(BrowserTabKind.HOME, browserTabKind(YOUTUBE_HOME_URL))
        assertEquals(BrowserTabKind.SEARCH, browserTabKind(search))
        assertEquals(BrowserTabKind.OTHER, browserTabKind("https://m.youtube.com/@channel"))
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg", browserTabThumbnailUrl(video))
        assertNull(browserTabThumbnailUrl(search))
    }

    @Test
    fun aVideoReopensWhereItWasLeft() {
        assertEquals("$video&t=95s", watchUrlAt(video, 95_400))
        assertEquals("$video&t=120s", watchUrlAt("$video&t=10s", 120_000))
        assertEquals(video, watchUrlAt("$video&t=10s", 2_000))
        assertEquals(search, watchUrlAt(search, 95_000))
        assertEquals("https://m.youtube.com/shorts/dQw4w9WgXcQ", watchUrlAt("https://m.youtube.com/shorts/dQw4w9WgXcQ", 95_000))
    }

    @Test
    fun otherAccountsOnlyCountWhileTheSettingIsOn() {
        val tab = BrowserTab(id = 1, url = video, account = 3)
        assertEquals(3, effectiveTabAccount(tab, differentAccountsOn = true))
        assertEquals(MAIN_TAB_ACCOUNT, effectiveTabAccount(tab, differentAccountsOn = false))
        assertEquals(MAIN_TAB_ACCOUNT, effectiveTabAccount(null, differentAccountsOn = true))
        assertEquals(2, normalizeTabAccount(2))
        assertEquals(MAIN_TAB_ACCOUNT, normalizeTabAccount(0))
    }

    @Test
    fun onlyYouTubeVideoLinksOfferOpenInNewTab() {
        assertEquals(video, videoLinkOrNull(video))
        assertNull(videoLinkOrNull(search))
        assertNull(videoLinkOrNull("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(videoLinkOrNull(null))
        assertFalse(tabs(video).full)
    }

    @Test
    fun movingATabReordersWithoutChangingTheOpenOneAndSurvivesRestart() {
        val three = tabs(YOUTUBE_HOME_URL, video, search).switchedTo(2)
        val down = three.moved(fromIndex = 0, toIndex = 2)
        assertEquals(listOf(2L, 3L, 1L), down.tabs.map { it.id })
        assertEquals(2L, down.activeId)
        assertEquals(down, decodeBrowserTabs(encodeBrowserTabs(down)))

        val up = down.moved(fromIndex = 2, toIndex = 0)
        assertEquals(three, up)

        // Out-of-bounds and no-op moves return the state unchanged.
        assertEquals(three, three.moved(fromIndex = 1, toIndex = 1))
        assertEquals(three, three.moved(fromIndex = -1, toIndex = 2))
        assertEquals(three, three.moved(fromIndex = 0, toIndex = 9))
    }

    @Test
    fun targetTabIndexHandlesVariableRowHeightsWithoutOscillation() {
        // Mixed heights: 1-line home (48), tall 2-line video + Account 2 (100), 2-line video (60).
        val heights = listOf(48f, 100f, 60f)

        // Tall row (index 1, top=48) dragging up past short row (index 0, midpoint=24).
        assertEquals(1, targetTabIndex(heights, startIndex = 1, draggedTop = 48f))
        assertEquals(1, targetTabIndex(heights, startIndex = 1, draggedTop = 24.5f))
        assertEquals(0, targetTabIndex(heights, startIndex = 1, draggedTop = 23.5f))
        // Dragging down past third row (otherHeights=[48, 60] -> threshold at 48 + 30 = 78).
        assertEquals(1, targetTabIndex(heights, startIndex = 1, draggedTop = 77.5f))
        assertEquals(2, targetTabIndex(heights, startIndex = 1, draggedTop = 78.5f))

        // Short row (index 0, top=0) dragging down past tall row (midpoint=50).
        assertEquals(0, targetTabIndex(heights, startIndex = 0, draggedTop = 0f))
        assertEquals(0, targetTabIndex(heights, startIndex = 0, draggedTop = 49.5f))
        assertEquals(1, targetTabIndex(heights, startIndex = 0, draggedTop = 50.5f))
        assertEquals(2, targetTabIndex(heights, startIndex = 0, draggedTop = 131f))
    }

    @Test
    fun clampTabDragOffsetStaysInsideListAndReachesBothEnds() {
        val heights = listOf(48f, 100f, 60f)
        val total = heights.sum()
        val min = clampTabDragOffset(rawOffsetY = -500f, startTop = 48f, draggedHeight = 100f, totalHeight = total)
        val max = clampTabDragOffset(rawOffsetY = 500f, startTop = 48f, draggedHeight = 100f, totalHeight = total)
        assertEquals(-48f, min, 0.01f)
        assertEquals(60f, max, 0.01f)
        assertEquals(0, targetTabIndex(heights, startIndex = 1, draggedTop = 48f + min))
        assertEquals(2, targetTabIndex(heights, startIndex = 1, draggedTop = 48f + max))
    }

    @Test
    fun nonDraggedRowDisplacementShiftsOnlyRowsBetweenStartAndTarget() {
        // Dragging index 0 (height 50) down to index 2 shifts 1 and 2 up by -50.
        assertEquals(0f, nonDraggedRowDisplacement(0, startIndex = 0, targetIndex = 2, draggedHeight = 50f), 0.01f)
        assertEquals(-50f, nonDraggedRowDisplacement(1, startIndex = 0, targetIndex = 2, draggedHeight = 50f), 0.01f)
        assertEquals(-50f, nonDraggedRowDisplacement(2, startIndex = 0, targetIndex = 2, draggedHeight = 50f), 0.01f)
        assertEquals(0f, nonDraggedRowDisplacement(3, startIndex = 0, targetIndex = 2, draggedHeight = 50f), 0.01f)

        // Dragging index 2 (height 80) up to index 0 shifts 0 and 1 down by +80.
        assertEquals(80f, nonDraggedRowDisplacement(0, startIndex = 2, targetIndex = 0, draggedHeight = 80f), 0.01f)
        assertEquals(80f, nonDraggedRowDisplacement(1, startIndex = 2, targetIndex = 0, draggedHeight = 80f), 0.01f)
        assertEquals(0f, nonDraggedRowDisplacement(2, startIndex = 2, targetIndex = 0, draggedHeight = 80f), 0.01f)
    }

    @Test
    fun hitTestTabRowSkipsTheCloseButton() {
        val tops = listOf(0f, 50f)
        val heights = listOf(50f, 70f)
        val closeRanges = listOf(220f..268f, 220f..268f)

        assertEquals(0, hitTestTabRow(x = 100f, y = 25f, rowTops = tops, rowHeights = heights, closeRanges = closeRanges))
        assertEquals(1, hitTestTabRow(x = 100f, y = 90f, rowTops = tops, rowHeights = heights, closeRanges = closeRanges))
        assertNull(hitTestTabRow(x = 240f, y = 25f, rowTops = tops, rowHeights = heights, closeRanges = closeRanges))
        assertNull(hitTestTabRow(x = 100f, y = 140f, rowTops = tops, rowHeights = heights, closeRanges = closeRanges))
    }

    @Test
    fun autoScrollStepScrollsNearViewportEdgesWithinTabList() {
        // Near bottom edge and tab list has room below -> positive scroll.
        val down =
            tabDragAutoScrollStep(
                visualTop = 700f,
                visualBottom = 790f,
                viewportTop = 0f,
                viewportBottom = 800f,
                edgeZone = 50f,
                maxStep = 10f,
                canScrollUp = true,
                canScrollDown = true,
            )
        assertTrue(down > 0f && down <= 10f)
        // Already at bottom of tab list -> no scroll into drawer footer.
        assertEquals(
            0f,
            tabDragAutoScrollStep(700f, 790f, 0f, 800f, 50f, 10f, canScrollUp = true, canScrollDown = false),
            0.01f,
        )
        // Near top edge and tab list has room above -> negative scroll.
        val up = tabDragAutoScrollStep(10f, 90f, 0f, 800f, 50f, 10f, canScrollUp = true, canScrollDown = true)
        assertTrue(up < 0f && up >= -10f)
        // Middle of viewport -> no scroll.
        assertEquals(
            0f,
            tabDragAutoScrollStep(300f, 380f, 0f, 800f, 50f, 10f, canScrollUp = true, canScrollDown = true),
            0.01f,
        )
    }

    @Test
    fun webBrowserTabsCoexistWithYouTubeTabsAndSurviveRestart() {
        val withWeb =
            tabs(video)
                .opened("https://www.raiplay.it/programmi", webBrowser = true)!!
                .withActiveTitle("RaiPlay")
        assertEquals(2, withWeb.tabs.size)
        assertTrue(withWeb.active!!.webBrowser)
        assertEquals(BrowserTabKind.WEB_BROWSER, browserTabKind(withWeb.active!!))
        assertEquals(withWeb, decodeBrowserTabs(encodeBrowserTabs(withWeb)))
        val afterCrash = initialBrowserTabs(encodeBrowserTabs(withWeb), lastUrl = video, afterCrash = true)
        assertEquals(WEB_BROWSER_HOME_URL, afterCrash.active?.url)
    }

    @Test
    fun aBuildWithoutTheWebBrowserDropsItsTabs() {
        val withWeb = tabs(video).opened("https://example.com/", webBrowser = true)!!
        val kept = decodeBrowserTabs(encodeBrowserTabs(withWeb), webBrowserBuilt = false)!!
        assertEquals(listOf(video), kept.tabs.map { it.url })
        assertEquals(kept.tabs.single(), kept.active)
    }

    @Test
    fun aSharedVideoOpensInAVideoTabWhileAWebsiteTabIsOpen() {
        val website = tabs(search).opened("https://example.com/", webBrowser = true)!!
        val shared = website.readyForVideoPage(video)
        assertEquals(listOf(search, "https://example.com/", video), shared.tabs.map { it.url })
        assertFalse(shared.active!!.webBrowser)
        assertEquals(video, shared.active?.url)
        // A video tab that is already open, and a menu with every tab closed, work as before.
        assertEquals(tabs(search), tabs(search).readyForVideoPage(video))
        assertEquals(video, BrowserTabs().readyForVideoPage(video).active?.url)
    }

    @Test
    fun aSharedVideoUsesTheLastVideoTabWhenNoTabIsFree() {
        val websites = { count: Int, start: BrowserTabs ->
            (1..count).fold(start) { state, site -> state.opened("https://example.com/$site", webBrowser = true)!! }
        }
        val full = websites(MAX_BROWSER_TABS - 1, tabs(search))
        val shared = full.readyForVideoPage(video)
        assertEquals(1L, shared.activeId)
        assertEquals(video, shared.active?.url)
        assertEquals(full.tabs.drop(1), shared.tabs.drop(1))
        val onlyWebsites = websites(MAX_BROWSER_TABS, BrowserTabs()).readyForVideoPage(video)
        assertEquals(MAX_BROWSER_TABS, onlyWebsites.tabs.size)
        assertEquals(video, onlyWebsites.active?.url)
        assertFalse(onlyWebsites.active!!.webBrowser)
    }

    @Test
    fun startPageTabsSurviveRestartAndAreDroppedInPlayBuild() {
        val withStart = tabs(video).opened("", startPage = true)!!
        assertEquals(2, withStart.tabs.size)
        assertTrue(withStart.active!!.startPage)
        assertFalse(withStart.active!!.webBrowser)
        assertEquals(BrowserTabKind.START_PAGE, browserTabKind(withStart.active!!))
        assertEquals(withStart, decodeBrowserTabs(encodeBrowserTabs(withStart), webBrowserBuilt = true))

        val afterCrash = initialBrowserTabs(encodeBrowserTabs(withStart), lastUrl = video, afterCrash = true)
        if (WEB_BROWSER_BUILT) {
            assertTrue(afterCrash.active!!.startPage)
        } else {
            assertEquals(YOUTUBE_HOME_URL, afterCrash.active?.url)
        }

        val playKept = decodeBrowserTabs(encodeBrowserTabs(withStart), webBrowserBuilt = false)!!
        assertEquals(listOf(video), playKept.tabs.map { it.url })
        assertEquals(playKept.tabs.single(), playKept.active)
    }

    @Test
    fun readyForVideoPageReplacesActiveStartPageInPlace() {
        val start = tabs(search).opened("", startPage = true)!!
        val opened = start.readyForVideoPage(video)
        assertEquals(2, opened.tabs.size)
        assertEquals(start.activeId, opened.activeId)
        assertFalse(opened.active!!.startPage)
        assertFalse(opened.active!!.webBrowser)
        assertEquals(video, opened.active?.url)
    }

    @Test
    fun aWebsiteTabMovesToYouTubeWithItsAccountAndNeverTakesAnotherTabsPlace() {
        val web = tabs(search).opened("https://m.youtube.com/", account = 2, webBrowser = true)!!
        val added = web.webTabToVideoPage(video, replace = false)
        assertEquals(3, added.tabs.size)
        assertEquals(BrowserTab(id = added.activeId!!, url = video, account = 2), added.active)
        val replaced = web.webTabToVideoPage(video, replace = true)
        assertEquals(listOf(search, video), replaced.tabs.map { it.url })
        assertEquals(BrowserTab(id = web.activeId!!, url = video, account = 2), replaced.active)

        var full = tabs(search)
        while (full.tabs.size < MAX_BROWSER_TABS - 1) full = full.opened(search)!!
        full = full.opened("https://m.youtube.com/", webBrowser = true)!!
        val moved = full.webTabToVideoPage(video, replace = false)
        assertEquals(full.tabs.dropLast(1), moved.tabs.dropLast(1))
        assertEquals(video, moved.active?.url)
        assertFalse(moved.active!!.webBrowser)
    }

    @Test
    fun storedNewTabDefaultDefaultsToStartPageInGitHubAndYouTubeInPlay() {
        assertEquals(NewTabDefault.START_PAGE, storedNewTabDefault(null, webBrowserBuilt = true))
        assertEquals(NewTabDefault.START_PAGE, storedNewTabDefault("unknown", webBrowserBuilt = true))
        assertEquals(NewTabDefault.YOUTUBE, storedNewTabDefault("youtube", webBrowserBuilt = true))
        assertEquals(NewTabDefault.WEB_BROWSER, storedNewTabDefault("web_browser", webBrowserBuilt = true))
        assertEquals(NewTabDefault.YOUTUBE, storedNewTabDefault("start_page", webBrowserBuilt = false))
        assertEquals(NewTabDefault.YOUTUBE, storedNewTabDefault("web_browser", webBrowserBuilt = false))
    }
}
