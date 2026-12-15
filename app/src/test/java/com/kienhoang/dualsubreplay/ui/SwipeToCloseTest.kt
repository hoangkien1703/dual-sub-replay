package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe right to left to close the Messages box (owner request 2026-12-15). */
class SwipeToCloseTest {
    private val width = 1000f
    private val density = 3f

    @Test fun shareCountsOnlyALeftwardDrag() {
        assertEquals(0f, swipeCloseShare(0f, width), 0.0001f)
        assertEquals(0.25f, swipeCloseShare(-250f, width), 0.0001f)
        assertEquals(1f, swipeCloseShare(-1500f, width), 0.0001f)
        assertEquals(0f, swipeCloseShare(120f, width), 0.0001f)
        assertEquals(0f, swipeCloseShare(-50f, 0f), 0.0001f)
    }

    @Test fun aLongDragClosesAndAShortSlowOneSpringsBack() {
        assertTrue(swipeClosePasses(-400f, width, 0f, density))
        assertFalse(swipeClosePasses(-200f, width, 0f, density))
    }

    @Test fun aQuickFlickLeftClosesEvenWhenShort() {
        assertTrue(swipeClosePasses(-80f, width, -1.2f * SWIPE_CLOSE_FLING_DP * density, density))
        // A tap-sized wobble is not a flick.
        assertFalse(swipeClosePasses(-20f, width, -1.2f * SWIPE_CLOSE_FLING_DP * density, density))
    }

    @Test fun flickingBackToTheRightKeepsItOpen() {
        assertFalse(swipeClosePasses(-600f, width, 1.2f * SWIPE_CLOSE_FLING_DP * density, density))
    }
}
