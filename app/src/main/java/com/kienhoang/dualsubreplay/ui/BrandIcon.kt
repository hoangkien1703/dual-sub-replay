package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

/*
 * The launcher icon (the Linami logo) drawn in Compose from the same paths as res/drawable/ic_launcher_background.xml
 * and ic_launcher_foreground.xml, so brand motion can move its parts: the play sign can pop and a light can pass over
 * it. Units are the icon's 108-unit canvas; a launcher and the system splash show the middle 72. The paths keep the
 * logo file's own numbers, where that middle is a square of 1224 from (13, 13). Change the XML and these together.
 */

internal const val BRAND_ICON_UNITS = 108f
internal const val BRAND_ICON_VISIBLE_UNITS = 72f
private const val BRAND_ICON_CENTER = 54f

/** One unit of the logo file in icon units, and the icon-unit place of the logo file's (0, 0). */
private const val LOGO_UNIT = BRAND_ICON_VISIBLE_UNITS / 1224f
private const val LOGO_START = 18f - 13f * LOGO_UNIT

private val BrandPlate = Color(0xFF091C1E)

private val PlatePath: Path by lazy {
    PathParser()
        .parsePathString(
            "M384 344 H866 A169 169 0 0 1 1035 513 V737 A169 169 0 0 1 866 906 " +
                "H384 A169 169 0 0 1 215 737 V513 A169 169 0 0 1 384 344 Z",
        ).toPath()
}

/** The play sign: two waves, one over the other. */
private val SignPath: Path by lazy {
    PathParser()
        .parsePathString(
            "M468 586 V494 C468 444 518 411 563 435 L750 548 C780 565 761 614 711 614 C652 614 " +
                "587 539 535 539 C504 539 484 561 468 586 Z M772 561 C816 602 802 647 751 674 L563 " +
                "788 C518 814 463 779 463 728 V664 C463 602 512 558 575 586 C619 606 661 647 706 647 " +
                "C760 647 794 607 772 561 Z",
        ).toPath()
}

/** The whole 108-unit canvas in the logo file's units. */
private val LogoCanvasStart = Offset(-LOGO_START / LOGO_UNIT, -LOGO_START / LOGO_UNIT)
private val LogoCanvas = Size(BRAND_ICON_UNITS / LOGO_UNIT, BRAND_ICON_UNITS / LOGO_UNIT)

/** The play sign's own centre, so it pops in place. */
private val SignPivot = Offset(625f, 617f)

private val OceanGlow =
    Brush.radialGradient(
        0f to Color(0xFF1056B5),
        0.24f to Color(0xFF0E64BF),
        0.48f to Color(0xFF088BD2),
        0.72f to Color(0xFF02B0DF),
        0.93f to Color(0xFF00C4DF),
        1f to Color(0xFF00C6DE),
        center = Offset(99f, 1150f),
        radius = 1080f,
    )

/**
 * Draws the icon so that its visible middle is [visibleSize] wide, centred on [center]. Nothing is clipped: clip to
 * a circle or rounded square around it first. [triangleScale] grows or shrinks the play sign in place.
 */
internal fun DrawScope.drawBrandIcon(
    center: Offset,
    visibleSize: Float,
    triangleScale: Float = 1f,
) {
    val unit = visibleSize / BRAND_ICON_VISIBLE_UNITS
    withTransform({
        translate(left = center.x - BRAND_ICON_CENTER * unit, top = center.y - BRAND_ICON_CENTER * unit)
        scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero)
        translate(left = LOGO_START, top = LOGO_START)
        scale(scaleX = LOGO_UNIT, scaleY = LOGO_UNIT, pivot = Offset.Zero)
    }) {
        drawRect(OceanGlow, topLeft = LogoCanvasStart, size = LogoCanvas)
        drawPath(PlatePath, BrandPlate)
        scale(triangleScale, pivot = SignPivot) { drawPath(SignPath, OceanGlow) }
    }
}

/** The app icon as a rounded tile, like a launcher shows it. Size it with [modifier]. */
@Composable
internal fun BrandLogoTile(
    modifier: Modifier = Modifier,
    triangleScale: () -> Float = { 1f },
) {
    Canvas(modifier.clip(RoundedCornerShape(percent = 24))) {
        drawBrandIcon(center, size.minDimension, triangleScale())
    }
}
