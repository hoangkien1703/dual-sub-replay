package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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

internal fun ComponentActivity.supportsVideoPip(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

internal fun ComponentActivity.enterVideoPip() {
    val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
    val entered = runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)
    if (!entered) Toast.makeText(this, R.string.player_pip_unavailable, Toast.LENGTH_LONG).show()
}

@Composable
internal fun BoxScope.PictureInPictureButton() {
    val enabled by rememberPipButton()
    if (!enabled) return
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return
    if (!remember(activity) { activity.supportsVideoPip() }) return
    IconButton(
        modifier =
            Modifier
                .align(Alignment.CenterEnd)
                .safeDrawingPadding()
                .padding(end = 8.dp)
                .background(Color.Black.copy(alpha = 0.65f), CircleShape),
        onClick = { activity.enterVideoPip() },
    ) {
        Icon(Icons.Default.PictureInPicture, stringResource(R.string.player_picture_in_picture), tint = Color.White)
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
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val view = window.fullscreenView
        val lines =
            if (view != null) {
                FullscreenVideoSurface(view)
                val current = state.withCursor(currentPlaybackCursor(state))
                pictureInPictureLines(current, learningOverlayContent(current), options)
            } else {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer))
                // Settings can exercise native PiP and its caption layout without a loaded video.
                Icon(
                    Icons.Default.PictureInPicture,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center).size(40.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.5f),
                )
                val sample =
                    LearningOverlayContent(
                        originalText = stringResource(R.string.settings_colored_lines_original),
                        translatedText = stringResource(R.string.settings_colored_lines_translation),
                        thirdText = stringResource(R.string.settings_third_line_title),
                        statusText = null,
                    )
                pictureInPictureLines(state.copy(subtitlesClosedByUser = false), sample, options)
            }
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
