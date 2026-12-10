package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyWebScriptsTest {
    private val scripts =
        listOf(
            webSeekPausedScript(3.5f),
            webGapSpeedScript(2f, 1_500),
            webGapSpeedScript(null, 0),
            webBlurBoxScript(true),
            webBlurBoxScript(false),
        )

    @Test
    fun studyScriptsRunOnlyOnYouTubeAndTouchOnlyThePageVideoOrTheirBox() {
        scripts.forEach { script ->
            assertTrue(script.contains("window.location.protocol !== 'https:'"))
            assertTrue(script.contains("host.endsWith('.youtube.com')"))
            assertFalse(script.contains("fetch("))
            assertFalse(script.contains("setPlaybackRate"))
        }
        // Only a drag of the blur box may hold back the page's scrolling (see the next tests).
        scripts.take(3).forEach { assertFalse(it.contains("preventDefault")) }
        assertTrue(webSeekPausedScript(Float.NaN).contains("video.currentTime = 0.0;"))
        assertTrue(webSeekPausedScript(-2f).contains("video.currentTime = 0.0;"))
    }

    @Test
    fun skipSilenceKeepsTheUsersSpeedAndBringsItBackByItself() {
        val fast = webGapSpeedScript(9f, 10_000_000)
        assertTrue("At most 4x", fast.contains("const rate = 4.0;"))
        assertTrue("The page's own restore waits at most 10 minutes", fast.contains("setTimeout(restore, 600000)"))
        assertTrue(fast.contains("if (typeof video.__dualSubGapRate !== 'number') video.__dualSubGapRate = video.playbackRate;"))
        val restore = webGapSpeedScript(null, 0)
        assertTrue(restore.contains("const rate = null;"))
        // A speed the user picked meanwhile stays.
        assertTrue(restore.contains("if (video.playbackRate === video.__dualSubGapFast) video.playbackRate = video.__dualSubGapRate;"))
    }

    @Test
    fun theBlurBoxKeepsItsTouchesAndRemembersItsPlace() {
        val box = webBlurBoxScript(true)
        assertTrue(box.contains("document.getElementById('movie_player')"))
        assertTrue(box.contains("backdrop-filter:blur(14px)"))
        assertTrue(box.contains("event.stopPropagation()"))
        assertTrue(box.contains("touch-action:none"))
        assertTrue(box.contains("window.localStorage.setItem(key, JSON.stringify(place))"))
        assertTrue(webBlurBoxScript(false).contains("if (!false) {"))
        assertTrue(box.contains("if (!true) {"))
    }

    @Test
    fun theBlurBoxTakesItsDragsBeforeYouTubesControlsLayer() {
        // jhonecard, Discussion #81, 2026-12-10: m.youtube.com's controls layer covered the box, so it never moved.
        val box = webBlurBoxScript(true)
        assertTrue(box.contains("window.addEventListener('touchstart', start, options);"))
        assertTrue(box.contains("const options = { capture: true, passive: false };"))
        assertTrue(box.contains("event.stopImmediatePropagation();"))
        // The page's scrolling is held back only while the box is being dragged.
        assertEquals(1, Regex("preventDefault").findAll(box).count())
        val prevent = box.indexOf("preventDefault")
        assertTrue(prevent > box.indexOf("const move = function(event) {\n"))
        assertTrue(prevent < box.indexOf("const finish = function(event) {"))
        assertTrue(box.indexOf("if (!drag) return;", box.indexOf("const move = function")) < prevent)
        // Installed once per page, finding the current box by its id.
        assertTrue(box.contains("if (window.__dualSubBlurBoxDragV1) return true;"))
        assertTrue(box.contains("const current = document.getElementById('$BLUR_BOX_ELEMENT_ID');"))
    }

    @Test
    fun thePlayModesPauseAndSpeedReachBilibiliToo() {
        listOf(webSeekPausedScript(3.5f), webGapSpeedScript(2f, 1_500), webGapSpeedScript(null, 0)).forEach { script ->
            assertTrue(script.contains("host === 'bilibili.com' || host.endsWith('.bilibili.com')"))
            assertTrue(script.contains("host === 'bilibili.tv' || host.endsWith('.bilibili.tv')"))
        }
        // The blur box sits over YouTube's own caption area only.
        assertFalse(webBlurBoxScript(true).contains("bilibili"))
    }
}
