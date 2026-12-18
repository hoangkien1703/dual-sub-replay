package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMinimizeMotionTest {
    @Test fun closedOverlayBubbleShowsWheneverUserClosedSubtitlesAndBubbleIsAllowed() {
        assertTrue(shouldShowClosedOverlayBubble(subtitlesClosedByUser = true, isFullscreen = true, showClosedBubble = false))
        assertTrue(shouldShowClosedOverlayBubble(subtitlesClosedByUser = true, isFullscreen = false, showClosedBubble = true))
        assertFalse(shouldShowClosedOverlayBubble(subtitlesClosedByUser = true, isFullscreen = false, showClosedBubble = false))
        assertFalse(shouldShowClosedOverlayBubble(subtitlesClosedByUser = false, isFullscreen = true, showClosedBubble = true))
    }

    @Test fun bubbleTargetCenterMatchesControlOffsetPlusHalfBubble() {
        val spec =
            BubbleTargetSpec(
                parentWidthPx = 400,
                parentHeightPx = 800,
                bubbleSizePx = 40,
                marginPx = 16,
                horizontalPosition = 1f,
                verticalPosition = 0.72f,
            )
        val (centerX, centerY) = bubbleTargetCenterPx(spec)
        val expectedX = controlOffsetPx(1f, 400, 40, 16) + 20f
        val expectedY = controlOffsetPx(0.72f, 800, 40, 16) + 20f
        assertEquals(expectedX, centerX, 0.001f)
        assertEquals(expectedY, centerY, 0.001f)
    }

    @Test fun minimizeTransformStartsAtIdentityAndLandsCenteredOnBubble() {
        val source =
            MinimizeSourceBounds(
                centerX = 200f,
                centerY = 600f,
                widthPx = 400,
                heightPx = 360,
                parentWidthPx = 400,
                parentHeightPx = 800,
            )
        val target = 364f to 560f

        val start = subtitleMinimizeTransform(0f, source, target, bubbleSizePx = 40)
        assertEquals(1f, start.scale, 0.0001f)
        assertEquals(0f, start.translationX, 0.0001f)
        assertEquals(0f, start.translationY, 0.0001f)
        assertEquals(1f, start.alpha, 0.0001f)

        val mid = subtitleMinimizeTransform(0.5f, source, target, bubbleSizePx = 40)
        assertTrue(mid.scale in 0.4f..0.7f)
        assertEquals((target.first - source.centerX) * 0.5f, mid.translationX, 0.001f)
        assertEquals((target.second - source.centerY) * 0.5f, mid.translationY, 0.001f)
        assertEquals(1f, mid.alpha, 0.0001f)

        val end = subtitleMinimizeTransform(1f, source, target, bubbleSizePx = 40)
        assertEquals(0.14f, end.scale, 0.001f)
        assertEquals(target.first, source.centerX + end.translationX, 0.001f)
        assertEquals(target.second, source.centerY + end.translationY, 0.001f)
        assertEquals(0.15f, end.alpha, 0.001f)
    }

    @Test fun minimizeTransformClampsOutOfRangeProgressAndSmallSources() {
        val small =
            MinimizeSourceBounds(
                centerX = 100f,
                centerY = 100f,
                widthPx = 80,
                heightPx = 40,
                parentWidthPx = 400,
                parentHeightPx = 800,
            )
        val target = 364f to 560f
        assertEquals(1f, subtitleMinimizeTransform(-0.5f, small, target, bubbleSizePx = 40).scale, 0.0001f)
        val over = subtitleMinimizeTransform(1.5f, small, target, bubbleSizePx = 40)
        assertEquals(0.40f, over.scale, 0.001f)
        assertEquals(0.15f, over.alpha, 0.001f)
    }
}
