package com.kienhoang.dualsubreplay.ui

import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.webkit.WebView
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import com.kienhoang.dualsubreplay.R

internal enum class PipAction(
    val image: Int,
    val label: Int,
) {
    PLAY(R.drawable.ic_media_play, R.string.playback_play),
    PAUSE(R.drawable.ic_media_pause, R.string.playback_pause),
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
