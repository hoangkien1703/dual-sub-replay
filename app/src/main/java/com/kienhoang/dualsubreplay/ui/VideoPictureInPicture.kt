package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import com.kienhoang.dualsubreplay.ui.theme.IconButton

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

@Composable
internal fun BoxScope.PictureInPictureButton() {
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }) return
    val label = stringResource(R.string.player_picture_in_picture)
    IconButton(
        modifier =
            Modifier
                .align(Alignment.CenterEnd)
                .safeDrawingPadding()
                .padding(end = 8.dp)
                .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                .semantics { contentDescription = label },
        onClick = {
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            val entered = runCatching { activity.enterPictureInPictureMode(params) }.getOrDefault(false)
            if (!entered) Toast.makeText(activity, R.string.player_pip_unavailable, Toast.LENGTH_LONG).show()
        },
    ) {
        Canvas(Modifier.size(24.dp, 18.dp)) {
            drawRect(Color.White, style = Stroke(2.dp.toPx()))
            drawRect(Color.White, Offset(size.width * 0.48f, size.height * 0.45f), Size(size.width * 0.4f, size.height * 0.4f))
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
): List<String> {
    if (state.subtitlesClosedByUser || content == null) return emptyList()
    return subtitleLineOrder(content.originalText, content.translatedText, state.translationPosition)
        .filter { it.isNotBlank() }
}

@Composable
internal fun PinnedVideo(
    window: VideoWindow,
    state: DualSubUiState,
) {
    if (!window.pinned) return
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val view = window.fullscreenView ?: return@Box
        FullscreenVideoSurface(view)
        val current = state.withCursor(currentPlaybackCursor(state))
        val lines = pictureInPictureLines(current, learningOverlayContent(current))
        if (lines.isNotEmpty()) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.7f)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                lines.forEach { line ->
                    Text(
                        line,
                        color = Color.White,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
