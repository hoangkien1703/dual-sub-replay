package com.kienhoang.dualsubreplay.ui

import android.util.Log
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.playback.isPlaying
import kotlinx.coroutines.delay

private const val PIP_DIAG_TAG = "DualSubPip"

/** Each tap has its own identity. A later tap supersedes the previous one, even on the same video. */
internal class PipResume(
    val audioOnly: Boolean,
)

/**
 * Headphones handoff requires the media service poll to see active playback before onStop runs.
 * Regular PiP Play can confirm either when both polls agree or once the 100 ms snapshot stays
 * playing across consecutive checks, avoiding false timeouts from the 1 s media poll.
 */
internal fun shouldConfirmPipResume(
    pipPlaying: Boolean,
    media: WebVideoPlayback?,
    videoId: String,
    audioOnly: Boolean,
    stablePipTicks: Int,
): Boolean {
    if (!pipPlaying) return false
    val mediaPlaying = media?.videoId == videoId && media.isPlaying()
    return if (audioOnly) mediaPlaying else mediaPlaying || stablePipTicks >= 2
}

/** Privacy-safe summary for ProblemLog and logcat (no URLs, video IDs, or captions). */
internal fun formatPipDiagnostic(
    pipPlaying: Boolean,
    mediaPlaying: Boolean,
    fullscreen: Boolean,
    audioOnly: Boolean,
    lifecycleState: String,
    jsTrace: String,
): String {
    val trace = jsTrace.trim().removeSurrounding("\"").ifBlank { "none" }
    return "resume_timeout pip=$pipPlaying media=$mediaPlaying fs=$fullscreen " +
        "audio=$audioOnly lc=$lifecycleState js=$trace"
}

/**
 * Give the page time to process the tap. A native Play can be undone as the page reconciles
 * its player state. Allow one fallback, only for the same video and an outstanding Play tap.
 * Leave the task visible until the media service also knows it is playing: onStop consults it.
 */
@Composable
internal fun ConfirmPipResume(
    activity: ComponentActivity,
    webView: WebView,
    playback: PipPlayback,
    fullscreen: Boolean,
) {
    val request = playback.resume ?: return
    LaunchedEffect(playback, request, webView) {
        val id = browseVideoSelection(playback.url)?.videoId ?: return@LaunchedEffect

        fun stillHere(): Boolean =
            playback.resume === request && activity.isInPictureInPictureMode &&
                browseVideoSelection(webView.url.orEmpty())?.videoId == id

        delay(500)
        if (!stillHere()) return@LaunchedEffect
        if (!playback.playing) {
            webView.evaluateJavascript(pipPlayScript(fallback = true), null)
            delay(600)
        }
        var stablePipTicks = 0
        // The media session polls once a second. Do not background a still-paused WebView.
        repeat(12) {
            if (!stillHere()) return@LaunchedEffect
            stablePipTicks = if (playback.playing) stablePipTicks + 1 else 0
            val media = WebVideoBridge.playback.value
            if (shouldConfirmPipResume(playback.playing, media, id, request.audioOnly, stablePipTicks)) {
                playback.resume = null
                if (request.audioOnly && playsOffScreen() && !activity.moveTaskToBack(true)) {
                    Toast.makeText(activity, R.string.player_pip_unavailable, Toast.LENGTH_SHORT).show()
                }
                return@LaunchedEffect
            }
            delay(125)
        }
        if (stillHere()) {
            playback.resume = null
            val mediaPlaying = WebVideoBridge.playback.value?.let { it.videoId == id && it.isPlaying() } == true
            val lc = activity.lifecycle.currentState.name
            webView.evaluateJavascript(PIP_DIAGNOSTIC_READ_SCRIPT) { raw ->
                val summary = formatPipDiagnostic(playback.playing, mediaPlaying, fullscreen, request.audioOnly, lc, raw.orEmpty())
                Log.w(PIP_DIAG_TAG, summary)
                ProblemLog.record(ProblemArea.PIP_PLAYBACK, summary)
            }
            Toast.makeText(activity, R.string.pip_resume_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Target the visible player even when YouTube keeps other paused videos ready for preloading. */
internal fun pipPlayScript(fallback: Boolean = false): String =
    """
    (function() {
      const host = location.hostname.toLowerCase().replace(/\.$/, '');
      if (location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
      const video = document.querySelector('video[data-dual-sub-pip="video"]')
        || (player && player.querySelector('video.html5-main-video, video'))
        || document.querySelector('video.html5-main-video')
        || Array.from(document.querySelectorAll('video')).find(function(item) { return item.readyState > 0; })
        || document.querySelector('video');
      if (!video || video.ended) return false;
      if (!video.paused) return true;
      if (player && player.contains(video) && typeof player.playVideo === 'function') {
        try {
          player.playVideo();
          if (!$fallback || !video.paused) return true;
        } catch (_) {}
      }
      const result = video.play();
      if (result && result.catch) result.catch(function() { /* ConfirmPipResume checks actual playback. */ });
      return true;
    })();
    """.trimIndent()

/** Captures privacy-safe media event and pause-caller tags while in PiP (never URLs or captions). */
internal val PIP_DIAGNOSTIC_INSTALL_SCRIPT: String =
    """
    (function() {
      const host = location.hostname.toLowerCase().replace(/\.$/, '');
      if (location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubPipDiag) return true;
      const events = [];
      const push = function(tag) {
        events.push(tag);
        if (events.length > 10) events.shift();
      };
      const origPause = HTMLMediaElement.prototype.pause;
      if (typeof origPause === 'function') {
        HTMLMediaElement.prototype.pause = function() {
          let caller = 'js';
          try {
            const lines = String(new Error().stack || '').split('\n').slice(1, 3);
            const names = lines.map(function(l) {
              const m = l.match(/at\s+([A-Za-z0-9_$.]+)/);
              return m ? m[1] : 'anon';
            });
            if (names.length) caller = names.join('>');
          } catch (_) {}
          push('pauseCall:' + caller);
          return origPause.apply(this, arguments);
        };
      }
      const onMedia = function(e) {
        if (e.target && e.target.tagName === 'VIDEO') push(e.type);
      };
      ['play', 'playing', 'pause', 'waiting', 'stalled', 'error'].forEach(function(type) {
        document.addEventListener(type, onMedia, true);
      });
      window.addEventListener('blur', function() { push('blur'); }, true);
      document.addEventListener('visibilitychange', function() { push('vis:' + document.visibilityState); }, true);
      window.__dualSubPipDiag = events;
      return true;
    })();
    """.trimIndent()

internal val PIP_DIAGNOSTIC_READ_SCRIPT: String =
    """
    (function() {
      const host = location.hostname.toLowerCase().replace(/\.$/, '');
      if (location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return '';
      const events = window.__dualSubPipDiag;
      const v = document.querySelector('video[data-dual-sub-pip="video"]') || document.querySelector('video');
      const state = v ? ('rs=' + v.readyState + ',p=' + v.paused + ',e=' + v.ended) : 'no_video';
      return state + ';' + (Array.isArray(events) ? events.slice(-6).join(',') : 'no_diag');
    })();
    """.trimIndent()
