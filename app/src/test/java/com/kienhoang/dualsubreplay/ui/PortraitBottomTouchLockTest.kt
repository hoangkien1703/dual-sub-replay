package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitBottomTouchLockTest {
    @Test
    fun showsOnlyInPortraitWithAnActiveWatchVideoAndNoBottomPanel() {
        assertTrue(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
    }

    @Test
    fun hidesWhenDisabledOrInOtherLayoutsAndStates() {
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = false,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = false,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = true,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = true,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = true,
                nativeDialogVisible = false,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = true,
                panelCoveringBottom = false,
            ),
        )
        assertFalse(
            shouldShowBottomTouchLock(
                enabled = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                hasActiveVideo = true,
                isFullscreen = false,
                isShorts = false,
                tvLayout = false,
                nativeDialogVisible = false,
                panelCoveringBottom = true,
            ),
        )
    }
}
