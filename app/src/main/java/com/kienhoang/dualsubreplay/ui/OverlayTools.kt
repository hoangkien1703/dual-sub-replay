package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.IconButton

/**
 * Separate from the caption row so showing the tools never rewraps a line or moves Next. [color] is the
 * subtitle box's own color made a little more solid ([overlayToolsColor]), so the pill follows the app
 * theme with the box instead of keeping a fixed dark gray.
 */
@Composable
internal fun OverlayTools(
    visible: Boolean,
    onSettings: () -> Unit,
    onClose: () -> Unit,
    color: Color,
) {
    val transition = updateTransition(visible, label = "overlay tools")
    val reveal = transition.animateFloat({ tween(if (targetState) 160 else 110) }) { if (it) 1f else 0f }
    if (!visible && !transition.currentState) return

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing
    val edges =
        IntRect(
            safe.getLeft(density, direction),
            safe.getTop(density),
            safe.getRight(density, direction),
            safe.getBottom(density),
        )
    val gap = with(density) { 6.dp.roundToPx() }
    Popup(
        popupPositionProvider = remember(gap, edges) { OverlayToolsPosition(gap, edges) },
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = CircleShape,
            color = color,
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            modifier =
                Modifier.testTag(OVERLAY_TOOLS_TAG).graphicsLayer {
                    alpha = reveal.value
                    scaleX = 0.94f + 0.06f * alpha
                    scaleY = scaleX
                },
        ) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSettings, enabled = visible, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.player_dual_subtitle_settings))
                }
                VerticalDivider(Modifier.height(18.dp), color = Color.White.copy(alpha = 0.24f))
                IconButton(onClick = onClose, enabled = visible, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.player_hide_dual_subtitles))
                }
            }
        }
    }
}

/** The settings pill's color for a subtitle box of [box]: the same shade, nearly solid so its icons stay clear over video. */
internal fun overlayToolsColor(box: Color): Color = box.copy(alpha = maxOf(box.alpha, OVERLAY_TOOLS_ALPHA))

internal const val OVERLAY_TOOLS_TAG = "overlay_tools"
private const val OVERLAY_TOOLS_ALPHA = 0.93f

/** Center on the actual dragged box, using the other side near the bottom of the video. */
internal class OverlayToolsPosition(
    private val gap: Int,
    private val insets: IntRect,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = windowSize.width - insets.right - popupContentSize.width
        val maxY = windowSize.height - insets.bottom - popupContentSize.height
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = if (below <= maxY || (above < insets.top && below - maxY < insets.top - above)) below else above
        return IntOffset(
            (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(insets.left, maxX.coerceAtLeast(insets.left)),
            y.coerceIn(insets.top, maxY.coerceAtLeast(insets.top)),
        )
    }
}
