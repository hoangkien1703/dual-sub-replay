package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying

/** The activity and its fullscreen dialog share one Chromium custom view. */
internal class VideoWindow {
    var fullscreenView by mutableStateOf<View?>(null)
    var pinned by mutableStateOf(false)
}

internal val LocalVideoWindow = staticCompositionLocalOf<VideoWindow?> { null }

@Composable
internal fun rememberVideoWindow(): VideoWindow {
    val activity = LocalContext.current.findActivity() as? ComponentActivity
    val window = remember(activity) { VideoWindow() }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { window.pinned = it.isInPictureInPictureMode }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        window.pinned = activity?.isInPictureInPictureMode == true
        onDispose { activity?.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return window
}

internal fun ComponentActivity.supportsVideoPip(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Updated from the same validated snapshot as captions, including for videos without a transcript. */
internal class PipPlayback {
    var resume by mutableStateOf<PipResume?>(null)
    var url by mutableStateOf("")
        private set
    var playing by mutableStateOf(false)
        private set
    var session by mutableStateOf("")
        private set

    fun reset() {
        resume = null
        playing = false
        url = ""
        session = ""
    }

    fun observe(snapshot: WebPlaybackSnapshot) {
        if (session != snapshot.sessionId || url != snapshot.url || snapshot.adShowing) resume = null
        url = snapshot.url
        playing = snapshot.currentSecond != null && !snapshot.paused && !snapshot.adShowing
        session = snapshot.sessionId
    }
}

internal fun canAutoPip(
    enabled: Boolean,
    tv: Boolean,
    playing: Boolean,
    url: String,
): Boolean = enabled && !tv && playing && isYouTubeWebUrl(url) && isPlayableVideoPage(url)

@Composable
internal fun BindAutomaticPip(
    webView: WebView,
    playback: PipPlayback,
    fullscreen: Boolean,
) {
    val window = LocalVideoWindow.current ?: return
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.supportsVideoPip() }) return
    val enabled by rememberAutoPip()
    val ready = canAutoPip(enabled, LocalTvLayout.current, playback.playing, playback.url)
    if (window.pinned) {
        BindPipActions(activity, webView, playback)
        ConfirmPipResume(activity, webView, playback)
    }
    DisposableEffect(activity, ready, playback.playing, window.pinned) {
        val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        if (ready || window.pinned) params.setActions(activity.remotePipActions(playback.playing))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { activity.setPictureInPictureParams(params.setAutoEnterEnabled(ready).build()) }
            onDispose {
                if (ready) runCatching { activity.setPictureInPictureParams(params.setAutoEnterEnabled(false).build()) }
            }
        } else {
            if (window.pinned) runCatching { activity.setPictureInPictureParams(params.build()) }
            val leave =
                Runnable {
                    if (ready && !activity.isInPictureInPictureMode && !activity.isFinishing) {
                        runCatching { activity.enterPictureInPictureMode(params.build()) }
                    }
                }
            activity.addOnUserLeaveHintListener(leave)
            onDispose { activity.removeOnUserLeaveHintListener(leave) }
        }
    }
    if (window.pinned && !fullscreen) {
        DisposableEffect(webView, playback.session) {
            webView.evaluateJavascript(inlinePipScript(true), null)
            onDispose { webView.evaluateJavascript(inlinePipScript(false), null) }
        }
    }
}

@Composable
internal fun FullscreenVideoSurface(view: View) {
    key(view) {
        AndroidView(
            factory = { context ->
                (view.parent as? ViewGroup)?.removeView(view)
                OffScreenPlaybackFrame(context) { WebVideoBridge.playback.value.isPlaying() }.apply {
                    addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun pictureInPictureLines(
    state: DualSubUiState,
    content: LearningOverlayContent?,
    options: PipCaptions = PipCaptions(),
): List<String> {
    if (state.subtitlesClosedByUser || content == null) return emptyList()
    val above = options.above ?: (state.translationPosition == TranslationPosition.ABOVE)
    val original = content.originalText.takeIf { options.original }
    val translation = content.translatedText.takeIf { options.translation }
    val third = content.thirdText.takeIf { options.third }
    return (if (above) listOfNotNull(translation, third, original) else listOfNotNull(original, translation, third))
        .filter { it.isNotBlank() }
}

@Composable
internal fun PinnedVideo(
    window: VideoWindow,
    state: DualSubUiState,
) {
    if (!window.pinned) return
    val options by rememberPipCaptions()
    Box(Modifier.fillMaxSize()) {
        // Inline video stays in its original AndroidView under this transparent caption layer.
        window.fullscreenView?.let { FullscreenVideoSurface(it) }
        val current = state.withCursor(currentPlaybackCursor(state))
        val lines = pictureInPictureLines(current, learningOverlayContent(current), options)
        if (lines.isNotEmpty()) PipText(lines, options)
    }
}

@Composable
private fun BoxScope.PipText(
    lines: List<String>,
    options: PipCaptions,
) {
    val size = 11f * options.size / 100f
    Column(
        Modifier
            .align(if (options.top) Alignment.TopCenter else Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = options.opacity / 100f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        lines.forEach { line ->
            Text(
                line,
                color = Color.White,
                fontSize = size.sp,
                lineHeight = (size + 2).sp,
                textAlign = TextAlign.Center,
                maxLines = if (lines.size > 2) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
