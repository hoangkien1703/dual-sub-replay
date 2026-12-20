package com.kienhoang.dualsubreplay.ui

import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.webkit.WebView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand

internal enum class PipAction(
    val image: Int,
    val label: Int,
) {
    AUDIO(R.drawable.ic_pip_audio, R.string.pip_audio),
    PLAY(R.drawable.ic_media_play, R.string.playback_play),
    PAUSE(R.drawable.ic_media_pause, R.string.playback_pause),
    NEXT(R.drawable.ic_pip_next, R.string.pip_next),
}

internal fun pipActions(
    playing: Boolean,
    background: Boolean,
    limit: Int,
): List<PipAction> {
    val transport = if (playing) PipAction.PAUSE else PipAction.PLAY
    return buildList {
        if (background && limit >= 2) add(PipAction.AUDIO)
        add(transport)
        if (size < limit) add(PipAction.NEXT)
    }.take(limit)
}

/** Play/Pause transport action for supported local and non-YouTube web PiP sources. */
internal fun supportedPipActions(
    playing: Boolean,
    limit: Int,
): List<PipAction> {
    if (limit <= 0) return emptyList()
    return listOf(if (playing) PipAction.PAUSE else PipAction.PLAY)
}

private fun PipAction.intentName(context: Context) = "${context.packageName}.pip.$name"

internal fun ComponentActivity.remotePipActions(playing: Boolean): List<RemoteAction> =
    pipActions(playing, playsOffScreen(), maxNumPictureInPictureActions).map { action ->
        buildRemoteAction(action)
    }

internal fun ComponentActivity.remoteSupportedPipActions(playing: Boolean): List<RemoteAction> =
    supportedPipActions(playing, maxNumPictureInPictureActions).map { action ->
        buildRemoteAction(action)
    }

private fun ComponentActivity.buildRemoteAction(action: PipAction): RemoteAction {
    val intent = Intent(action.intentName(this)).setPackage(packageName)
    val pending = PendingIntent.getBroadcast(this, action.ordinal, intent, PendingIntent.FLAG_IMMUTABLE)
    val label = getString(action.label)
    return RemoteAction(Icon.createWithResource(this, action.image), label, label, pending)
}

@Composable
internal fun BindLocalPipActions(
    activity: ComponentActivity,
    view: VideoView,
    onPlayStateChanged: (Boolean) -> Unit,
) {
    val notifyPlayState by rememberUpdatedState(onPlayStateChanged)
    DisposableEffect(activity, view) {
        val actions = listOf(PipAction.PLAY, PipAction.PAUSE).associateBy { it.intentName(activity) }
        val filter = IntentFilter().apply { actions.keys.forEach { addAction(it) } }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    if (!activity.isInPictureInPictureMode) return
                    when (actions[intent.action]) {
                        PipAction.PLAY -> {
                            view.start()
                            notifyPlayState(view.isPlaying)
                        }
                        PipAction.PAUSE -> {
                            view.pause()
                            notifyPlayState(false)
                        }
                        else -> Unit
                    }
                }
            }
        ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { activity.unregisterReceiver(receiver) }
    }
}

@Composable
internal fun BindWebPipActions(
    activity: ComponentActivity,
    webView: WebView,
) {
    DisposableEffect(activity, webView) {
        val actions = listOf(PipAction.PLAY, PipAction.PAUSE).associateBy { it.intentName(activity) }
        val filter = IntentFilter().apply { actions.keys.forEach { addAction(it) } }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    if (!activity.isInPictureInPictureMode || !isSupportedWebPipUrl(webView.url.orEmpty())) return
                    when (actions[intent.action]) {
                        PipAction.PLAY -> webView.evaluateJavascript(webPipPlayPauseScript(play = true), null)
                        PipAction.PAUSE -> webView.evaluateJavascript(webPipPlayPauseScript(play = false), null)
                        else -> Unit
                    }
                }
            }
        ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { activity.unregisterReceiver(receiver) }
    }
}

@Composable
internal fun BindPipActions(
    activity: ComponentActivity,
    webView: WebView,
    playback: PipPlayback,
) {
    DisposableEffect(activity, webView, playback) {
        val actions = PipAction.entries.associateBy { it.intentName(activity) }
        val filter = IntentFilter().apply { actions.keys.forEach { addAction(it) } }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    if (!activity.isInPictureInPictureMode || !isYouTubeWebUrl(webView.url.orEmpty())) return
                    val action = actions[intent.action] ?: return
                    playback.resume = null
                    when (action) {
                        PipAction.PLAY, PipAction.AUDIO -> {
                            if (action == PipAction.AUDIO && !playsOffScreen()) return
                            playback.resume = PipResume(audioOnly = action == PipAction.AUDIO)
                            WebVideoBridge.send(WebVideoCommand.Play)
                        }
                        PipAction.PAUSE -> WebVideoBridge.send(WebVideoCommand.Pause)
                        PipAction.NEXT ->
                            webView.evaluateJavascript(PIP_NEXT_SCRIPT) { result ->
                                if (result != "true") Toast.makeText(activity, R.string.pip_no_next, Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            }
        ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            playback.resume = null
            activity.unregisterReceiver(receiver)
        }
    }
}

/** Delegate queue selection to YouTube. Never guess a recommendation or open an unrelated link. */
internal val PIP_NEXT_SCRIPT =
    """
    (function() {
      const host = location.hostname.toLowerCase().replace(/\.$/, '');
      if (location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
      const next = document.querySelector('.ytp-next-button, .player-controls-next, .ytm-next-button');
      if (next && (next.disabled || next.getAttribute('aria-disabled') === 'true')) return false;
      if (player && typeof player.nextVideo === 'function') {
        player.nextVideo();
        return true;
      }
      if (!next) return false;
      next.click();
      return true;
    })();
    """.trimIndent()
