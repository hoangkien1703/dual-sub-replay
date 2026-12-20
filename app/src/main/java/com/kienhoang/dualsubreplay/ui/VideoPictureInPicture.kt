package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.VideoView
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
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import java.util.Locale

private const val DEFAULT_PIP_ASPECT_WIDTH = 16
private const val DEFAULT_PIP_ASPECT_HEIGHT = 9
private const val MIN_PIP_ASPECT_RATIO = 0.42f
private const val MAX_PIP_ASPECT_RATIO = 2.39f
private const val ASPECT_SCALE = 100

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

/** True for general http/https web pages that are not YouTube (YouTube mobile web pauses PiP playback). */
internal fun isSupportedWebPipUrl(url: String): Boolean {
    if (!isWebBrowserUrl(url) || isYouTubeWebUrl(url)) return false
    val host = webBrowserDisplayHost(url).lowercase(Locale.US)
    return host != "youtu.be" && !host.endsWith(".youtu.be")
}

/** PiP is scoped to supported non-YouTube sources; YouTube mobile web enforces pause on PiP entry. */
internal fun canAutoPip(
    enabled: Boolean,
    tv: Boolean,
    playing: Boolean,
    url: String,
): Boolean = enabled && !tv && playing && isSupportedWebPipUrl(url)

/** Local Explore videos play in native VideoView and support Android PiP directly. */
internal fun canLocalVideoPip(
    enabled: Boolean,
    tv: Boolean,
    playing: Boolean,
): Boolean = enabled && !tv && playing

/** General Web Browser videos support Android PiP on non-YouTube http/https pages. */
internal fun canWebVideoPip(
    enabled: Boolean,
    tv: Boolean,
    hasVideo: Boolean,
    paused: Boolean,
    url: String,
): Boolean = enabled && !tv && hasVideo && !paused && isSupportedWebPipUrl(url)

/** Clamps video dimensions to Android's valid PiP aspect ratio bounds (0.42..2.39) as (num, den). */
internal fun clampedPipAspectRatio(
    width: Int,
    height: Int,
): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return DEFAULT_PIP_ASPECT_WIDTH to DEFAULT_PIP_ASPECT_HEIGHT
    val ratio = width.toFloat() / height.toFloat()
    val clamped = ratio.coerceIn(MIN_PIP_ASPECT_RATIO, MAX_PIP_ASPECT_RATIO)
    return (clamped * ASPECT_SCALE).toInt().coerceAtLeast(1) to ASPECT_SCALE
}

/** Builds a [Rational] clamped to Android's valid PiP aspect ratio bounds (0.42..2.39). */
internal fun pipAspectRatio(
    width: Int,
    height: Int,
): Rational {
    val (numerator, denominator) = clampedPipAspectRatio(width, height)
    return Rational(numerator, denominator)
}

private fun viewSourceRectHint(view: View): Rect? {
    if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return null
    val rect = Rect()
    return rect.takeIf { view.getGlobalVisibleRect(it) && !it.isEmpty }
}

private fun buildSupportedPipParams(
    activity: ComponentActivity,
    ready: Boolean,
    playing: Boolean,
    pinned: Boolean,
    aspectRatio: Rational,
    sourceRect: Rect?,
): PictureInPictureParams {
    val builder = PictureInPictureParams.Builder().setAspectRatio(aspectRatio)
    if (ready || pinned) builder.setActions(activity.remoteSupportedPipActions(playing))
    sourceRect?.let { builder.setSourceRectHint(it) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(ready)
        builder.setSeamlessResizeEnabled(false)
    }
    return builder.build()
}

@Composable
private fun ApplySupportedPipParams(
    activity: ComponentActivity,
    window: VideoWindow,
    ready: Boolean,
    playing: Boolean,
    aspectRatio: Rational,
    sourceView: View,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LaunchedEffect(activity, ready, playing, window.pinned, aspectRatio, sourceView) {
            val params = buildSupportedPipParams(activity, ready, playing, window.pinned, aspectRatio, viewSourceRectHint(sourceView))
            runCatching { activity.setPictureInPictureParams(params) }
        }
        DisposableEffect(activity) {
            onDispose {
                val off = PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
                runCatching { activity.setPictureInPictureParams(off) }
            }
        }
    } else {
        DisposableEffect(activity, ready, playing, window.pinned, aspectRatio, sourceView) {
            val params = buildSupportedPipParams(activity, ready, playing, window.pinned, aspectRatio, viewSourceRectHint(sourceView))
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
}

/**
 * YouTube mobile web enforces pause when leaving foreground mode, so YouTube tabs never arm PiP.
 * Keeps auto-enter explicitly disabled while on YouTube so Android does not enter a paused PiP box.
 */
@Composable
internal fun BindAutomaticPip(
    webView: WebView,
    playback: PipPlayback,
    fullscreen: Boolean,
) {
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.supportsVideoPip() }) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LaunchedEffect(activity, webView, playback.url, fullscreen) {
            val off = PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
            runCatching { activity.setPictureInPictureParams(off) }
        }
    }
}

/** Arms Android PiP and Play/Pause controls for local videos playing in Explore's native VideoView. */
@Composable
internal fun BindLocalVideoPip(
    view: VideoView,
    playing: Boolean,
    width: Int,
    height: Int,
    onPlayStateChanged: (Boolean) -> Unit,
) {
    val window = LocalVideoWindow.current ?: return
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.supportsVideoPip() }) return
    val enabled by rememberAutoPip()
    val ready = canLocalVideoPip(enabled, LocalTvLayout.current, playing)
    val aspect = remember(width, height) { pipAspectRatio(width, height) }
    if (window.pinned) {
        BindLocalPipActions(activity, view, onPlayStateChanged)
    }
    ApplySupportedPipParams(activity, window, ready, playing, aspect, view)
}

/** Arms Android PiP and Play/Pause controls for supported non-YouTube web videos. */
@Composable
internal fun BindWebVideoPip(
    webView: WebView,
    hasVideo: Boolean,
    paused: Boolean,
    url: String,
    fullscreen: Boolean,
) {
    val window = LocalVideoWindow.current ?: return
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.supportsVideoPip() }) return
    val enabled by rememberAutoPip()
    val ready = canWebVideoPip(enabled, LocalTvLayout.current, hasVideo, paused, url)
    val aspect = Rational(DEFAULT_PIP_ASPECT_WIDTH, DEFAULT_PIP_ASPECT_HEIGHT)
    if (window.pinned && isSupportedWebPipUrl(url)) {
        BindWebPipActions(activity, webView)
        if (!fullscreen) {
            DisposableEffect(webView, url) {
                webView.evaluateJavascript(inlineWebPipScript(true), null)
                onDispose { webView.evaluateJavascript(inlineWebPipScript(false), null) }
            }
        }
    }
    ApplySupportedPipParams(activity, window, ready, !paused, aspect, webView)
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

/** Formats PiP subtitle lines from a local or web video [SubtitleSegment]. */
internal fun localPipLines(
    state: DualSubUiState,
    segment: SubtitleSegment?,
    options: PipCaptions = PipCaptions(),
): List<String> {
    if (state.subtitlesClosedByUser || segment == null) return emptyList()
    val above = options.above ?: (state.translationPosition == TranslationPosition.ABOVE)
    val original = segment.originalText.takeIf { options.original }
    val translation = segment.translatedText.takeIf { options.translation }
    return (if (above) listOfNotNull(translation, original) else listOfNotNull(original, translation))
        .filter { it.isNotBlank() }
}

/**
 * Hosts fullscreen custom views and PiP caption overlays in MainActivity's root Box.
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
internal fun BoxScope.PipSubtitleOverlay(
    lines: List<String>,
    options: PipCaptions,
) {
    if (lines.isNotEmpty()) PipText(lines, options)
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
