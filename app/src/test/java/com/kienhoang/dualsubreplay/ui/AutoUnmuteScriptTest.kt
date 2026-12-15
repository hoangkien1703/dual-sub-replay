package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoUnmuteScriptTest {
    @Test
    fun pressesOnlyYouTubesOwnUnmuteBannerOnScreenWithoutAnAd() {
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue("Installed once per page", WEB_AUTO_UNMUTE_SCRIPT.contains("if (window.__dualSubAutoUnmute) return true;"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("document.querySelectorAll('.ytp-unmute, .ytm-unmute-button')"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("if (button) button.click();"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("if (!id || document.visibilityState !== 'visible') return;"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("root.classList.contains('ad-showing')"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("if (Date.now() - state.since > $AUTO_UNMUTE_WINDOW_MS) return;"))
        // A video that could not start off screen starts once; one the person paused (state 2) stays paused.
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("root.getPlayerState() === -1"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("state.started = id;"))
        // Only YouTube's button: setting the element's muted flag leaves YouTube's banner and state behind.
        assertFalse(WEB_AUTO_UNMUTE_SCRIPT.contains("muted = false"))
        assertFalse(WEB_AUTO_UNMUTE_SCRIPT.contains("volume"))
    }

    @Test
    fun stopsPollingWhenIdleAndRestartsOnNavigationOrVisibility() {
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("window.clearInterval(state.timer)"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("state.kick = start;"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("yt-navigate-finish"))
        assertTrue(WEB_AUTO_UNMUTE_SCRIPT.contains("visibilitychange"))
    }
}
