package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.playback.WebVideoCommand
import com.kienhoang.dualsubreplay.playback.webVideoCommandScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** While YouTube plays an ad the app leaves it alone, and does what the learner asked once the video is back. */
class AdControllerTest {
    private val video = "abcdefghijk"
    private val scripts = mutableListOf<String>()
    private val replays = mutableListOf<Float>()
    private val controller =
        YouTubeWebController().apply {
            bindScripts { scripts += it }
            bind { replays += it }
        }

    @Test
    fun aLineTappedDuringAnAdPlaysAfterItOnce() {
        controller.onAdShowing(video, true)
        controller.replayFrom(12f)
        controller.replayFrom(42f)
        assertTrue("Nothing pauses or seeks the ad", scripts.isEmpty() && replays.isEmpty())
        controller.onAdShowing(video, true)
        assertTrue(replays.isEmpty())
        controller.onAdShowing(video, false)
        controller.onAdShowing(video, false)
        assertEquals(listOf(42f), replays)
    }

    @Test
    fun aPlayModeNeverSeeksAnAd() {
        controller.onAdShowing(video, true)
        controller.replayFrom(5f, byPlayMode = true)
        controller.seekPaused(5f)
        controller.setSlowReplay(0.5f, 4_000)
        controller.onAdShowing(video, false)
        assertTrue(scripts.isEmpty() && replays.isEmpty())
    }

    @Test
    fun aSpeedPickedDuringAnAdStartsWithTheVideo() {
        controller.onAdShowing(video, true)
        controller.setPlaybackSpeed(1.5f)
        assertTrue(scripts.isEmpty())
        controller.onAdShowing(video, false)
        controller.onAdShowing(video, false)
        assertEquals(listOf(webPlaybackSpeedScript(1.5f)), scripts)
    }

    @Test
    fun anotherVideoForgetsWhatWaitedForTheAd() {
        controller.onAdShowing(video, true)
        controller.replayFrom(42f)
        controller.setPlaybackSpeed(1.5f)
        controller.onAdShowing("zzzzzzzzzzz", false)
        assertTrue(scripts.isEmpty() && replays.isEmpty())
    }

    @Test
    fun withoutAnAdALineTapSeeksAtOnce() {
        controller.onAdShowing(video, false)
        controller.replayFrom(42f)
        assertEquals(listOf(42f), replays)
    }

    @Test
    fun everySeekScriptLooksForAnAdBeforeItMovesTheVideo() {
        val seeks = listOf(webReplayScript(9f), webSeekPausedScript(9f), webVideoCommandScript(WebVideoCommand.SeekTo(9_000)))
        seeks.forEach { script ->
            val guard = script.indexOf("if (adPlays(video)) return false;")
            assertTrue(script, guard >= 0 && guard < script.indexOf("video.currentTime = 9.0;"))
        }
    }
}
