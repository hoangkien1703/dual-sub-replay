package com.kienhoang.dualsubreplay.playback

import com.kienhoang.dualsubreplay.ui.browseVideoSelection
import com.kienhoang.dualsubreplay.ui.isVideoSiteUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.json.JSONTokener

/** The YouTube page video, as the media session and its notification show it. */
internal data class WebVideoPlayback(
    val videoId: String,
    val title: String,
    val paused: Boolean,
    val positionMs: Long,
    val durationMs: Long?,
    val playbackRate: Float,
    /** The YouTube channel's name, shown under the title; blank when the page does not show it yet. */
    val channel: String = "",
    /** YouTube files the video under Music (or marks it a music video), so its captions may be song lyrics. */
    val music: Boolean = false,
    /** YouTube's player shows an ad (its own video, on the same page element). */
    val ad: Boolean = false,
    /** Tells one load of the page from the next, also of the same video; 0 when unknown. */
    val pageId: Long = 0L,
) {
    /** The video's own length: null while it is unknown or an ad plays, because [durationMs] is then the ad's. */
    val videoLengthMs: Long? get() = durationMs.takeUnless { ad }
}

/**
 * With the screen off, an ad is a new video that the hidden page may not start, and the main video
 * after it may not start again either (lion737, Discussion #81, 2026-11-29: listening stopped at every
 * ad until the phone was unlocked). Off screen, a video left paused during an ad or just after one is
 * played again, unless the learner paused it (notification, earphones).
 */
internal class OffScreenAdResume {
    private var learnerPaused = false
    private var lastAdMs: Long? = null
    private var lastPlayMs: Long? = null

    /** A pause or play the learner sent from the notification or earphones. */
    fun learnerCommand(command: WebVideoCommand) {
        when (command) {
            WebVideoCommand.Pause -> learnerPaused = true

            WebVideoCommand.Play -> learnerPaused = false

            // The page answers a toggle with Play or Pause, which then comes here.
            WebVideoCommand.Toggle, is WebVideoCommand.SeekTo -> Unit
        }
    }

    /** True when the page video should be told to play again now. */
    fun shouldPlay(
        playback: WebVideoPlayback?,
        offScreen: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!offScreen) {
            learnerPaused = false
            lastAdMs = null
            return false
        }
        if (playback == null) return false
        if (playback.ad) lastAdMs = nowMs
        val adNear = lastAdMs?.let { nowMs - it <= OFF_SCREEN_AD_RESUME_WINDOW_MS } == true
        val atEnd = !playback.ad && playback.durationMs?.let { playback.positionMs >= it - VIDEO_END_MARGIN_MS } == true
        val due = lastPlayMs?.let { nowMs - it >= OFF_SCREEN_AD_RESUME_INTERVAL_MS } != false
        if (learnerPaused || !playback.paused || !adNear || atEnd || !due) return false
        lastPlayMs = nowMs
        return true
    }
}

/** How long after an ad was last seen a paused video still counts as stopped by it. */
internal const val OFF_SCREEN_AD_RESUME_WINDOW_MS = 15_000L

/** The least time between two plays sent for the same stop. */
internal const val OFF_SCREEN_AD_RESUME_INTERVAL_MS = 2_000L

private const val VIDEO_END_MARGIN_MS = 1_000L

internal sealed interface WebVideoCommand {
    data object Play : WebVideoCommand

    data object Pause : WebVideoCommand

    /** One button for both: pauses a playing video and plays a paused one, as the page has it at that moment. */
    data object Toggle : WebVideoCommand

    data class SeekTo(
        val positionMs: Long,
    ) : WebVideoCommand
}

/**
 * Connects the one YouTube page (which owns the WebView) to the playback service (which owns the
 * media session). The page publishes the video's state and handles commands; the session reads the
 * state and sends commands from earphones and the notification.
 */
internal object WebVideoBridge {
    private val mutablePlayback = MutableStateFlow<WebVideoPlayback?>(null)
    val playback: StateFlow<WebVideoPlayback?> = mutablePlayback.asStateFlow()

    private val mutableSessionPlayback = MutableStateFlow<WebVideoPlayback?>(null)

    /** What the media session shows: [playback], and the last one while the page moves to its next video ([PlaybackGap]). */
    val sessionPlayback: StateFlow<WebVideoPlayback?> = mutableSessionPlayback.asStateFlow()

    /** The page's answer to the last play, pause or toggle; whoever waits for one clears it first. */
    @Volatile
    var lastAnswer: WebVideoAnswer? = null

    private var commandHandler: ((WebVideoCommand) -> Unit)? = null

    fun publish(
        playback: WebVideoPlayback?,
        sessionPlayback: WebVideoPlayback? = playback,
    ) {
        mutablePlayback.value = playback
        mutableSessionPlayback.value = sessionPlayback
    }

    fun bindCommands(handler: (WebVideoCommand) -> Unit): Any {
        commandHandler = handler
        return handler
    }

    fun unbindCommands(token: Any) {
        if (commandHandler !== token) return
        commandHandler = null
        publish(null)
    }

    fun send(command: WebVideoCommand) {
        commandHandler?.invoke(command)
    }

    /** Earphone touch and the notification button: pause a playing video, resume a paused one. */
    fun toggle() {
        if (sessionPlayback.value != null) send(WebVideoCommand.Toggle)
    }
}

/** How long a video page may go without a readable video before its media session ends. */
internal const val PLAYBACK_GAP_MS = 15_000L

/**
 * While the page moves to its next video, its state is unreadable for a moment. Ending the media session
 * then would leave the earphone button without an app: off screen Android does not let it start again.
 * So the last state stays for up to [PLAYBACK_GAP_MS]; leaving the video page ends it at once.
 */
internal class PlaybackGap {
    private var last: WebVideoPlayback? = null
    private var lastAtMs = 0L

    /** What the session shows after a look at a video page that found [read]. */
    fun shown(
        read: WebVideoPlayback?,
        nowMs: Long,
    ): WebVideoPlayback? {
        if (read != null) {
            last = read
            lastAtMs = nowMs
        } else if (nowMs - lastAtMs > PLAYBACK_GAP_MS) {
            last = null
        }
        return last
    }

    fun leftVideoPage() {
        last = null
    }
}

/** True while something is playing that the app must not pause when it leaves the screen. */
internal fun WebVideoPlayback?.isPlaying(): Boolean = this != null && !paused

/** bilibili.com's page title ends with "_哔哩哔哩_bilibili" (after the part number on a multi-part video). */
private val BILIBILI_TITLE_SUFFIX = Regex("_哔哩哔哩_bilibili$")

/**
 * YouTube's page title is "(3) Video name - YouTube" (the count is unread notifications); the
 * notification shows only the video's name. Blank while the page still says just "YouTube".
 * Bilibili's title loses its site suffix the same way.
 */
internal fun cleanVideoTitle(pageTitle: String?): String =
    pageTitle
        .orEmpty()
        .replace(Regex("\\s+"), " ")
        .trim()
        .replace(Regex("^\\(\\d+\\+?\\) "), "")
        .removeSuffix(" - YouTube")
        .replace(BILIBILI_TITLE_SUFFIX, "")
        .trim()
        .takeUnless { it == "YouTube" }
        .orEmpty()

internal fun cleanChannelName(name: String?): String =
    name
        .orEmpty()
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_CHANNEL_LENGTH)

/** Reads the page video's state from [WEB_VIDEO_STATE_SCRIPT]; null when no watch-page video exists. */
internal fun parseWebVideoPlayback(rawValue: String?): WebVideoPlayback? {
    if (rawValue.isNullOrBlank() || rawValue == "null") return null
    return runCatching {
        val decoded = JSONTokener(rawValue).nextValue() as? String ?: return@runCatching null
        val json = JSONObject(decoded)
        val url = json.optString("url")
        if (!isVideoSiteUrl(url)) return@runCatching null
        val selection = browseVideoSelection(url) ?: return@runCatching null
        val positionSecond = json.optDouble("currentSecond", 0.0).takeIf { it.isFinite() && it >= 0 } ?: 0.0
        val durationSecond = json.optDouble("durationSecond", Double.NaN).takeIf { it.isFinite() && it > 0 }
        val rate = json.optDouble("playbackRate", 1.0).takeIf { it.isFinite() && it > 0 } ?: 1.0
        WebVideoPlayback(
            videoId = selection.videoId,
            title = cleanVideoTitle(json.optString("title")).take(MAX_TITLE_LENGTH),
            paused = json.optBoolean("paused", true),
            positionMs = (positionSecond * 1000).toLong(),
            durationMs = durationSecond?.let { (it * 1000).toLong() },
            playbackRate = rate.toFloat(),
            channel = cleanChannelName(json.optString("channel")),
            music = json.optBoolean("music"),
            ad = json.optBoolean("ad"),
            pageId = json.optLong("pageId"),
        )
    }.getOrNull()
}

private const val MAX_TITLE_LENGTH = 200
private const val MAX_CHANNEL_LENGTH = 100

/**
 * The channel under the video when the page's media session is empty: the mobile site's bold
 * "@handle" (2026-11 layout), its older channel name, then the desktop site's.
 */
private const val CHANNEL_NAME_SELECTORS =
    ".ytVideoSubtitleViewModelBoldSubstring, .slim-owner-channel-name, " +
        "ytd-watch-metadata ytd-channel-name a"

/**
 * The sites whose page video gets the notification, earphone buttons and off-screen playback:
 * YouTube, and Bilibili (Beta; 25kiuo, Discussion #81, 2026-11-27: the video stopped with the screen
 * off). The page only loads a Bilibili site while its Beta switch is on.
 */
internal const val PLAYBACK_SITE_HOST_CHECK =
    "(host === 'youtube.com' || host.endsWith('.youtube.com') || host === 'bilibili.com' || host.endsWith('.bilibili.com') || " +
        "host === 'bilibili.tv' || host.endsWith('.bilibili.tv'))"

private const val YOUTUBE_ORIGIN_CHECK =
    """
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' ||
          !$PLAYBACK_SITE_HOST_CHECK) return null;
      const videos = Array.from(document.querySelectorAll('video'));
      const video = videos.find(function(item) { return !item.paused && !item.ended; })
        || document.querySelector('video[data-dual-sub-pip="video"]')
        || videos.find(function(item) { return item.readyState > 0; })
        || videos[0];
      if (!video) return null;
    """

/**
 * The page video's state for the media session, polled once a second. The channel comes from the
 * page's own media session (YouTube's player fills it for Chrome's notification; checked on
 * m.youtube.com 2026-11-07) while it names the open video, otherwise from the name under the video.
 */
internal val WEB_VIDEO_STATE_SCRIPT: String =
    """
    (function() {
      $YOUTUBE_ORIGIN_CHECK
      const channel = (function() {
        try {
          const meta = navigator.mediaSession && navigator.mediaSession.metadata;
          if (meta && meta.artist && meta.title && document.title.indexOf(meta.title) !== -1) return meta.artist;
        } catch (error) {}
        const owner = document.querySelector('$CHANNEL_NAME_SELECTORS');
        return owner ? owner.textContent : '';
      })();
      // The player's own details of the open video: YouTube's Music category or a music video type.
      const music = (function() {
        try {
          const player = document.getElementById('movie_player');
          const responses = [];
          if (player && typeof player.getPlayerResponse === 'function') responses.push(player.getPlayerResponse());
          responses.push(window.ytInitialPlayerResponse || null);
          const pageVideo = new URL(window.location.href).searchParams.get('v') || window.location.pathname.split('/')[2];
          const response = responses.find(function(item) {
            return item && item.videoDetails && item.videoDetails.videoId === pageVideo;
          });
          if (!response) return false;
          const micro = response.microformat && response.microformat.playerMicroformatRenderer;
          return !!response.videoDetails.musicVideoType || !!(micro && micro.category === 'Music');
        } catch (error) {
          return false;
        }
      })();
      return JSON.stringify({
        url: window.location.href,
        title: document.title,
        channel: channel,
        music: music,
        ad: !!document.querySelector('.ad-showing, .ad-interrupting'),
        paused: video.paused || video.ended,
        currentSecond: video.currentTime,
        durationSecond: isFinite(video.duration) ? video.duration : null,
        playbackRate: video.playbackRate,
        pageId: Math.round(performance.timeOrigin)
      });
    })();
    """.trimIndent()

private const val PLAY_PAGE_VIDEO = "const request = video.play(); if (request && request.catch) request.catch(function() {});"

private const val BEFORE_COMMAND = "const before = video.paused || video.ended;"
private const val ANSWER_COMMAND = "return before + ',' + video.paused;"

/** Runs [command] on the page video. Play, pause and toggle answer what the video did; see [webVideoAnswer]. */
internal fun webVideoCommandScript(command: WebVideoCommand): String {
    val action =
        when (command) {
            WebVideoCommand.Play -> {
                "$BEFORE_COMMAND $PLAY_PAGE_VIDEO $ANSWER_COMMAND"
            }

            WebVideoCommand.Pause -> {
                "$BEFORE_COMMAND video.pause(); $ANSWER_COMMAND"
            }

            WebVideoCommand.Toggle -> {
                "$BEFORE_COMMAND if (before) { $PLAY_PAGE_VIDEO } else { video.pause(); } $ANSWER_COMMAND"
            }

            is WebVideoCommand.SeekTo -> {
                val seconds = command.positionMs.coerceAtLeast(0) / 1000.0
                // The time belongs to the video: during an ad it would jump inside the ad.
                AD_PLAYS_FUNCTION + "\nif (adPlays(video)) return false;\n" +
                    "video.__dualSubSeekTarget = $seconds; video.currentTime = $seconds;"
            }
        }
    return """
        (function() {
          $YOUTUBE_ORIGIN_CHECK
          $action
          return true;
        })();
        """.trimIndent()
}

/** What the page's own video did just before and right after a command; the app's last look can be behind it. */
internal data class WebVideoAnswer(
    val wasPaused: Boolean,
    val isPaused: Boolean,
) {
    /** What a [WebVideoCommand.Toggle] turned out to be. */
    val toggledTo: WebVideoCommand get() = if (wasPaused) WebVideoCommand.Play else WebVideoCommand.Pause
}

/** Reads the answer of [webVideoCommandScript]; null when there was no video, or for a seek. */
internal fun webVideoAnswer(answer: String?): WebVideoAnswer? {
    val paused = answer?.trim('"')?.split(',')?.mapNotNull(String::toBooleanStrictOrNull)
    return if (paused?.size == 2) WebVideoAnswer(wasPaused = paused[0], isPaused = paused[1]) else null
}

/** Origins document-start page scripts are injected into before the page's own scripts. */
internal val VIDEO_SITE_DOCUMENT_START_ORIGINS =
    setOf(
        "https://youtube.com",
        "https://*.youtube.com",
        "https://bilibili.com",
        "https://*.bilibili.com",
        "https://bilibili.tv",
        "https://*.bilibili.tv",
    )
