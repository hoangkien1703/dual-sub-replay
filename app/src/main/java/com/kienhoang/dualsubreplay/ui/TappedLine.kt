package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput

/*
 * Keeps a word tap from getting lost while the subtitles move with the video: the transcript scrolls to the playing
 * line, and the line on the video changes, both possibly right under the finger
 * (docs/specs/2026-12-28-word-taps-while-lines-move.md).
 */

/** Whether a list of lines is scrolling by itself to follow the video, not because the learner flung it. */
internal class FollowScroll {
    private var scrolls = 0

    val running: Boolean get() = scrolls > 0

    /** Runs [scroll], which moves the list for the video. */
    suspend fun during(scroll: suspend () -> Unit) {
        scrolls++
        try {
            scroll()
        } finally {
            scrolls--
        }
    }
}

/** The list a line sits in, for [tapsDuringFollowScroll]; null outside a list that follows the video. */
internal val LocalFollowScroll = staticCompositionLocalOf<FollowScroll?> { null }

/** Identifies one selectable line, with what may move it under a finger. */
internal class SubtitleLineOwner(
    val hold: TappedLineHold?,
    val scroll: FollowScroll?,
)

/**
 * Taps on a line whose list is scrolling to follow the video. A scrolling list takes every press for itself, to stop
 * under the finger, so the usual tap detector never sees one. The learner aimed at a word, not at stopping the list, so
 * such a tap still counts. In a list the learner flung, a tap only stops it, as everywhere on Android.
 *
 * Must come after the line's other touch handling, so it reads the press before they consume it.
 */
internal fun Modifier.tapsDuringFollowScroll(
    owner: SubtitleLineOwner,
    key: Any?,
    onPress: () -> Unit,
    onTap: (Offset) -> Unit,
): Modifier {
    val scroll = owner.scroll ?: return this
    return pointerInput(owner, key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed && scroll.running) {
                onPress()
                // Where the finger came down: the list may still move a little before it stops.
                if (liftsInPlace(down)) onTap(down.position)
            }
        }
    }
}

/** True when [down]'s finger lifts before a long press and without moving away. */
private suspend fun AwaitPointerEventScope.liftsInPlace(down: PointerInputChange): Boolean =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var lifted: Boolean? = null
        while (lifted == null) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            lifted =
                when {
                    change == null || (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> false
                    change.changedToUpIgnoreConsumed() -> true
                    else -> null
                }
        }
        lifted
    } ?: false

/** What the subtitle box on the video last showed. */
internal data class ShownLine(
    val videoId: String?,
    val lineId: Long?,
    val cursor: PlaybackCursor,
)

/**
 * Keeps the line in the subtitle box on the video while a finger is on it or one of its words is selected. The video
 * pauses a moment after the tap, and a line that changed in that moment took the tap or its popup away.
 */
@Stable
internal class TappedLineHold {
    /** True while a finger is down on the box's text. */
    var pressed by mutableStateOf(false)

    internal var shown: ShownLine? = null

    fun holds(selection: PhraseSelection?): Boolean = pressed || (selection?.owner as? SubtitleLineOwner)?.hold === this
}

internal val LocalTappedLineHold = staticCompositionLocalOf<TappedLineHold?> { null }

/** [state] at [cursor], or still at the line [hold] keeps. */
@Composable
internal fun heldOverlayState(
    state: DualSubUiState,
    cursor: PlaybackCursor,
    hold: TappedLineHold,
): DualSubUiState {
    val selection = rememberPhraseSelection().selection
    val kept = hold.shown?.takeIf { hold.holds(selection) }?.let { heldCursor(it, state, cursor) } ?: cursor
    SideEffect { hold.shown = ShownLine(state.activeVideoId, state.segments.getOrNull(kept.currentIndex)?.id, kept) }
    return state.withCursor(kept)
}

/**
 * The cursor that keeps [shown] on screen while playback reports [now]; null when the video went elsewhere (another
 * video, a seek), so the box must follow it. Only the next or previous line can be the moment around a tap.
 */
internal fun heldCursor(
    shown: ShownLine,
    state: DualSubUiState,
    now: PlaybackCursor,
): PlaybackCursor? {
    if (shown.videoId != state.activeVideoId || state.pausedSeek != null) return null
    if (state.liveFallback) {
        val line = shown.cursor.liveOriginal ?: return null
        return if (now.liveOriginal == line) now else shown.cursor
    }
    val lineId = shown.lineId ?: return null
    val nowId = state.segments.getOrNull(now.currentIndex)?.id
    if (nowId == lineId) return now
    if (nowId != null && nowId !in lineId - 1..lineId + 1) return null
    // The loaded window of lines can move, so the line is found by its id.
    val index = state.segments.indexOfFirst { it.id == lineId }
    return if (index < 0) null else shown.cursor.copy(currentIndex = index)
}
