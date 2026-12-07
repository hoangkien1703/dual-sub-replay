package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import kotlin.math.roundToInt

private const val SHIELD_BORDER_ALPHA = 0.55f
private const val BADGE_SURFACE_ALPHA = 0.92f

/**
 * Whether the transparent bottom touch-lock shield applies right now (lion737, Discussion #259,
 * 2026-12-06): portrait mode with a regular watch video when the transcript panel is not already
 * covering YouTube's title, comments and recommended videos below the player.
 */
internal fun shouldShowBottomTouchLock(
    enabled: Boolean,
    orientation: Int,
    hasActiveVideo: Boolean,
    isFullscreen: Boolean,
    isShorts: Boolean,
    tvLayout: Boolean,
    nativeDialogVisible: Boolean,
    panelCoveringBottom: Boolean,
): Boolean =
    enabled &&
        orientation == Configuration.ORIENTATION_PORTRAIT &&
        hasActiveVideo &&
        !isFullscreen &&
        !isShorts &&
        !tvLayout &&
        !nativeDialogVisible &&
        !panelCoveringBottom

/**
 * Wires the portrait touch-lock shield inside `DualSubExperience` so it resets to locked whenever
 * the user turns the setting on and stays out of `DualSubExperience`'s complexity budget.
 */
@Composable
internal fun BoxScope.PortraitBottomTouchLockLayer(
    enabled: Boolean,
    orientation: Int,
    hasActiveVideo: Boolean,
    browserUrl: String?,
    tvLayout: Boolean,
    nativeDialogVisible: Boolean,
    panelCoveringBottom: Boolean,
    playerFrame: PagePlayerFrame?,
) {
    val youtubeFullscreen by youtubeFullscreenActive.collectAsStateWithLifecycle()
    var locked by remember { mutableStateOf(true) }
    LaunchedEffect(enabled) {
        if (enabled) locked = true
    }
    if (
        shouldShowBottomTouchLock(
            enabled = enabled,
            orientation = orientation,
            hasActiveVideo = hasActiveVideo,
            isFullscreen = youtubeFullscreen,
            isShorts = isShortsPageUrl(browserUrl),
            tvLayout = tvLayout,
            nativeDialogVisible = nativeDialogVisible,
            panelCoveringBottom = panelCoveringBottom,
        )
    ) {
        PortraitBottomTouchLock(
            playerFrame = playerFrame,
            locked = locked,
            onLockedChange = { locked = it },
        )
    }
}

/**
 * Transparent touch-absorbing overlay over YouTube's area below the portrait player.
 *
 * Consumes pointer events in the default `Main` pass so taps never activate YouTube recommendations
 * or links underneath, while `clearPhraseSelectionOnTapElsewhere` on the root `Initial` pass still
 * dismisses the word tap bar and resumes playback. Sits beneath `LearningSubtitleOverlay` so
 * dragged floating subtitles remain interactive on top of the shield.
 */
@Composable
internal fun BoxScope.PortraitBottomTouchLock(
    playerFrame: PagePlayerFrame?,
    locked: Boolean,
    onLockedChange: (Boolean) -> Unit,
) {
    BoxWithConstraints(Modifier.matchParentSize()) {
        val density = LocalDensity.current
        val availableHeightPx = constraints.maxHeight.toFloat()
        val topPx =
            fittedPortraitPanelTopPx(
                availableWidthPx = constraints.maxWidth.toFloat(),
                availableHeightPx = availableHeightPx,
                playerFrame = playerFrame,
                estimatedHeaderHeightPx = with(density) { YOUTUBE_MOBILE_HEADER_HEIGHT_DP.dp.toPx() },
            )
        val shieldHeightPx = (availableHeightPx - topPx).coerceAtLeast(0f)
        if (shieldHeightPx <= 0f) return@BoxWithConstraints

        if (locked) {
            BottomTouchLockShield(
                topPx = topPx.roundToInt(),
                heightDp = with(density) { shieldHeightPx.toDp() },
                onUnlock = { onLockedChange(false) },
            )
        } else {
            BottomTouchLockRestorePill(onLock = { onLockedChange(true) })
        }
    }
}

@Composable
private fun BoxScope.BottomTouchLockShield(
    topPx: Int,
    heightDp: Dp,
    onUnlock: () -> Unit,
) {
    val shieldShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    Box(
        modifier =
            Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, topPx) }
                .fillMaxWidth()
                .height(heightDp)
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = SHIELD_BORDER_ALPHA),
                    shape = shieldShape,
                ).testTag("bottom_touch_lock_shield"),
    ) {
        // Drawn behind the unlock badge so pointer consumption never cancels taps on the ✕ button.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                },
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = BADGE_SURFACE_ALPHA),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.study_bottom_touch_lock_active),
                    style = MaterialTheme.typography.labelMedium,
                )
                IconButton(
                    onClick = onUnlock,
                    modifier = Modifier.size(32.dp).testTag("bottom_touch_lock_hide"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.study_bottom_touch_lock_hide),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.BottomTouchLockRestorePill(onLock: () -> Unit) {
    val restoreLabel = stringResource(R.string.study_bottom_touch_lock_restore)
    Surface(
        onClick = onLock,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = BADGE_SURFACE_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .semantics { contentDescription = restoreLabel }
                .testTag("bottom_touch_lock_restore"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.LockOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.study_bottom_touch_lock_active),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
