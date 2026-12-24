package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAppLinkTest {
    private val intentLink =
        "intent://m.youtube.com/watch?v=dQw4w9WgXcQ#Intent;scheme=vnd.youtube;" +
            "package=com.google.android.youtube;S.browser_fallback_url=https%3A%2F%2Fexample.com;end"

    @Test
    fun onlyTheGitHubBuildHidesTheButton() {
        assertTrue(hidesOpenAppButton(playStore = false))
        assertFalse(hidesOpenAppButton(playStore = true))
    }

    @Test
    fun aTapOnTheButtonOpensTheYouTubeAppInThePlayBuildOnly() {
        listOf(intentLink, "vnd.youtube:dQw4w9WgXcQ", "vnd.youtube://home").forEach { link ->
            assertTrue(link, opensYouTubeApp(link, hasGesture = true, playStore = true))
            assertFalse("No tap: $link", opensYouTubeApp(link, hasGesture = false, playStore = true))
            assertFalse("GitHub build: $link", opensYouTubeApp(link, hasGesture = true, playStore = false))
        }
    }

    @Test
    fun linksToOtherAppsAndPlainPagesAreNotForTheYouTubeApp() {
        listOf(
            "intent://example.com#Intent;package=com.example.app;end",
            "intent://example.com#Intent;package=com.google.android.youtube.fake;end",
            "intent://example.com/?q=package=com.google.android.youtube#Intent;package=com.example.app;end",
            "intent://example.com",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            "market://details?id=com.google.android.youtube",
            "",
        ).forEach { assertFalse(it, isYouTubeAppLink(it)) }
    }

    @Test
    fun theTargetIsTheOpenVideoOrHomeAndNeverThePagesOwnIntent() {
        assertEquals(
            browseVideoSelection("https://m.youtube.com/watch?v=dQw4w9WgXcQ")?.canonicalUrl,
            youTubeAppTarget("https://m.youtube.com/watch?v=dQw4w9WgXcQ&list=abc"),
        )
        listOf(null, "", "https://m.youtube.com/", "https://example.com/watch?v=dQw4w9WgXcQ", intentLink).forEach {
            assertEquals(it, YOUTUBE_HOME_URL, youTubeAppTarget(it))
        }
    }
}
