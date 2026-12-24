package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.brandColors

/**
 * A subtitle row's background and outline, eased in and out as the playing line moves on
 * (spec docs/specs/2026-12-07-motion-and-practice-polish.md) instead of jumping from one row to the next.
 *
 * Boxed lines (the default) have a soft fill and a thin outline; the playing line a brighter fill and the logo's
 * gradient outline (owner pick 2026-11-21). Flat lines (Settings → Colors & theme) draw only the playing
 * line's fill. On a dark theme the playing line's fill sits [PLAYING_FILL_SHARE] of the way from the panel's
 * background to `surfaceContainerHigh` (owner pick 2026-12-15, "the soft background behind the playing line is
 * less brighter"); the Light theme keeps `surfaceContainerHigh`, and so does "Brighter playing line" in settings. The fade is read only while drawing, so the
 * row's text never recomposes for it, and it runs on Compose's animation clock, so "Remove animations" makes it instant.
 *
 * In the transcript, [glide] slides the highlight to the next line: while it moves over row [line], the row draws its
 * part of the moving box instead of its own highlight.
 */
@Composable
internal fun Modifier.subtitleLineSurface(
    active: Boolean,
    boxed: Boolean,
    corner: Dp,
    glide: PlayingLineGlide? = null,
    line: Long = 0L,
): Modifier {
    val playing = animateFloatAsState(if (active) 1f else 0f, tween(SUBTITLE_LINE_FADE_MILLIS), label = "playing_line")
    val colors = MaterialTheme.colorScheme
    val rest = if (boxed) colors.surfaceContainerLow else Color.Transparent
    val playingFill = playingLineFill(colors, appThemeIsLight(), LocalBrightPlayingLine.current)
    val restOutline = SolidColor(colors.outlineVariant)
    val playingOutline =
        brandColors().brush(
            reachFraction = ACTIVE_LINE_SAPPHIRE_WIDTH_SHARE,
            maxReachInHeights = ACTIVE_LINE_SAPPHIRE_MAX_HEIGHTS,
        )
    return drawBehind {
        val radius = CornerRadius(corner.toPx())
        if (rest.alpha > 0f) drawRoundRect(rest, cornerRadius = radius)
        val slice = glide?.over(line)
        if (slice != null) {
            if (boxed) outline(restOutline, REST_OUTLINE_WIDTH.toPx(), corner.toPx(), 1f)
            clipRect(top = 0f, bottom = slice.clipBottom) {
                // The box is its own drawing area, so its gradient and corners move and stretch with it.
                inset(left = 0f, top = slice.top, right = 0f, bottom = size.height - slice.bottom) {
                    drawRoundRect(playingFill, cornerRadius = radius)
                    if (boxed) outline(playingOutline, PLAYING_OUTLINE_WIDTH.toPx(), corner.toPx(), 1f)
                }
            }
            return@drawBehind
        }
        val share = playing.value
        if (share > 0f) drawRoundRect(playingFill, cornerRadius = radius, alpha = share)
        if (boxed) {
            if (share < 1f) outline(restOutline, REST_OUTLINE_WIDTH.toPx(), corner.toPx(), 1f - share)
            if (share > 0f) outline(playingOutline, PLAYING_OUTLINE_WIDTH.toPx(), corner.toPx(), share)
        }
    }
}

/**
 * The playing line's fill: a step dimmer than `surfaceContainerHigh` on dark themes, unchanged on Light and when
 * "Brighter playing line" ([BRIGHT_PLAYING_LINE_PREFERENCE]) is on.
 */
internal fun playingLineFill(
    colors: ColorScheme,
    light: Boolean,
    bright: Boolean = false,
): Color =
    if (light || bright) {
        colors.surfaceContainerHigh
    } else {
        lerp(colors.background, colors.surfaceContainerHigh, PLAYING_FILL_SHARE)
    }

/** A stroke drawn just inside the row's edge, as Material's card border is. */
private fun DrawScope.outline(
    brush: Brush,
    width: Float,
    corner: Float,
    alpha: Float,
) {
    val inset = width / 2f
    val topLeft = Offset(inset, inset)
    val box = Size(size.width - width, size.height - width)
    val radius = CornerRadius((corner - inset).coerceAtLeast(0f))
    drawRoundRect(brush, topLeft, box, radius, alpha, Stroke(width))
}

internal val SUBTITLE_LINE_CORNER = 10.dp
internal const val SUBTITLE_LINE_FADE_MILLIS = 200
private val REST_OUTLINE_WIDTH = 1.dp
private val PLAYING_OUTLINE_WIDTH = 2.dp

/** How far the playing line's fill goes from the panel's background toward `surfaceContainerHigh` on dark themes. */
internal const val PLAYING_FILL_SHARE = 0.55f

/** How far along the playing row's outline the sapphire reaches, as a share of the row's width. */
private const val ACTIVE_LINE_SAPPHIRE_WIDTH_SHARE = 0.45f
private const val ACTIVE_LINE_SAPPHIRE_MAX_HEIGHTS = 2f
