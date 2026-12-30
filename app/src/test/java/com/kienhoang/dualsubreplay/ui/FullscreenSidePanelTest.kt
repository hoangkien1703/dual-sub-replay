package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Test

class FullscreenSidePanelTest {
    private val open =
        DualSubUiState(
            activeVideoId = "dQw4w9WgXcQ",
            segments = listOf(SubtitleSegment(0, 0, 1_000, "Hello", "Xin chào")),
        )
    private val closed = open.copy(subtitlePanelVisible = false)

    @Test fun theOpenPanelStaysBesideTheFullscreenVideoAndAClosedOneLeavesTheBubble() {
        assertEquals(FullscreenPanel.SIDE, shown(open))
        assertEquals(FullscreenPanel.BUBBLE, shown(closed))
    }

    @Test fun fullscreenIsTheVideoAloneWhereThePanelHasNoPlaceBesideIt() {
        listOf(open, closed).forEach { state ->
            assertEquals("the box is on", FullscreenPanel.NONE, shown(state, mode = PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY))
            assertEquals("held upright", FullscreenPanel.NONE, shown(state, orientation = Configuration.ORIENTATION_PORTRAIT))
            assertEquals("split view off", FullscreenPanel.NONE, shown(state.copy(landscapeSplitEnabled = false)))
            assertEquals("TV", FullscreenPanel.NONE, shown(state, tvLayout = true))
            assertEquals("not fullscreen", FullscreenPanel.NONE, shown(state, fullscreen = false))
        }
        val nothingToShow = closed.copy(originalVisibility = CaptionVisibility.NEVER, translatedVisibility = CaptionVisibility.NEVER)
        assertEquals("both lines set to Never", FullscreenPanel.NONE, shown(nothingToShow))
    }

    private fun shown(
        state: DualSubUiState,
        fullscreen: Boolean = true,
        tvLayout: Boolean = false,
        orientation: Int = Configuration.ORIENTATION_LANDSCAPE,
        mode: PlayerExperienceMode = PlayerExperienceMode.TRANSCRIPT_PANEL,
    ): FullscreenPanel {
        val panel = state.playerPanel(pinned = false, nativeDialogVisible = false, tvLayout, orientation, mode)
        return state.fullscreenPanel(fullscreen, panel, tvLayout, orientation, mode)
    }
}
