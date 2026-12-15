package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * Caption-loading sweep (owner pick 2026-12-15, prototype 3A "Light over placeholder rows";
 * docs/specs/2026-12-15-motion-redesign.md). While a video's captions load, the subtitle panel shows grey rows in
 * the shape of subtitle lines (a longer line over a shorter one, like the two languages), and a soft light crosses
 * them slowly twice, then everything stays still until the captions arrive. It replaced an endless spinner, so it
 * draws less than before: two passes per load, read only while drawing. "Remove animations" keeps the rows still.
 */

/** Sweeps per load; then nothing moves (docs/project/ui-and-motion.md "Brand moments"). */
internal const val LOADING_SWEEP_PASSES = 2
private const val SWEEP_MS = 1900
private const val SWEEP_GAP_MS = 350L
private val SweepEasing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

/** Top and bottom line widths of each placeholder row, as parts of the panel width; repeated to fill it. */
private val ROW_WIDTHS = listOf(0.86f to 0.62f, 0.72f to 0.54f, 0.92f to 0.7f, 0.64f to 0.46f)

private val TOP_LINE = 12.dp
private val BOTTOM_LINE = 10.dp
private val LINE_GAP = 6.dp
private val ROW_GAP = 18.dp
private const val ROW_ALPHA = 0.14f
private const val BOTTOM_ROW_ALPHA = 0.16f
private const val DARK_SHINE_ALPHA = 0.32f
private const val LIGHT_SHINE_ALPHA = 0.28f

/** The band's half width as a part of the panel width, and how far it leans. */
private const val BAND_HALF_WIDTH = 0.28f
private const val BAND_LEAN = 0.35f

/**
 * The loading panel: [message] over placeholder rows. A new [loadKey] (the video being loaded) starts the passes
 * again.
 */
@Composable
internal fun CaptionsLoadingPlaceholder(
    message: String,
    loadKey: Any?,
) {
    val animate = !systemAnimationsOff(LocalContext.current)
    val sweep = remember(loadKey) { Animatable(-1f) }
    LaunchedEffect(loadKey, animate) {
        if (!animate) return@LaunchedEffect
        repeat(LOADING_SWEEP_PASSES) { pass ->
            if (pass > 0) delay(SWEEP_GAP_MS)
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(SWEEP_MS, easing = SweepEasing))
        }
        sweep.snapTo(-1f)
    }
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val topColor = colors.onSurfaceVariant.copy(alpha = ROW_ALPHA)
    val bottomColor = colors.primary.copy(alpha = BOTTOM_ROW_ALPHA)
    val shine = if (dark) Color.White.copy(alpha = DARK_SHINE_ALPHA) else colors.primary.copy(alpha = LIGHT_SHINE_ALPHA)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp).testTag("captions_loading")) {
        Text(message, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            drawPlaceholderRows(topColor, bottomColor)
            val position = sweep.value
            if (position >= 0f) drawSweep(position, shine)
        }
    }
}

private fun DrawScope.drawPlaceholderRows(
    top: Color,
    bottom: Color,
) {
    val radius = CornerRadius(BOTTOM_LINE.toPx() / 2f)
    var y = 0f
    var row = 0
    while (y + TOP_LINE.toPx() + LINE_GAP.toPx() + BOTTOM_LINE.toPx() <= size.height) {
        val (topWidth, bottomWidth) = ROW_WIDTHS[row % ROW_WIDTHS.size]
        drawRoundRect(top, Offset(0f, y), Size(size.width * topWidth, TOP_LINE.toPx()), radius)
        y += TOP_LINE.toPx() + LINE_GAP.toPx()
        drawRoundRect(bottom, Offset(0f, y), Size(size.width * bottomWidth, BOTTOM_LINE.toPx()), radius)
        y += BOTTOM_LINE.toPx() + ROW_GAP.toPx()
        row++
    }
}

/** A soft leaning band of light at [position] (0 = just left of the rows, 1 = just past them), only on the rows. */
private fun DrawScope.drawSweep(
    position: Float,
    shine: Color,
) {
    val half = size.width * BAND_HALF_WIDTH
    val x = -half + (size.width + 2f * half) * position
    val lean = size.height * BAND_LEAN
    drawRect(
        brush =
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to shine,
                1f to Color.Transparent,
                start = Offset(x - half, 0f),
                end = Offset(x + half, lean),
            ),
        blendMode = BlendMode.SrcAtop,
    )
}
