package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePageMomentsTest {
    @Test
    fun onlyYouTubesHomePageCountsAsTheHomePage() {
        assertTrue(isYouTubeHomeUrl("https://m.youtube.com/"))
        assertTrue(isYouTubeHomeUrl("https://www.youtube.com/"))
        assertTrue(isYouTubeHomeUrl("https://youtube.com"))
        assertTrue(isYouTubeHomeUrl("https://m.youtube.com/?app=m"))
        assertFalse(isYouTubeHomeUrl("https://m.youtube.com/watch?v=abc"))
        assertFalse(isYouTubeHomeUrl("https://m.youtube.com/shorts/abc"))
        assertFalse(isYouTubeHomeUrl("https://m.youtube.com/feed/subscriptions"))
        assertFalse(isYouTubeHomeUrl("https://m.youtube.com/results?search_query=cats"))
        assertFalse(isYouTubeHomeUrl("http://m.youtube.com/"))
        assertFalse(isYouTubeHomeUrl("https://m.youtube.com.example.com/"))
        assertFalse(isYouTubeHomeUrl("https://www.bilibili.com/"))
        assertFalse(isYouTubeHomeUrl(null))
        assertFalse(isYouTubeHomeUrl("not a url"))
    }

    @Test
    fun aStartPageTabIsNotTheYouTubeHomePage() {
        val home = DualSubUiState(browserUrl = YOUTUBE_HOME_URL, browserTabs = BrowserTabs().opened(YOUTUBE_HOME_URL)!!)
        assertTrue(home.onYouTubeHome())
        assertFalse(home.copy(browserTabs = home.browserTabs.opened("", startPage = true)!!).onYouTubeHome())
    }

    @Test
    fun aCardWaitsForTheHomePageThenStaysWhateverPageOpens() {
        // Nothing to show, or not on the home page yet: it waits.
        assertFalse(homeCardShows(ready = false, onHome = true, shownOnHome = false, putAway = false))
        assertFalse(homeCardShows(ready = true, onHome = false, shownOnHome = false, putAway = false))
        // On the home page it shows, and once shown a page change does not take it away.
        assertTrue(homeCardShows(ready = true, onHome = true, shownOnHome = false, putAway = false))
        assertTrue(homeCardShows(ready = true, onHome = false, shownOnHome = true, putAway = false))
        // Put away after its time, it stays away even on the home page.
        assertFalse(homeCardShows(ready = true, onHome = true, shownOnHome = false, putAway = true))
    }
}
