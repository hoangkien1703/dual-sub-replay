package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier

/** Where the subtitle panel is in the app window. */
internal enum class PlayerPanel { NONE, SIDE, OVER_VIDEO, BUBBLE }

/** What fullscreen shows of the panel when the subtitle box is off there. */
internal enum class FullscreenPanel { NONE, SIDE, BUBBLE }

/**
 * Fullscreen with the subtitle box off keeps the panel beside the video, as landscape does (owner pick
 * 2026-12-30). A closed panel leaves the dimmed bubble. Held upright, with Landscape split view off, or on a
 * TV, fullscreen stays the video alone.
 */
internal fun DualSubUiState.fullscreenPanel(
    fullscreen: Boolean,
    panel: PlayerPanel,
    tvLayout: Boolean,
    orientation: Int,
    mode: PlayerExperienceMode,
): FullscreenPanel {
    val fits = fullscreen && !tvLayout && landscapeSplitEnabled && orientation == Configuration.ORIENTATION_LANDSCAPE
    return when {
        !fits || mode != PlayerExperienceMode.TRANSCRIPT_PANEL -> FullscreenPanel.NONE
        panel == PlayerPanel.SIDE -> FullscreenPanel.SIDE
        panel == PlayerPanel.BUBBLE && tracksVisible() -> FullscreenPanel.BUBBLE
        else -> FullscreenPanel.NONE
    }
}

/** Brings the closed panel back beside the fullscreen video; dims like the closed box's bubble there. */
@Composable
internal fun FullscreenPanelBubble(
    arrivalPulse: Int,
    onClick: () -> Unit,
) {
    CompositionLocalProvider(LocalBubbleArrivalPulse provides arrivalPulse) {
        MovableSubtitleFab(
            onClick = onClick,
            modifier = Modifier.fillMaxSize(),
            autoDimAfterMillis = 1_000L,
            isFullscreen = true,
        )
    }
}
