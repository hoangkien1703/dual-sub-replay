package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.math.floor

/**
 * The playing line's highlight slides to the next line instead of fading from row to row (owner pick 2026-12-24,
 * spec docs/specs/2026-12-24-gliding-line-short-title-tight-menu.md).
 *
 * The highlight is one box, and [spot] says where it is as a line number: 4.5 is halfway between lines 4 and 5. Its top
 * and height come from where those two rows are at that moment, so it stays right while the list scrolls or a row
 * changes height, and a new line starts from where the box really is. Each row draws the part of the box that lies over
 * it, under its text ([subtitleLineSurface]). Only the rows the box touches redraw, nothing recomposes, and nothing
 * runs between moves. It uses Compose's animation clock, so "Remove animations" makes it instant.
 */
@Stable
internal class PlayingLineGlide(
    private val listState: LazyListState,
) {
    private val spot = Animatable(0f)
    private var playing: Long? = null

    /** The lines the box moves between; empty at rest, when each row draws its own highlight. */
    private var moving by mutableStateOf(LongRange.EMPTY)

    /** Moves the box to [line] when that is a small step ([glidesToNextLine]); otherwise the rows fade as before. */
    suspend fun follow(
        line: Long?,
        centre: Boolean,
    ) {
        if (line == null) {
            moving = LongRange.EMPTY
            // Subtitles often leave a few frames between two lines; a real silence ends the highlight.
            delay(SHORT_GAP_MILLIS)
            playing = null
            return
        }
        val previous = playing
        playing = line
        val rows = listState.layoutInfo.visibleItemsInfo.map { it.key }
        if (centre || listState.isScrollInProgress || !glidesToNextLine(previous, line, rows)) {
            moving = LongRange.EMPTY
            return
        }
        if (moving.isEmpty()) spot.snapTo(line - 1f)
        moving = floor(spot.value).toLong()..line
        spot.animateTo(line.toFloat(), tween(PLAYING_LINE_GLIDE_MILLIS))
        moving = LongRange.EMPTY
    }

    /** The part of the moving box over row [line], in the row's own pixels, or null when the row draws as usual. */
    fun over(line: Long): GlideSlice? {
        if (line !in moving) return null
        return glideSlice(spot.value, line) { id ->
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == id }
                ?.let { LineSpan(it.offset, it.size) }
        }
    }
}

/** Follows the playing line [line] (its segment id, null in a silence) in [listState]. */
@Composable
internal fun rememberPlayingLineGlide(
    listState: LazyListState,
    videoId: String?,
    line: Long?,
    centre: Boolean,
): PlayingLineGlide {
    val glide = remember(listState, videoId) { PlayingLineGlide(listState) }
    LaunchedEffect(glide, line, centre) { glide.follow(line, centre) }
    return glide
}

/**
 * Whether the highlight slides from [previous] to [next]: only one line down, with both rows on screen and the page
 * staying where it is. A jump, a line back, and the last row on screen (the page turns) keep the short fade.
 */
internal fun glidesToNextLine(
    previous: Long?,
    next: Long,
    visibleRows: List<Any>,
): Boolean {
    if (previous == null || next != previous + 1) return false
    val row = visibleRows.indexOf(next)
    return row > 0 && visibleRows[row - 1] == previous && row < visibleRows.lastIndex
}

/** Where a row is in the list, in pixels. */
internal data class LineSpan(
    val top: Int,
    val height: Int,
)

/** The box from [top] to [bottom], of which this row draws the part above [clipBottom]; all from the row's own top. */
internal data class GlideSlice(
    val top: Float,
    val bottom: Float,
    val clipBottom: Float,
)

/**
 * The box at [spot] as row [line] sees it. The row also draws the gap under it, up to the next row, so the box has no
 * hole while it crosses. Null when a row it needs is off screen.
 */
internal fun glideSlice(
    spot: Float,
    line: Long,
    spanOf: (Long) -> LineSpan?,
): GlideSlice? {
    val own = spanOf(line) ?: return null
    val above = floor(spot).toLong()
    val from = spanOf(above) ?: return null
    val share = spot - above
    val to = if (share > 0f) spanOf(above + 1) ?: return null else from
    val top = lerp(from.top, to.top, share) - own.top
    val height = lerp(from.height, to.height, share)
    val rowEnd = spanOf(line + 1)?.top?.minus(own.top) ?: own.height
    return GlideSlice(top, top + height, rowEnd.toFloat())
}

private fun lerp(
    from: Int,
    to: Int,
    share: Float,
): Float = from + (to - from) * share

/** Long enough for the eye to follow, short enough to arrive before the line's first words are over. */
internal const val PLAYING_LINE_GLIDE_MILLIS = 260
private const val SHORT_GAP_MILLIS = 150L
