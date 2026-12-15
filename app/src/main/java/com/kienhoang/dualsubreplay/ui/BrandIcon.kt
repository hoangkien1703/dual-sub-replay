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
 * The launcher icon (owner pick 2026-11-21, logo "G") drawn in Compose from the same paths as
 * res/drawable/ic_launcher_background.xml and ic_launcher_foreground.xml, so brand motion can move its parts: the
 * play triangle can pop and a light can pass over it. Units are the icon's 108-unit canvas; a launcher and the
 * system splash show the middle 72. Change the XML and these paths together.
 */

internal const val BRAND_ICON_UNITS = 108f
internal const val BRAND_ICON_VISIBLE_UNITS = 72f
private const val BRAND_ICON_CENTER = 54f

private val BrandCyan = Color(0xFF00C5E5)
private val BrandPlate = Color(0xFF0B1C20)
private val BrandSapphire = Color(0xFF0F52BA)

private val PlatePath: Path by lazy {
    PathParser()
        .parsePathString(
            "M40,37 H68 C73.5,37 78,41.5 78,47 V61 C78,66.5 73.5,71 68,71 H40 C34.5,71 30,66.5 30,61 V47 " +
                "C30,41.5 34.5,37 40,37 Z",
        ).toPath()
}

private val TrianglePath: Path by lazy {
    PathParser()
        .parsePathString(
            "M49,46 C49,44.8 50.3,44.1 51.3,44.7 L62.5,52.7 C63.5,53.3 63.5,54.7 62.5,55.3 L51.3,63.3 " +
                "C50.3,63.9 49,63.2 49,62.0 Z",
        ).toPath()
}

/** The triangle's own centre, so it pops in place. */
private val IconCanvas = Size(BRAND_ICON_UNITS, BRAND_ICON_UNITS)

private val TrianglePivot = Offset(55.5f, 54f)

private val SapphireGlow =
    Brush.radialGradient(
        0f to BrandSapphire,
        0.38f to BrandSapphire.copy(alpha = 0.85f),
        1f to BrandSapphire.copy(alpha = 0f),
        center = Offset(18f, 90f),
        radius = 63f,
    )

/**
 * Draws the icon so that its visible middle is [visibleSize] wide, centred on [center]. Nothing is clipped: clip to
 * a circle or rounded square around it first. [triangleScale] grows or shrinks the play triangle in place.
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
    }) {
        drawRect(BrandCyan, size = IconCanvas)
        drawRect(SapphireGlow, size = IconCanvas)
        drawPath(PlatePath, BrandPlate)
        scale(triangleScale, pivot = TrianglePivot) { drawPath(TrianglePath, BrandCyan) }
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
