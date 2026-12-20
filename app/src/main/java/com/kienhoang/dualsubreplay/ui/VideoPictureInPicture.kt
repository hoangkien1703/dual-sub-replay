package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying

/** Fullscreen custom view hosted directly in MainActivity so PiP never detaches its SurfaceView. */
internal class FullscreenHost(
    val view: View,
    val webView: WebView,
    val overlay: (@Composable BoxScope.() -> Unit)?,
    val onDismiss: () -> Unit,
)

/** Shared activity-level host state for fullscreen video and picture-in-picture mode. */
internal class VideoWindow {
    var fullscreen by mutableStateOf<FullscreenHost?>(null)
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

private fun pipSourceRectHint(
    webView: WebView,
    fullscreen: Boolean,
    playerFrame: PagePlayerFrame?,
): Rect? {
    if (!webView.isAttachedToWindow || webView.width <= 0 || webView.height <= 0) return null
    val rect = Rect()
    if (!webView.getGlobalVisibleRect(rect) || rect.isEmpty) return null
    if (!fullscreen && playerFrame != null) {
        val bottom = rect.top + (rect.height() * playerFrame.bottomFraction).toInt()
        if (bottom > rect.top && bottom <= rect.bottom) rect.bottom = bottom
    }
    return rect.takeUnless { it.isEmpty }
}

private fun buildPipParams(
    activity: ComponentActivity,
    ready: Boolean,
    playing: Boolean,
    pinned: Boolean,
    sourceRect: Rect?,
): PictureInPictureParams {
    val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
    if (ready || pinned) builder.setActions(activity.remotePipActions(playing))
    sourceRect?.let { builder.setSourceRectHint(it) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(ready)
        builder.setSeamlessResizeEnabled(false)
    }
    return builder.build()
}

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
    val playerFrame by youtubePlayerFrame.collectAsStateWithLifecycle()
    val ready = canAutoPip(enabled, LocalTvLayout.current, playback.playing, playback.url)
    if (window.pinned) {
        BindPipActions(activity, webView, playback)
        ConfirmPipResume(activity, webView, playback, fullscreen)
        DisposableEffect(webView, playback.session) {
            webView.evaluateJavascript(PIP_DIAGNOSTIC_INSTALL_SCRIPT, null)
            onDispose { }
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LaunchedEffect(activity, ready, playback.playing, window.pinned, fullscreen, playerFrame) {
            val sourceRect = pipSourceRectHint(webView, fullscreen, playerFrame)
            runCatching {
                activity.setPictureInPictureParams(buildPipParams(activity, ready, playback.playing, window.pinned, sourceRect))
            }
        }
        DisposableEffect(activity) {
            onDispose {
                val off = PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
                runCatching { activity.setPictureInPictureParams(off) }
            }
        }
    } else {
        DisposableEffect(activity, ready, playback.playing, window.pinned, fullscreen, playerFrame) {
            val sourceRect = pipSourceRectHint(webView, fullscreen, playerFrame)
            val params = buildPipParams(activity, ready, playback.playing, window.pinned, sourceRect)
            if (window.pinned) runCatching { activity.setPictureInPictureParams(params) }
            val leave =
                Runnable {
                    if (ready && !activity.isInPictureInPictureMode && !activity.isFinishing) {
                        runCatching { activity.enterPictureInPictureMode(params) }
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

/**
 * Hosts Chromium's fullscreen custom view and PiP caption overlay in MainActivity's root Box.
 * Keeping fullscreen here instead of a Dialog avoids detaching its SurfaceView on PiP entry.
 */
@Composable
internal fun FullscreenAndPipHost(
    window: VideoWindow,
    state: DualSubUiState,
) {
    val fullscreen = window.fullscreen
    val legacyView = window.fullscreenView
    if (fullscreen == null && !window.pinned) return
    val options by rememberPipCaptions()
    Box(Modifier.fillMaxSize()) {
        if (fullscreen != null) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                FullscreenVideoSurface(fullscreen.view)
                if (!window.pinned) {
                    BackHandler { fullscreen.onDismiss() }
                    RemeasureFullscreenInsets(fullscreenView = fullscreen.view, webView = fullscreen.webView)
                    fullscreen.overlay?.invoke(this)
                }
            }
        } else if (window.pinned) {
            legacyView?.let { FullscreenVideoSurface(it) }
        }
        if (window.pinned) {
            val current = state.withCursor(currentPlaybackCursor(state))
            val lines = pictureInPictureLines(current, learningOverlayContent(current), options)
            if (lines.isNotEmpty()) PipText(lines, options)
        }
    }
}

@Composable
internal fun PinnedVideo(
    window: VideoWindow,
    state: DualSubUiState,
) = FullscreenAndPipHost(window, state)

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
