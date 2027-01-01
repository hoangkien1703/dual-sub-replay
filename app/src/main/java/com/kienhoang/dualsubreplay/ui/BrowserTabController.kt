package com.kienhoang.dualsubreplay.ui

import android.os.SystemClock
import com.kienhoang.dualsubreplay.data.YouTubeUrlParser
import com.kienhoang.dualsubreplay.playback.VideoPositionStore
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private const val LEFT_TAB_REPORT_MS = 5_000L

/**
 * A tab's video opens where the app last saw it, not at an old `t=` in the tab's address
 * (YouTube keeps a link's start time in the address, so it stays there after the video moved on).
 */
internal fun urlAtSavedPosition(
    url: String,
    videoPositions: VideoPositionStore,
): String {
    val videoId = YouTubeUrlParser.extractVideoId(url) ?: return url
    val saved = videoPositions.positionOf(videoId) ?: return url
    return watchUrlAt(url, saved)
}

/**
 * Manages the menu's video tabs, saved resume timestamps, and navigation guard around tab switches
 * for [AppViewModel].
 */
internal class BrowserTabController(
    private val tabStore: BrowserTabStore,
    private val settings: AppSettingsStore,
    private val videoPositions: VideoPositionStore,
    private val state: MutableStateFlow<DualSubUiState>,
    private val onOpenVideo: (String) -> Unit,
    private val onClearVideo: () -> Unit,
    private val onTabsChanged: (BrowserTabs) -> Unit = {},
) {
    private var leftTabUrl: String? = null
    private var leftTabUrlUntil = 0L

    fun onPageChanged(url: String) {
        val activeTab = state.value.browserTabs.active
        if (activeTab?.startPage == true) return
        if (activeTab?.webBrowser == true) {
            onWebBrowserPageChanged(url)
            return
        }
        if (!isVideoSiteUrl(url)) return
        if (activeTab == null) return
        if (isLeftTabReport(url)) return
        changeTabs { it.withActiveUrl(url) }
        if (url != state.value.browserUrl) {
            settings.saveLastBrowserUrl(url)
            state.update { it.copy(browserUrl = url) }
        }
        val videoId = browseVideoSelection(url)?.videoId
        if (videoId == null) {
            onClearVideo()
        } else {
            onOpenVideo(videoId)
        }
    }

    /** The page's title, shown as the open tab's name in the menu. */
    fun onPageTitle(
        url: String,
        title: String?,
    ) {
        val activeTab = state.value.browserTabs.active
        if (activeTab?.startPage == true) return
        if (isLeftTabReport(url)) return
        val name = browserTabTitle(title)
        changeTabs { it.withActiveTitle(name) }
    }

    /** Menu → Tabs → + New tab: YouTube's home page in a new tab, signed in with [account]. */
    fun openNewTab(account: Int = MAIN_TAB_ACCOUNT): Boolean = openNewTabAt(YOUTUBE_HOME_URL, account)

    /** Opens a Start page tab (GitHub build only), or falls back to a YouTube tab when unavailable. */
    fun openStartPageTab(account: Int = MAIN_TAB_ACCOUNT): Boolean {
        if (!WEB_BROWSER_BUILT) return openNewTab(account)
        val normalized = normalizeTabAccount(account)
        val active = state.value.browserTabs.active
        if (active?.startPage == true && active.account == normalized) return true
        val opened = rememberActiveTabPosition().opened("", normalized, startPage = true) ?: return false
        changeTabs { opened }
        showActiveTab()
        return true
    }

    /** Replaces the open Start page tab with a YouTube/video tab, or opens a new one when no Start page is active. */
    fun openFromStartPageYouTube(url: String = YOUTUBE_HOME_URL): Boolean {
        if (!isVideoSiteUrl(url)) return false
        rememberLinkStart(url)
        val active = state.value.browserTabs.active
        if (active?.startPage == true) {
            changeTabs { it.withActive { tab -> BrowserTab(tab.id, url, account = tab.account) } }
            showActiveTab()
            return true
        }
        return openNewTabAt(url)
    }

    /** Replaces the open Start page tab with a web browser tab, or opens a new one when no Start page is active. */
    fun openFromStartPageWeb(url: String = WEB_BROWSER_HOME_URL): Boolean {
        if (!WEB_BROWSER_BUILT) return false
        val target = url.takeIf(::isWebBrowserUrl) ?: WEB_BROWSER_HOME_URL
        val active = state.value.browserTabs.active
        if (active?.startPage == true) {
            changeTabs { it.withActive { tab -> BrowserTab(tab.id, target, account = tab.account, webBrowser = true) } }
            showActiveTab()
            return true
        }
        return openWebBrowserTab(target)
    }

    /**
     * Switches a YouTube page opened inside Browse the web into main YouTube, preserving [positionMs]
     * when past 5 s. Replaces the web tab in-place when [closeCurrentWebTab] is true (no back history).
     */
    fun openFromWebBrowserInYouTube(
        url: String,
        positionMs: Long = 0L,
        closeCurrentWebTab: Boolean = false,
    ): Boolean {
        if (!isVideoSiteUrl(url)) return false
        val videoId = YouTubeUrlParser.extractVideoId(url)
        if (videoId != null && positionMs >= 5_000L) {
            videoPositions.remember(videoId, positionMs, System.currentTimeMillis())
        } else {
            rememberLinkStart(url)
        }
        changeTabs { it.webTabToVideoPage(url, closeCurrentWebTab) }
        showActiveTab()
        return true
    }

    /** A start time in the link itself wins over where the video was left. */
    private fun rememberLinkStart(url: String) {
        val videoId = YouTubeUrlParser.extractVideoId(url) ?: return
        val seconds = YouTubeUrlParser.extractStartSeconds(url) ?: return
        videoPositions.remember(videoId, seconds * 1_000L, System.currentTimeMillis())
    }

    /** A new tab at [url] (New tab → Bilibili, or a Beta site's first opening), opened at once. */
    fun openNewTabAt(
        url: String,
        account: Int = MAIN_TAB_ACCOUNT,
    ): Boolean {
        if (url == WEB_BROWSER_HOME_URL) return openWebBrowserTab(url, account)
        if (!isVideoSiteUrl(url)) return false
        val opened = rememberActiveTabPosition().opened(url, account) ?: return false
        changeTabs { opened }
        showActiveTab()
        return true
    }

    /** Explore (beta) → Browse any website: opens a general-purpose WebView tab alongside YouTube tabs. */
    fun openWebBrowserTab(
        url: String = WEB_BROWSER_HOME_URL,
        account: Int = MAIN_TAB_ACCOUNT,
    ): Boolean {
        if (!WEB_BROWSER_BUILT) return false
        val target = url.takeIf(::isWebBrowserUrl) ?: WEB_BROWSER_HOME_URL
        val opened = rememberActiveTabPosition().opened(target, account, webBrowser = true) ?: return false
        changeTabs { opened }
        showActiveTab()
        return true
    }

    fun onWebBrowserPageChanged(url: String) {
        if (!isWebBrowserUrl(url)) return
        val active = state.value.browserTabs.active ?: return
        if (!active.webBrowser) return
        if (isLeftTabReport(url)) return
        changeTabs { it.withActiveUrl(url) }
        if (url != state.value.browserUrl) {
            state.update { it.copy(browserUrl = url) }
        }
    }

    /** Long-press a video → Open in new tab: the tab waits in the menu; the open page stays. */
    fun openInNewTab(url: String): Boolean {
        if (!isVideoSiteUrl(url)) return false
        val current = state.value.browserTabs
        val opened = current.opened(url, current.active?.account ?: MAIN_TAB_ACCOUNT, activate = false) ?: return false
        changeTabs { opened }
        return true
    }

    fun switchTab(id: Long) {
        if (id == state.value.browserTabs.activeId) return
        changeTabs { rememberActiveTabPosition().switchedTo(id) }
        showActiveTab()
    }

    fun closeTab(id: Long) {
        val wasActive = id == state.value.browserTabs.activeId
        changeTabs { it.closed(id) }
        if (wasActive) showActiveTab()
    }

    /** Reorders open tabs in the menu without switching or reloading the active page. */
    fun moveTab(
        fromIndex: Int,
        toIndex: Int,
    ) {
        changeTabs { it.moved(fromIndex, toIndex) }
    }

    /**
     * Opens [url] (a shared link, the assistant, a saved word's video) in the active tab and bumps the
     * navigation id. It gets another tab when all were closed or the active one is a website's.
     */
    fun navigateToUrl(url: String) {
        changeTabs { it.readyForVideoPage(url) }
        settings.saveLastBrowserUrl(url)
        state.update { it.copy(browserUrl = url, browserNavigationRequestId = it.browserNavigationRequestId + 1) }
    }

    /** Just after a tab switch the page may still report the tab it is leaving. */
    private fun isLeftTabReport(url: String): Boolean = url == leftTabUrl && SystemClock.elapsedRealtime() < leftTabUrlUntil

    private fun changeTabs(change: (BrowserTabs) -> BrowserTabs) {
        val before = tabStore.value
        tabStore.update(change)
        val after = tabStore.value
        if (state.value.browserTabs != after) state.update { it.copy(browserTabs = after) }
        if (activeWebTabIconKeys(after) != activeWebTabIconKeys(before)) onTabsChanged(after)
    }

    /** The open tab's video starts where it was left when the tab is opened again. */
    private fun rememberActiveTabPosition(): BrowserTabs {
        val tabs = state.value.browserTabs
        val active = tabs.active ?: return tabs
        val playback = WebVideoBridge.playback.value
        val videoId = YouTubeUrlParser.extractVideoId(active.url)
        if (playback == null || videoId == null || playback.videoId != videoId) return tabs
        if (!playback.ad) videoPositions.remember(videoId, playback.positionMs, System.currentTimeMillis())
        return tabs.withActiveUrl(watchUrlAt(active.url, playback.positionMs))
    }

    /** Loads the open tab in the YouTube page, or, with every tab closed, stops the video's subtitles. */
    private fun showActiveTab() {
        val tab = state.value.browserTabs.active
        if (tab == null || tab.startPage) {
            onClearVideo()
            return
        }
        leftTabUrl = state.value.browserUrl.takeIf { it != tab.url }
        leftTabUrlUntil = SystemClock.elapsedRealtime() + LEFT_TAB_REPORT_MS
        if (tab.webBrowser) {
            onClearVideo()
            state.update { it.copy(browserUrl = tab.url, browserNavigationRequestId = it.browserNavigationRequestId + 1) }
            return
        }
        settings.saveLastBrowserUrl(tab.url)
        val url = urlAtSavedPosition(tab.url, videoPositions)
        state.update { it.copy(browserUrl = url, browserNavigationRequestId = it.browserNavigationRequestId + 1) }
        val videoId = browseVideoSelection(tab.url)?.videoId
        if (videoId == null) onClearVideo() else onOpenVideo(videoId)
    }
}
