package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import kotlinx.coroutines.delay

/** Each tap has its own identity. A later tap supersedes the previous one, even on the same video. */
internal class PipResume(
    val audioOnly: Boolean,
)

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
        // The media session polls once a second. Do not background a still-paused WebView.
        repeat(12) {
            if (!stillHere()) return@LaunchedEffect
            val media = WebVideoBridge.playback.value
            if (playback.playing && media?.videoId == id && media.isPlaying()) {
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
