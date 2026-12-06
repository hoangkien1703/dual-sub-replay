package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsOverlayTest {
    @Test
    fun onlyShortsPagesCountAsShorts() {
        assertTrue(isShortsPageUrl("https://m.youtube.com/shorts/yjsAuMiLc_A"))
        assertTrue(isShortsPageUrl("https://www.youtube.com/shorts/yjsAuMiLc_A?feature=share"))
        assertFalse(isShortsPageUrl("https://m.youtube.com/watch?v=yjsAuMiLc_A"))
        assertFalse(isShortsPageUrl("https://m.youtube.com/"))
        // The Shorts shelf link on a channel is not a Short playing.
        assertFalse(isShortsPageUrl("https://m.youtube.com/@someone/shorts"))
        assertFalse(isShortsPageUrl("https://example.com/shorts/yjsAuMiLc_A"))
        assertFalse(isShortsPageUrl("https://www.bilibili.com/shorts/abc"))
        assertFalse(isShortsPageUrl(null))
        assertFalse(isShortsPageUrl("not a url"))
    }

    @Test
    fun shortsUseTheOverlayOnlyWhenThePanelIsChosenAndTheSwitchIsOn() {
        val short = "https://m.youtube.com/shorts/yjsAuMiLc_A"
        assertTrue(shouldUseAutomaticShortsOverlay(PlayerExperienceMode.TRANSCRIPT_PANEL, autoShorts = true, url = short))
        assertFalse(shouldUseAutomaticShortsOverlay(PlayerExperienceMode.TRANSCRIPT_PANEL, autoShorts = false, url = short))
        // Overlay picked already: nothing automatic to undo later.
        assertFalse(shouldUseAutomaticShortsOverlay(PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY, autoShorts = true, url = short))
        assertFalse(
            shouldUseAutomaticShortsOverlay(
                PlayerExperienceMode.TRANSCRIPT_PANEL,
                autoShorts = true,
                url = "https://m.youtube.com/watch?v=yjsAuMiLc_A",
            ),
        )
    }

    @Test
    fun theBoxOutsideFullscreenFitsItsTextUpToItsOldWidth() {
        // A 400dp-wide phone: 90% is 360dp, minus the box's side padding.
        assertEquals(332, fullscreenOverlayTextMaxWidthDp(400, actionsVisible = false, widthFraction = OVERLAY_MAX_WIDTH_FRACTION))
        // Previous and Next take their room beside the line.
        assertEquals(
            244,
            fullscreenOverlayTextMaxWidthDp(
                400,
                actionsVisible = false,
                lineButtonsVisible = true,
                widthFraction = OVERLAY_MAX_WIDTH_FRACTION,
            ),
        )
    }
}
