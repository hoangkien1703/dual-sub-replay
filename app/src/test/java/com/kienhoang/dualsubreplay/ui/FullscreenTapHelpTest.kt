package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenTapHelpTest {
    @Test
    fun onlyTheGitHubBuildSteadiesTaps() {
        assertTrue(steadiesFullscreenTaps(playStore = false))
        assertFalse(steadiesFullscreenTaps(playStore = true))
    }

    @Test
    fun theScriptRunsOnceOnYouTubeAndNeverStopsOrMakesATap() {
        assertTrue(WEB_FULLSCREEN_TAP_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_FULLSCREEN_TAP_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue(WEB_FULLSCREEN_TAP_SCRIPT.contains("if (window.__dualSubFullscreenTap) return true;"))
        assertTrue(WEB_FULLSCREEN_TAP_SCRIPT.contains("{ capture: true, passive: true }"))
        listOf("preventDefault", "'click'", "'touchend'", "dispatchEvent", ".click(", "classList.add", "style.").forEach {
            assertFalse(it, WEB_FULLSCREEN_TAP_SCRIPT.contains(it))
        }
    }
}
