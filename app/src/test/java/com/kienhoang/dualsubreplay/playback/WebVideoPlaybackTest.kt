package com.kienhoang.dualsubreplay.playback

import android.support.v4.media.session.PlaybackStateCompat
import com.kienhoang.dualsubreplay.data.VideoSite
import com.kienhoang.dualsubreplay.ui.BetaSites
import com.kienhoang.dualsubreplay.ui.isPlayableVideoPage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebVideoPlaybackTest {
    private val playing =
        WebVideoPlayback(
            videoId = "dQw4w9WgXcQ",
            title = "Video",
            paused = false,
            positionMs = 10_000,
            durationMs = 60_000,
            playbackRate = 1f,
        )
    private val paused = playing.copy(paused = true)

    private fun scriptResult(json: JSONObject): String = JSONObject.quote(json.toString())

    @Test
    fun parsesTheWatchPageVideo() {
        val raw =
            scriptResult(
                JSONObject()
                    .put("url", "https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=3")
                    .put("title", "(3) Learn Japanese - YouTube")
                    .put("paused", false)
                    .put("currentSecond", 12.5)
                    .put("durationSecond", 300.0)
                    .put("playbackRate", 1.5)
                    .put("pageId", 1_766_590_000_123L),
            )

        assertEquals(
            WebVideoPlayback("dQw4w9WgXcQ", "Learn Japanese", false, 12_500, 300_000, 1.5f, pageId = 1_766_590_000_123L),
            parseWebVideoPlayback(raw),
        )
    }

    @Test
    fun readsTheChannelNameForTheNotification() {
        val raw =
            scriptResult(
                JSONObject()
                    .put("url", "https://m.youtube.com/watch?v=dQw4w9WgXcQ")
                    .put("title", "Learn Japanese - YouTube")
                    .put("channel", "  Japanese\n  with Kien "),
            )

        assertEquals("Japanese with Kien", parseWebVideoPlayback(raw)!!.channel)
        val noChannel = scriptResult(JSONObject().put("url", "https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("", parseWebVideoPlayback(noChannel)!!.channel)
        // The page's media session names the channel only while it describes the open video.
        assertTrue(WEB_VIDEO_STATE_SCRIPT.contains("document.title.indexOf(meta.title) !== -1) return meta.artist;"))
    }

    @Test
    fun readsWhetherYouTubeFilesTheVideoUnderMusic() {
        val url = "https://m.youtube.com/watch?v=dQw4w9WgXcQ"
        assertTrue(parseWebVideoPlayback(scriptResult(JSONObject().put("url", url).put("music", true)))!!.music)
        assertFalse(parseWebVideoPlayback(scriptResult(JSONObject().put("url", url)))!!.music)
        // Only the player's details of the open video count.
        assertTrue(WEB_VIDEO_STATE_SCRIPT.contains("item.videoDetails.videoId === pageVideo"))
        assertTrue(WEB_VIDEO_STATE_SCRIPT.contains("micro.category === 'Music'"))
    }

    @Test
    fun ignoresPagesWithoutAVideoAndOtherSites() {
        assertNull(parseWebVideoPlayback("null"))
        assertNull(parseWebVideoPlayback(null))
        assertNull(parseWebVideoPlayback("not json"))
        assertNull(parseWebVideoPlayback(scriptResult(JSONObject().put("url", "https://m.youtube.com/results?q=a"))))
        assertNull(parseWebVideoPlayback(scriptResult(JSONObject().put("url", "https://example.com/watch?v=dQw4w9WgXcQ"))))
    }

    @Test
    fun liveVideosHaveNoDurationAndNoSeek() {
        val raw =
            scriptResult(
                JSONObject()
                    .put("url", "https://m.youtube.com/watch?v=dQw4w9WgXcQ")
                    .put("paused", true)
                    .put("currentSecond", 4.0)
                    .put("durationSecond", JSONObject.NULL),
            )
        val live = parseWebVideoPlayback(raw)!!

        assertNull(live.durationMs)
        assertEquals(0L, sessionActions(live) and PlaybackStateCompat.ACTION_SEEK_TO)
    }

    @Test
    fun titleDropsYouTubeSuffixAndUnreadCount() {
        assertEquals("Learn Japanese", cleanVideoTitle("Learn Japanese - YouTube"))
        assertEquals("Learn Japanese", cleanVideoTitle("(12) Learn  Japanese - YouTube"))
        assertEquals("(Live) News", cleanVideoTitle("(Live) News - YouTube"))
        assertEquals("", cleanVideoTitle("YouTube"))
        assertEquals("", cleanVideoTitle(null))
    }

    @Test
    fun sessionStateAndActionsFollowThePageVideo() {
        assertEquals(PlaybackStateCompat.STATE_NONE, sessionPlaybackState(null))
        assertEquals(PlaybackStateCompat.STATE_PLAYING, sessionPlaybackState(playing))
        assertEquals(PlaybackStateCompat.STATE_PAUSED, sessionPlaybackState(paused))
        assertEquals(0L, sessionActions(null))

        val playingActions = sessionActions(playing)
        assertTrue(playingActions and PlaybackStateCompat.ACTION_PAUSE != 0L)
        assertTrue(playingActions and PlaybackStateCompat.ACTION_PLAY_PAUSE != 0L)
        assertTrue(playingActions and PlaybackStateCompat.ACTION_SEEK_TO != 0L)
        // The page may have changed since the last look: a press of either must still arrive.
        assertEquals(playingActions, sessionActions(paused))
        assertTrue(playingActions and PlaybackStateCompat.ACTION_PLAY != 0L)
    }

    @Test
    fun foregroundWhilePlayingAndTenMinutesAfterPausing() {
        assertFalse(shouldStayInForeground(null, null, 0))
        assertTrue(shouldStayInForeground(playing, null, 0))
        assertTrue(shouldStayInForeground(paused, 1_000, 1_000 + PAUSED_FOREGROUND_GRACE_MS - 1))
        assertFalse(shouldStayInForeground(paused, 1_000, 1_000 + PAUSED_FOREGROUND_GRACE_MS))
    }

    @Test
    fun anAdsLengthIsNotTheVideosLength() {
        assertEquals(60_000L, playing.videoLengthMs)
        assertNull(playing.copy(durationMs = 15_000, ad = true).videoLengthMs)
        assertNull(playing.copy(durationMs = null).videoLengthMs)
    }

    @Test
    fun appPausesOnlyVideosThatAreNotPlaying() {
        assertTrue(playing.isPlaying())
        assertFalse(paused.isPlaying())
        assertFalse((null as WebVideoPlayback?).isPlaying())
    }

    @Test
    fun sessionUpdatesOnlyWhenStateChangesOrPositionDrifts() {
        assertTrue(sessionNeedsUpdate(null, 0, playing, 0))
        // One second later, one second further: the session already extrapolates this.
        assertFalse(sessionNeedsUpdate(playing, 0, playing.copy(positionMs = 11_000), 1_000))
        assertFalse(sessionNeedsUpdate(paused, 0, paused, 5_000))
        assertTrue(sessionNeedsUpdate(playing, 0, playing.copy(positionMs = 40_000), 1_000))
        assertTrue(sessionNeedsUpdate(playing, 0, paused.copy(positionMs = 11_000), 1_000))
        assertTrue(sessionNeedsUpdate(playing, 0, playing.copy(title = "Next", positionMs = 11_000), 1_000))
        assertTrue(sessionNeedsUpdate(playing, 0, playing.copy(channel = "Channel", positionMs = 11_000), 1_000))
    }

    @Test
    fun everyScriptChecksTheVideoSiteOrigin() {
        val scripts =
            listOf(
                WEB_VIDEO_STATE_SCRIPT,
                webVideoCommandScript(WebVideoCommand.Play),
                webVideoCommandScript(WebVideoCommand.Pause),
                webVideoCommandScript(WebVideoCommand.Toggle),
                webVideoCommandScript(WebVideoCommand.SeekTo(5_000)),
                WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT,
            )
        scripts.forEach { script ->
            assertTrue(script.contains("window.location.protocol !== 'https:'"))
            assertTrue(script.contains("host === 'youtube.com' || host.endsWith('.youtube.com')"))
        }
        assertTrue(webVideoCommandScript(WebVideoCommand.SeekTo(5_000)).contains("video.currentTime = 5.0;"))
        assertTrue(webVideoCommandScript(WebVideoCommand.SeekTo(-1)).contains("video.currentTime = 0.0;"))
    }

    @Test
    fun theToggleButtonLetsThePageDecide() {
        val sent = mutableListOf<WebVideoCommand>()
        val token = WebVideoBridge.bindCommands { sent += it }
        try {
            WebVideoBridge.toggle()
            assertEquals("No video, nothing to press", emptyList<WebVideoCommand>(), sent)
            WebVideoBridge.publish(playing)
            WebVideoBridge.toggle()
            WebVideoBridge.publish(null, sessionPlayback = paused)
            WebVideoBridge.toggle()
            assertEquals("Also between two videos", listOf(WebVideoCommand.Toggle, WebVideoCommand.Toggle), sent)
        } finally {
            WebVideoBridge.unbindCommands(token)
        }
        assertNull(WebVideoBridge.playback.value)
        assertEquals(WebVideoAnswer(wasPaused = true, isPaused = false), webVideoAnswer("\"true,false\""))
        assertEquals(WebVideoCommand.Play, webVideoAnswer("\"true,false\"")?.toggledTo)
        assertEquals(WebVideoCommand.Pause, webVideoAnswer("\"false,true\"")?.toggledTo)
        listOf(null, "null", "true", "false").forEach { assertNull("A seek, or a page without a video", webVideoAnswer(it)) }
    }

    @Test
    fun aMomentWithoutAnAnswerKeepsTheMediaSession() {
        val gap = PlaybackGap()
        assertNull(gap.shown(null, 0))
        assertEquals(paused, gap.shown(paused, 1_000))
        assertEquals("The next video is loading", paused, gap.shown(null, 6_000))
        val next = playing.copy(videoId = "abcdefghijk")
        assertEquals(next, gap.shown(next, 11_000))
        assertEquals(next, gap.shown(null, 11_000 + PLAYBACK_GAP_MS))
        assertNull(gap.shown(null, 11_001 + PLAYBACK_GAP_MS))
        gap.shown(playing, 60_000)
        gap.leftVideoPage()
        assertNull("Back on the home page the session ends at once", gap.shown(null, 60_500))
    }

    @Test
    fun aPressThatDidNothingLeavesALine() {
        val started = WebVideoAnswer(wasPaused = true, isPaused = false)
        val stopped = WebVideoAnswer(wasPaused = false, isPaused = true)
        val stayedPaused = WebVideoAnswer(wasPaused = true, isPaused = true)
        val stayedPlaying = WebVideoAnswer(wasPaused = false, isPaused = false)
        val play = EarphonePress(WebVideoCommand.Play)
        val pause = EarphonePress(WebVideoCommand.Pause)
        val oneButton = EarphonePress(WebVideoCommand.Toggle)
        assertNull(earphoneProblem(pause, stopped, paused))
        assertNull(earphoneProblem(play, started, playing))
        assertNull(earphoneProblem(oneButton, stopped, paused))
        // The learner had just paused on screen: the app still thought it played, the page knew better.
        assertNull(earphoneProblem(oneButton, started, playing))
        assertNull(earphoneProblem(EarphonePress(WebVideoCommand.SeekTo(0)), started, playing))
        listOf(
            earphoneProblem(play, stayedPaused, paused) to "play while paused: still paused",
            earphoneProblem(pause, stayedPlaying, playing) to "pause while playing: still playing",
            earphoneProblem(oneButton, stayedPaused, paused) to "one button while paused: still paused",
            earphoneProblem(pause, stayedPaused, paused) to "pause while paused: already paused",
            earphoneProblem(play, stayedPlaying, playing) to "play while playing: already playing",
            earphoneProblem(oneButton, started, paused) to "one button while paused: worked, then paused again",
            earphoneProblem(play, null, playing) to "play: no answer",
        ).forEach { (line, expected) -> assertEquals("$expected, sound closed", line) }
        // Bluetooth earphones that were still told "playing" send Pause to continue: no line when it does.
        val continues = EarphonePress(WebVideoCommand.Pause, WebVideoCommand.Toggle, sinceLastMs = 2_340, soundOpen = true)
        assertNull(earphoneProblem(continues, stopped, paused))
        assertNull(earphoneProblem(continues, started, playing))
        assertEquals(
            "pause while paused: still paused, 2.3 s after the last press, sound open",
            earphoneProblem(continues, stayedPaused, paused),
        )

        val lines = mutableListOf<String>()
        val log = EarphonePressLog { lines += it }
        repeat(9) { log.onChecked(play, stayedPaused, paused) }
        assertEquals(5, lines.size)
    }

    @Test
    fun soundCountsAsOpenForAMomentAfterItsOutputCloses() {
        var now = 0L
        val sound = SoundOutput { now }
        assertFalse(sound.isOpen())
        sound.onOutputs(0)
        assertFalse("Nothing played yet", sound.isOpen())
        sound.onOutputs(1)
        now = 60_000
        assertTrue(sound.isOpen())
        sound.onOutputs(0)
        now += SOUND_CLOSING_MS - 1
        sound.onOutputs(0)
        assertTrue("The earphones' stream closes later", sound.isOpen())
        now += 1
        assertFalse(sound.isOpen())
    }

    @Test
    fun pageIsAlwaysToldItIsVisibleOnYouTubeAndBilibiliOnly() {
        val script = WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT
        assertTrue(script.contains("visible('hidden', false);"))
        assertTrue(script.contains("visible('visibilityState', 'visible');"))
        assertTrue(script.contains("window.addEventListener(type, swallow, true);"))
        assertTrue(script.contains("'visibilitychange', 'webkitvisibilitychange'"))
        assertTrue(script.contains("host === 'bilibili.com' || host.endsWith('.bilibili.com')"))
        assertTrue(script.contains("host === 'bilibili.tv' || host.endsWith('.bilibili.tv')"))
        assertEquals(
            setOf(
                "https://youtube.com",
                "https://*.youtube.com",
                "https://bilibili.com",
                "https://*.bilibili.com",
                "https://bilibili.tv",
                "https://*.bilibili.tv",
            ),
            VIDEO_SITE_DOCUMENT_START_ORIGINS,
        )
    }

    @Test
    fun readsABilibiliVideoOnlyWhileItsBetaSiteIsOn() {
        val raw =
            scriptResult(
                JSONObject()
                    .put("url", "https://m.bilibili.com/video/BV1GJ411x7h7")
                    .put("title", "学中文_哔哩哔哩_bilibili")
                    .put("paused", false)
                    .put("currentSecond", 3.0),
            )
        try {
            BetaSites.set(emptySet())
            assertNull(parseWebVideoPlayback(raw))
            BetaSites.set(setOf(VideoSite.BILIBILI))
            val playback = parseWebVideoPlayback(raw)!!
            assertEquals("bili-BV1GJ411x7h7", playback.videoId)
            assertEquals("学中文", playback.title)
            assertFalse(playback.paused)
        } finally {
            BetaSites.set(emptySet())
        }
    }

    @Test
    fun aBilibiliWatchPageGetsBackgroundPlayOnlyWhileItsBetaSiteIsOn() {
        val url = "https://m.bilibili.com/video/BV1GJ411x7h7"
        try {
            BetaSites.set(emptySet())
            assertFalse(isPlayableVideoPage(url))
            BetaSites.set(setOf(VideoSite.BILIBILI))
            assertTrue(isPlayableVideoPage(url))
            assertTrue(isPlayableVideoPage("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
            assertFalse(isPlayableVideoPage("https://m.youtube.com/"))
            assertFalse(isPlayableVideoPage("https://example.com/video/BV1GJ411x7h7"))
        } finally {
            BetaSites.set(emptySet())
        }
    }

    @Test
    fun readsWhetherAnAdShows() {
        val raw =
            scriptResult(
                JSONObject()
                    .put("url", "https://m.youtube.com/watch?v=dQw4w9WgXcQ")
                    .put("title", "Video - YouTube")
                    .put("paused", true)
                    .put("ad", true),
            )
        assertTrue(parseWebVideoPlayback(raw)!!.ad)
        assertTrue(WEB_VIDEO_STATE_SCRIPT.contains("ad: !!document.querySelector('.ad-showing, .ad-interrupting')"))
    }

    @Test
    fun offScreenAVideoStoppedByAnAdPlaysAgain() {
        val resume = OffScreenAdResume()
        assertFalse(resume.shouldPlay(playing.copy(ad = true), offScreen = true, nowMs = 0))
        assertTrue(resume.shouldPlay(paused.copy(ad = true), offScreen = true, nowMs = 1_000))
        // Not again at once: the page gets time to start.
        assertFalse(resume.shouldPlay(paused.copy(ad = true), offScreen = true, nowMs = 2_000))
        assertTrue(resume.shouldPlay(paused.copy(ad = true), offScreen = true, nowMs = 3_000))
        // The main video after the ad, stuck paused, is played too.
        assertTrue(resume.shouldPlay(paused, offScreen = true, nowMs = 10_000))
        // Long after the last ad, a pause is someone else's.
        assertFalse(resume.shouldPlay(paused, offScreen = true, nowMs = 3_000 + OFF_SCREEN_AD_RESUME_WINDOW_MS + 1))
    }

    @Test
    fun offScreenAdResumeLeavesTheLearnersPauseAlone() {
        val resume = OffScreenAdResume()
        resume.learnerCommand(WebVideoCommand.Pause)
        assertFalse(resume.shouldPlay(paused.copy(ad = true), offScreen = true, nowMs = 0))
        resume.learnerCommand(WebVideoCommand.Play)
        assertTrue(resume.shouldPlay(paused.copy(ad = true), offScreen = true, nowMs = 1_000))
    }

    @Test
    fun offScreenAdResumeDoesNothingOnScreenWithoutAnAdOrAtTheEnd() {
        val resume = OffScreenAdResume()
        assertFalse(resume.shouldPlay(paused.copy(ad = true), offScreen = false, nowMs = 0))
        assertFalse(resume.shouldPlay(paused, offScreen = true, nowMs = 1_000))
        assertFalse(resume.shouldPlay(null, offScreen = true, nowMs = 2_000))
        resume.shouldPlay(playing.copy(ad = true), offScreen = true, nowMs = 3_000)
        assertFalse(resume.shouldPlay(paused.copy(positionMs = 60_000), offScreen = true, nowMs = 4_000))
        // Back on screen, the ad is forgotten.
        resume.shouldPlay(paused, offScreen = false, nowMs = 5_000)
        assertFalse(resume.shouldPlay(paused, offScreen = true, nowMs = 6_000))
    }
}
