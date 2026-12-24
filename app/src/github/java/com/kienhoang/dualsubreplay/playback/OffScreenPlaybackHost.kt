package com.kienhoang.dualsubreplay.playback

import android.content.Context
import android.support.v4.media.session.PlaybackStateCompat
import android.webkit.WebView
import androidx.webkit.WebViewCompat

/** How long a paused video keeps the app in the foreground so earphones can resume it. */
internal const val PAUSED_FOREGROUND_GRACE_MS = 10 * 60 * 1000L

private const val SESSION_POSITION_DRIFT_MS = 1_500L

/**
 * The service stays in the foreground while the video plays, and for [PAUSED_FOREGROUND_GRACE_MS]
 * after it pauses so an earphone touch can resume it; after that Android may stop the app.
 */
internal fun shouldStayInForeground(
    playback: WebVideoPlayback?,
    pausedSinceMs: Long?,
    nowMs: Long,
): Boolean {
    if (playback == null) return false
    if (!playback.paused) return true
    return pausedSinceMs == null || nowMs - pausedSinceMs < PAUSED_FOREGROUND_GRACE_MS
}

/**
 * The session extrapolates the position from its last state, so it needs a new state only when
 * something besides the moving position changed, or the position drifted (a seek or buffering).
 */
internal fun sessionNeedsUpdate(
    previous: WebVideoPlayback?,
    previousAtMs: Long,
    current: WebVideoPlayback,
    nowMs: Long,
): Boolean {
    if (previous == null) return true
    if (previous.copy(positionMs = current.positionMs) != current) return true
    val elapsed = if (previous.paused) 0L else ((nowMs - previousAtMs) * previous.playbackRate).toLong()
    return kotlin.math.abs(previous.positionMs + elapsed - current.positionMs) > SESSION_POSITION_DRIFT_MS
}

internal fun sessionPlaybackState(playback: WebVideoPlayback?): Int =
    when {
        playback == null -> PlaybackStateCompat.STATE_NONE
        playback.paused -> PlaybackStateCompat.STATE_PAUSED
        else -> PlaybackStateCompat.STATE_PLAYING
    }

/**
 * Play and Pause are both always offered: Android drops a press of the one that is not, and the app may
 * learn up to a few seconds late that the page's video paused or plays. Sending Pause to a paused video
 * does nothing, so offering both is safe.
 */
internal fun sessionActions(playback: WebVideoPlayback?): Long {
    if (playback == null) return 0L
    val buttons =
        PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_STOP
    val seek = if (playback.durationMs != null) PlaybackStateCompat.ACTION_SEEK_TO else 0L
    return buttons or seek
}

/**
 * YouTube's page pauses its video when the page becomes hidden (screen off, app in the
 * background) unless the account has Premium; Bilibili's page pauses it too. The owner chose on 2026-10-13 that the video keeps
 * playing for every account, so the page is always told it is visible: `document.hidden` and
 * `visibilityState` report visible and `visibilitychange` never reaches the page's own listeners.
 * Runs before the page's scripts where WebView supports it, and again after each load otherwise.
 */
internal val WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !$PLAYBACK_SITE_HOST_CHECK) return false;
      if (window.__dualSubAlwaysVisible) return true;
      window.__dualSubAlwaysVisible = true;
      const visible = function(name, value) {
        try {
          Object.defineProperty(Document.prototype, name, { configurable: true, get: function() { return value; } });
        } catch (error) {}
      };
      visible('hidden', false);
      visible('webkitHidden', false);
      visible('visibilityState', 'visible');
      visible('webkitVisibilityState', 'visible');
      const swallow = function(event) { event.stopImmediatePropagation(); };
      ['visibilitychange', 'webkitvisibilitychange'].forEach(function(type) {
        window.addEventListener(type, swallow, true);
      });
      return true;
    })();
    """.trimIndent()

internal fun installKeepPlayingWhenHiddenScript(
    webView: WebView,
    origins: Set<String>,
) {
    WebViewCompat.addDocumentStartJavaScript(webView, WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT, origins)
}

internal fun evaluateKeepPlayingWhenHiddenScript(webView: WebView) {
    webView.evaluateJavascript(WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT, null)
}

internal fun startPlaybackServiceIfNeeded(context: Context) {
    WebVideoPlaybackService.startIfNeeded(context)
}
