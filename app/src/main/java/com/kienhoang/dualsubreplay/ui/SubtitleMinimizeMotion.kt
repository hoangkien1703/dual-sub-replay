package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * Shrinks a closing subtitle panel or subtitle box directly into the floating DualSub logo bubble so the
 * user's eye follows it to where the bubble lands (owner ask 2026-12-18; spec
 * docs/specs/2026-12-18-subtitle-minimize-bubble.md). Everything runs in graphicsLayer on Compose's frame
 * clock, so Android's "Remove animations" makes it instant and nothing recomposes per frame.
 */

internal const val SUBTITLE_MINIMIZE_MS = 260
internal const val BUBBLE_ARRIVAL_RING_MS = 360
private const val MINIMIZE_RESET_DELAY_MS = 48L
private const val MINIMIZE_MIN_SCALE = 0.14f
private const val MINIMIZE_MAX_SCALE = 0.40f
private const val MINIMIZE_FADE_START = 0.82f
private const val MINIMIZE_END_ALPHA = 0.15f
private const val BUBBLE_ARRIVAL_START_SCALE = 0.62f
private const val BUBBLE_ARRIVAL_RING_GROWTH = 0.85f
private const val BUBBLE_ARRIVAL_RING_ALPHA = 0.55f

/** Geometry needed to locate the collapsed floating subtitle bubble inside its parent container. */
internal data class BubbleTargetSpec(
    val parentWidthPx: Int,
    val parentHeightPx: Int,
    val bubbleSizePx: Int,
    val marginPx: Int,
    val horizontalPosition: Float,
    val verticalPosition: Float,
)

/** Measured position and size of the closing subtitle surface inside the same container as the bubble. */
internal data class MinimizeSourceBounds(
    val centerX: Float,
    val centerY: Float,
    val widthPx: Int,
    val heightPx: Int,
    val parentWidthPx: Int,
    val parentHeightPx: Int,
)

/** Per-frame layer transform while shrinking a subtitle surface into the floating logo bubble. */
internal data class SubtitleMinimizeTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val alpha: Float,
)

/**
 * Overlay mode must still show the closed-subtitles bubble whenever the user closed subtitles and the
 * bubble is allowed, even if captions have no active line or status text yet.
 */
internal fun shouldShowClosedOverlayBubble(
    subtitlesClosedByUser: Boolean,
    isFullscreen: Boolean,
    showClosedBubble: Boolean,
): Boolean = subtitlesClosedByUser && (isFullscreen || showClosedBubble)

/** Exact center pixel of [MovableSubtitleFab] inside its parent, reusing [controlOffsetPx]. */
internal fun bubbleTargetCenterPx(spec: BubbleTargetSpec): Pair<Float, Float> {
    val left = controlOffsetPx(spec.horizontalPosition, spec.parentWidthPx, spec.bubbleSizePx, spec.marginPx)
    val top = controlOffsetPx(spec.verticalPosition, spec.parentHeightPx, spec.bubbleSizePx, spec.marginPx)
    val half = spec.bubbleSizePx / 2f
    return (left + half) to (top + half)
}

/** Computes the scale, translation, and alpha at [progress] (0 = open surface, 1 = landed on the bubble). */
internal fun subtitleMinimizeTransform(
    progress: Float,
    source: MinimizeSourceBounds,
    targetCenter: Pair<Float, Float>,
    bubbleSizePx: Int,
): SubtitleMinimizeTransform {
    val p = progress.coerceIn(0f, 1f)
    if (p == 0f) {
        return SubtitleMinimizeTransform(scale = 1f, translationX = 0f, translationY = 0f, alpha = 1f)
    }
    val longestEdge = maxOf(source.widthPx, source.heightPx).coerceAtLeast(1)
    val targetScale = (bubbleSizePx.toFloat() / longestEdge).coerceIn(MINIMIZE_MIN_SCALE, MINIMIZE_MAX_SCALE)
    val scale = 1f + (targetScale - 1f) * p
    val translationX = (targetCenter.first - source.centerX) * p
    val translationY = (targetCenter.second - source.centerY) * p
    val alpha =
        if (p <= MINIMIZE_FADE_START) {
            1f
        } else {
            val fadeProgress = (p - MINIMIZE_FADE_START) / (1f - MINIMIZE_FADE_START)
            (1f - fadeProgress * (1f - MINIMIZE_END_ALPHA)).coerceIn(MINIMIZE_END_ALPHA, 1f)
        }
    return SubtitleMinimizeTransform(
        scale = scale,
        translationX = translationX,
        translationY = translationY,
        alpha = alpha,
    )
}

/** Holds the one-shot shrink animation state for a subtitle panel or overlay box. */
@Stable
internal class SubtitleMinimizeState(
    internal val bubbleSizePx: Int,
    internal val marginPx: Int,
    private val readNormalizedPosition: () -> Pair<Float, Float>,
) {
    internal val progress = Animatable(0f)
    internal var sourceBounds by mutableStateOf<MinimizeSourceBounds?>(null)
    internal var targetCenter by mutableStateOf<Pair<Float, Float>?>(null)
    private var minimizing = false

    internal fun recordBounds(bounds: MinimizeSourceBounds) {
        if (!minimizing && progress.value == 0f) {
            sourceBounds = bounds
        }
    }

    /** Animates the surface into the floating logo bubble once, then invokes [onFinished]. */
    internal fun minimize(
        scope: CoroutineScope,
        onFinished: () -> Unit,
    ) {
        if (minimizing) return
        minimizing = true
        val bounds = sourceBounds
        if (bounds == null || bounds.parentWidthPx <= 0 || bounds.parentHeightPx <= 0) {
            onFinished()
            return
        }
        val (horizontal, vertical) = readNormalizedPosition()
        targetCenter =
            bubbleTargetCenterPx(
                BubbleTargetSpec(
                    parentWidthPx = bounds.parentWidthPx,
                    parentHeightPx = bounds.parentHeightPx,
                    bubbleSizePx = bubbleSizePx,
                    marginPx = marginPx,
                    horizontalPosition = horizontal,
                    verticalPosition = vertical,
                ),
            )
        scope.launch {
            try {
                progress.animateTo(1f, tween(SUBTITLE_MINIMIZE_MS, easing = Motion.BrandEasing))
                onFinished()
                // Normal callers unmount the panel on the next frame and cancel this scope; if a caller
                // keeps the surface mounted, restore it so it is never left shrunk and invisible.
                delay(MINIMIZE_RESET_DELAY_MS)
                progress.snapTo(0f)
            } finally {
                minimizing = false
            }
        }
    }
}

@Composable
internal fun rememberSubtitleMinimizeState(isFullscreen: Boolean = false): SubtitleMinimizeState {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val bubbleSizePx = with(density) { SUBTITLE_BUBBLE_SIZE.toPx() }.roundToInt()
    val marginPx = with(density) { COLLAPSED_CC_MARGIN_DP.dp.toPx() }.roundToInt()
    val orientation = configuration.orientation
    return remember(preferences, bubbleSizePx, marginPx, isFullscreen, orientation) {
        SubtitleMinimizeState(bubbleSizePx, marginPx) {
            savedBubbleNormalizedPosition(preferences, isFullscreen, orientation)
        }
    }
}

private fun savedBubbleNormalizedPosition(
    preferences: SharedPreferences,
    isFullscreen: Boolean,
    orientation: Int,
): Pair<Float, Float> {
    val rememberPosition = preferences.getBoolean(REMEMBER_OVERLAY_POSITION_PREFERENCE, true)
    val horizontal =
        if (rememberPosition) {
            normalizeControlPosition(
                preferences.getFloat(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE, DEFAULT_COLLAPSED_CC_HORIZONTAL_POSITION),
            )
        } else {
            DEFAULT_COLLAPSED_CC_HORIZONTAL_POSITION
        }
    val rawVertical =
        if (rememberPosition) {
            preferences.getFloat(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE, DEFAULT_COLLAPSED_CC_VERTICAL_POSITION)
        } else {
            DEFAULT_COLLAPSED_CC_VERTICAL_POSITION
        }
    val vertical = collapsedCcVerticalPositionForContext(rawVertical, isFullscreen, orientation)
    return horizontal to vertical
}

/** Measures the closing surface and shrinks it into the floating bubble in the draw/layer phase only. */
internal fun Modifier.subtitleMinimizeEffect(state: SubtitleMinimizeState): Modifier =
    this
        .onGloballyPositioned { coordinates ->
            val parentSize = coordinates.parentLayoutCoordinates?.size ?: return@onGloballyPositioned
            val topLeft = coordinates.positionInParent()
            state.recordBounds(
                MinimizeSourceBounds(
                    centerX = topLeft.x + coordinates.size.width / 2f,
                    centerY = topLeft.y + coordinates.size.height / 2f,
                    widthPx = coordinates.size.width,
                    heightPx = coordinates.size.height,
                    parentWidthPx = parentSize.width,
                    parentHeightPx = parentSize.height,
                ),
            )
        }.graphicsLayer {
            val p = state.progress.value
            val source = state.sourceBounds
            val target = state.targetCenter
            if (p <= 0f || source == null || target == null) return@graphicsLayer
            val transform = subtitleMinimizeTransform(p, source, target, state.bubbleSizePx)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translationX
            translationY = transform.translationY
            alpha = transform.alpha
        }

/** Incremented when the user closes subtitles so [MovableSubtitleFab] plays its one-shot arrival pop and ring. */
internal val LocalBubbleArrivalPulse = compositionLocalOf { 0 }

/**
 * One-shot spring pop and single expanding accent ring on [MovableSubtitleFab] right after the user minimizes
 * subtitles, drawn in layer/draw phase only so playback stays idle once it finishes.
 */
@Composable
internal fun rememberBubbleArrivalEffect(arrivalPulseKey: Int): Modifier {
    val arrivalScale = remember { Animatable(if (arrivalPulseKey > 0) BUBBLE_ARRIVAL_START_SCALE else 1f) }
    val arrivalRing = remember { Animatable(0f) }
    LaunchedEffect(arrivalPulseKey) {
        if (arrivalPulseKey <= 0) return@LaunchedEffect
        arrivalScale.snapTo(BUBBLE_ARRIVAL_START_SCALE)
        arrivalRing.snapTo(0f)
        launch { arrivalScale.animateTo(1f, Motion.pop()) }
        launch {
            arrivalRing.animateTo(1f, tween(BUBBLE_ARRIVAL_RING_MS, easing = Motion.BrandEasing))
            arrivalRing.snapTo(0f)
        }
    }
    val ringColor = MaterialTheme.colorScheme.primary
    return Modifier
        .graphicsLayer {
            val scale = arrivalScale.value
            scaleX = scale
            scaleY = scale
        }.drawBehind {
            val ring = arrivalRing.value
            if (ring > 0f && ring < 1f) {
                val radius = (size.minDimension / 2f) * (1f + BUBBLE_ARRIVAL_RING_GROWTH * ring)
                drawCircle(
                    color = ringColor.copy(alpha = (1f - ring) * BUBBLE_ARRIVAL_RING_ALPHA),
                    radius = radius,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
}
