package com.kienhoang.dualsubreplay.playback

/**
 * After an ad the player may still report the ad's own last moment. The subtitles wait for the main
 * video's source, or this long when the source had already changed while the ad still showed.
 */
internal const val AD_SOURCE_WAIT_MS = 700L

/** Subtitles never wait longer than this once the page shows no ad any more. */
internal const val AD_SETTLE_MAX_MS = 5_000L

/**
 * YouTube plays an ad in the page's own video element, with the ad's own clock (owner report 2026-12-22:
 * "when the ad in YouTube is playing, the subtitles run with it too"). This tells when the page's time is
 * not the video's: while an ad shows, and just after it until the video itself is back. It only reads the
 * page and never touches the ad (docs/specs/2026-12-22-subtitles-wait-during-ads.md).
 */
internal class AdHold {
    private var videoId: String? = null
    private var adSessionId = ""
    private var adSeenAt: Long? = null

    /** True while [videoId]'s subtitles, play modes and watch time must not follow the page's time. */
    fun holds(
        videoId: String,
        page: AdPageState,
        nowMs: Long,
    ): Boolean {
        if (videoId != this.videoId) {
            this.videoId = videoId
            adSeenAt = null
        }
        if (page.adShowing) {
            adSessionId = page.sessionId
            adSeenAt = nowMs
            return true
        }
        val sinceAd = nowMs - (adSeenAt ?: return false)
        val videoIsBack = page.sessionId != adSessionId || sinceAd >= AD_SOURCE_WAIT_MS
        if ((videoIsBack && page.ready) || sinceAd >= AD_SETTLE_MAX_MS) adSeenAt = null
        return adSeenAt != null
    }
}

/** What [AdHold] needs from one look at the page: [ready] is false while the video seeks or loads. */
internal data class AdPageState(
    val adShowing: Boolean,
    val sessionId: String,
    val ready: Boolean,
)

/** Shorter videos can be as long as an ad, so their length says nothing about which one plays. */
private const val MIN_LENGTH_CHECK_SECONDS = 180

/**
 * JavaScript `adPlays(video)`: true while YouTube's player plays an ad in `video`. The player's class says
 * so. If YouTube ever leaves that class on over the main video, the video's own length gives it away, so
 * subtitles are never stuck waiting. When in doubt the class wins, so an ad is never seeked.
 */
internal val AD_PLAYS_FUNCTION: String =
    """
    const adPlays = function(video) {
      const player = (video && video.closest && video.closest('.html5-video-player')) || document.querySelector('.html5-video-player');
      if (!player || !(player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting'))) return false;
      try {
        const watch = document.getElementById('movie_player');
        const responses = [];
        if (watch && typeof watch.getPlayerResponse === 'function') responses.push(watch.getPlayerResponse());
        responses.push(window.ytInitialPlayerResponse || null);
        const pageVideo = new URL(window.location.href).searchParams.get('v') || window.location.pathname.split('/')[2];
        const response = responses.find(function(item) {
          return item && item.videoDetails && item.videoDetails.videoId === pageVideo;
        });
        const length = response ? Number(response.videoDetails.lengthSeconds) : 0;
        return !(length >= $MIN_LENGTH_CHECK_SECONDS && Math.abs(video.duration - length) <= 1.5);
      } catch (_) {
        return true;
      }
    };
    """.trimIndent()
