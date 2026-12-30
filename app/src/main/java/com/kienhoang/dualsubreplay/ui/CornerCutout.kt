package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat

/** A camera hole's bounds in window pixels (Android's display cutout rectangles). */
internal data class CutoutBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/** Room to leave above and beside a top-corner button, in pixels. */
internal data class CornerRoom(
    val top: Int = 0,
    val side: Int = 0,
)

/**
 * How far a button in the top-left ([left]) or top-right corner moves so that no camera hole covers
 * it (owner question 2026-11-28). The app hides the status bar, so the top bar starts at the very
 * top of the screen. A hole that overlaps the button's [buttonWidthPx] by [buttonHeightPx] corner
 * moves it below the hole, or beside it when the hole sits on that side edge (a phone held sideways).
 * A camera in the middle of the top edge moves nothing, so most phones keep the bar as it is.
 */
internal fun cornerRoom(
    cutouts: List<CutoutBox>,
    left: Boolean,
    windowWidthPx: Int,
    buttonWidthPx: Int,
    buttonHeightPx: Int,
): CornerRoom {
    val boxLeft = if (left) 0 else windowWidthPx - buttonWidthPx
    val boxRight = if (left) buttonWidthPx else windowWidthPx
    var top = 0
    var side = 0
    cutouts
        .filter { it.left < boxRight && it.right > boxLeft && it.top < buttonHeightPx && it.bottom > 0 }
        .forEach { hole ->
            val onSideEdge = if (left) hole.left <= 0 else hole.right >= windowWidthPx
            if (onSideEdge && hole.bottom - hole.top > hole.right - hole.left) {
                side = maxOf(side, if (left) hole.right else windowWidthPx - hole.left)
            } else {
                top = maxOf(top, hole.bottom)
            }
        }
    return CornerRoom(top, side)
}

/** Room for the top bar's two corner buttons: [top] is shared, the sides are each button's own. */
internal data class TopBarRoom(
    val top: Int = 0,
    val left: Int = 0,
    val right: Int = 0,
)

/**
 * [cornerRoom] for both buttons. A hole over one of them moves both down, so they stay on one line: moving only the
 * covered one left the AI button lower than the menu (a user's report, 2026-12-30). The bar is no taller for it.
 */
internal fun topBarRoom(
    cutouts: List<CutoutBox>,
    windowWidthPx: Int,
    buttonWidthPx: Int,
    buttonHeightPx: Int,
): TopBarRoom {
    val left = cornerRoom(cutouts, left = true, windowWidthPx, buttonWidthPx, buttonHeightPx)
    val right = cornerRoom(cutouts, left = false, windowWidthPx, buttonWidthPx, buttonHeightPx)
    return TopBarRoom(top = maxOf(left.top, right.top), left = left.side, right = right.side)
}

/** The screen's camera holes, asked again when the phone turns or the window changes. */
@Composable
internal fun rememberCutoutBoxes(): List<CutoutBox> {
    val view = LocalView.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutoutInsets = WindowInsets.displayCutout
    val insetKey =
        listOf(
            cutoutInsets.getTop(density),
            cutoutInsets.getLeft(density, direction),
            cutoutInsets.getRight(density, direction),
        )
    return remember(view, insetKey, view.width) {
        ViewCompat
            .getRootWindowInsets(view)
            ?.displayCutout
            ?.boundingRects
            .orEmpty()
            .map { CutoutBox(it.left, it.top, it.right, it.bottom) }
    }
}

/**
 * The top bar's row: the menu at the start and the AI button at the end, on one line and clear of [cutouts]; see
 * [topBarRoom]. [behind] runs across the whole bar on that same line, under the two buttons.
 */
@Composable
internal fun TopBarCorners(
    cutouts: List<CutoutBox>,
    modifier: Modifier = Modifier,
    behind: @Composable () -> Unit = {},
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    val windowWidth = LocalView.current.rootView.width
    val density = LocalDensity.current
    val room =
        with(density) {
            topBarRoom(cutouts, windowWidth, TOP_BAR_BUTTON_WIDTH.roundToPx(), TOP_BAR_BUTTON_HEIGHT.roundToPx())
        }
    val sides = with(density) { PaddingValues.Absolute(left = room.left.toDp(), right = room.right.toDp()) }
    Box(modifier.fillMaxWidth().padding(top = with(density) { room.top.toDp() })) {
        behind()
        Row(Modifier.fillMaxWidth().padding(sides)) {
            start()
            Spacer(Modifier.weight(1f))
            end()
        }
    }
}
