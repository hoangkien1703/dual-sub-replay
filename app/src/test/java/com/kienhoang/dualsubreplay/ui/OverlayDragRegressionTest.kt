package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayDragRegressionTest {
    @Test
    fun toolsFollowTheBoxAndAvoidEdgesAndInsets() {
        val position = OverlayToolsPosition(gap = 6, insets = IntRect(10, 20, 15, 30))

        fun tools(
            anchor: IntRect,
            direction: LayoutDirection = LayoutDirection.Ltr,
        ) = position.calculatePosition(anchor, IntSize(400, 300), direction, IntSize(100, 48))

        assertEquals(IntOffset(150, 106), tools(IntRect(50, 25, 350, 100)))
        assertEquals(IntOffset(10, 146), tools(IntRect(0, 200, 60, 260)))
        assertEquals(IntOffset(285, 106), tools(IntRect(340, 25, 400, 100), LayoutDirection.Rtl))
        // Neither side fits. Use the side that hides less of the box.
        assertEquals(IntOffset(150, 20), tools(IntRect(20, 65, 380, 260)))
        assertEquals(IntOffset(150, 222), tools(IntRect(20, 25, 380, 245)))
    }

    @Test
    fun horizontalOverlayDragTracksFingerOneToOne() {
        val parentWidthPx = 1_000
        val overlayWidthPx = 400
        val fingerDeltaPx = 60f
        val travelPx = (parentWidthPx - overlayWidthPx).toFloat()
        val startPosition = 0.5f

        val newPosition = normalizeOverlayHorizontalPosition(
            startPosition + fingerDeltaPx / travelPx,
        )
        val startShiftPx = overlayHorizontalShiftPx(
            overlayHorizontalShiftFraction(startPosition),
            parentWidthPx,
            overlayWidthPx,
        )
        val endShiftPx = overlayHorizontalShiftPx(
            overlayHorizontalShiftFraction(newPosition),
            parentWidthPx,
            overlayWidthPx,
        )

        assertEquals(fingerDeltaPx.toInt(), endShiftPx - startShiftPx)
    }

    @Test
    fun fullscreenLinesFitTheTextUpToMostOfTheScreen() {
        // A 900dp-wide landscape phone: 80% is 720dp, minus the box's side padding.
        assertEquals(692, fullscreenOverlayTextMaxWidthDp(900))
        // Very wide screens keep the regular 720dp cap.
        assertEquals(692, fullscreenOverlayTextMaxWidthDp(2000))
    }
}
