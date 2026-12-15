package com.kienhoang.dualsubreplay.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp

/** Sapphire blue: the corner of the logo's gradient (owner pick 2026-11-21, logo "G"). */
internal val BRAND_SAPPHIRE = Color(0xFF0F52BA)

/** Where the sapphire is half blended into the accent, as a share of the gradient's reach. */
private const val SAPPHIRE_MIDPOINT = 0.45f
private const val SAPPHIRE_MIDPOINT_MIX = 0.55f

/** How far the sapphire corner reaches, as a share of the shape's longer side, unless a use says otherwise. */
internal const val BRAND_DEFAULT_REACH = 0.9f

/**
 * The sapphire corner for the accent in use. Only the default cyan accent gets the gradient, so a
 * colour the person picked in Settings stays exactly that colour (owner pick 2026-11-21).
 */
internal val LocalBrandCorner = staticCompositionLocalOf<Color?> { null }

/** The logo's colours: the accent leads, with [corner] fading in from the bottom-left corner. */
@Immutable
internal data class BrandColors(
    val accent: Color,
    val corner: Color?,
) {
    /**
     * A brush that sizes itself to what it fills: the sapphire reaches [reachFraction] of the longer side
     * from the bottom-left corner, but never more than [maxReachInHeights] times the height.
     */
    fun brush(
        reachFraction: Float = BRAND_DEFAULT_REACH,
        maxReachInHeights: Float = Float.MAX_VALUE,
    ): Brush = if (corner == null) SolidColor(accent) else BrandBrush(accent, corner, reachFraction, maxReachInHeights)
}

/** The gradient itself; see [BrandColors.brush]. */
internal data class BrandBrush(
    val accent: Color,
    val corner: Color,
    val reachFraction: Float,
    val maxReachInHeights: Float,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        RadialGradientShader(
            center = Offset(0f, size.height),
            radius = brandReach(size, reachFraction, maxReachInHeights),
            colors = listOf(corner, lerp(corner, accent, SAPPHIRE_MIDPOINT_MIX), accent),
            colorStops = listOf(0f, SAPPHIRE_MIDPOINT, 1f),
        )
}

/** The sapphire's reach in pixels for an area of [size]; at least one pixel, so a shader can always be made. */
internal fun brandReach(
    size: Size,
    reachFraction: Float,
    maxReachInHeights: Float,
): Float = minOf(maxOf(size.width, size.height) * reachFraction, size.height * maxReachInHeights).coerceAtLeast(1f)

/** Sapphire lifted so small text stays readable on the dark theme (owner pick 2026-12-15). */
internal val BRAND_SAPPHIRE_TEXT = Color(0xFF8FB4F2)

/** How strongly the sapphire tints a selected row's fill from its bottom-left corner. */
private const val SELECTED_ROW_SAPPHIRE = 0.55f

/** How strongly it tints a filled button; softer than the logo, so the button's dark label stays at 4.5:1 or more. */
internal const val BUTTON_SAPPHIRE = 0.6f

/** [fill] with the sapphire fading in from the bottom-left, mixed in at [strength] at the corner itself. */
internal fun sapphireCornerBrush(
    fill: Color,
    strength: Float,
    maxReachInHeights: Float = Float.MAX_VALUE,
): Brush = BrandBrush(fill, lerp(fill, BRAND_SAPPHIRE, strength), BRAND_DEFAULT_REACH, maxReachInHeights)

/**
 * True in the logo-matched theme (Ocean) with the default accent: selected rows get the logo's
 * sapphire corner and small labels turn sapphire. Every other theme keeps flat fills.
 */
internal val LocalLogoTouches = staticCompositionLocalOf { false }

/** A selected row's fill: [fill] with the sapphire fading in from the bottom-left in the logo theme, else flat. */
@Composable
internal fun selectedRowBrush(fill: Color): Brush =
    if (LocalLogoTouches.current) {
        sapphireCornerBrush(fill, SELECTED_ROW_SAPPHIRE)
    } else {
        SolidColor(fill)
    }

/**
 * The colour of a small accent label: sapphire in the logo theme, else the accent. On a selected row
 * the sapphire would be too faint against the row's own blue, so there it takes the row's text colour.
 */
@Composable
internal fun accentLabelColor(onSelectedRow: Boolean = false): Color =
    when {
        !LocalLogoTouches.current -> MaterialTheme.colorScheme.primary
        onSelectedRow -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> BRAND_SAPPHIRE_TEXT
    }

/** The brand colours of the theme in use. */
@Composable
internal fun brandColors(): BrandColors = BrandColors(MaterialTheme.colorScheme.primary, LocalBrandCorner.current)

/** Fills [shape] with the logo's gradient. */
internal fun Modifier.brandBackground(
    colors: BrandColors,
    shape: Shape,
    reachFraction: Float = BRAND_DEFAULT_REACH,
): Modifier = background(colors.brush(reachFraction), shape)

/** Paints what is drawn inside (an icon) with the logo's gradient instead of its own tint. */
internal fun Modifier.brandTint(colors: BrandColors): Modifier {
    if (colors.corner == null) return this
    val brush = colors.brush()
    return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(brush, blendMode = BlendMode.SrcIn)
    }
}
