package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kienhoang.dualsubreplay.data.RawCaptionCue

/** How long a finished line stays on screen when nothing follows it soon. */
internal const val WEB_LINE_HOLD_MS = 5_000L

/** A pause up to this long keeps the finished line until the next one starts. */
internal const val WEB_LINE_BRIDGE_MS = 10_000L

/** How far before its own start a line may be heard again and still be the same line. */
private const val SAME_LINE_EARLY_MS = 3_000L
private const val SAME_LINE_LATE_MS = 1_000L
private const val FIRST_LINE_LENGTH_MS = 3_000L
private const val LONGEST_LINE_MS = 15_000L
private const val MAX_HEARD_LINES = 500

/**
 * The line to show at [positionMs], or -1 in a long silence. A finished line stays through the pause
 * after it, so the panel does not blink between two lines (owner report 2026-12-30). [cues] are in order.
 */
internal fun heldLineIndex(
    cues: List<RawCaptionCue>,
    positionMs: Long,
): Int {
    val last = cues.indexOfLast { it.startMs <= positionMs }
    if (last < 0) return -1
    val playing = (last downTo (last - 3).coerceAtLeast(0)).firstOrNull { positionMs <= cues[it].endMs }
    if (playing != null) return playing
    val end = cues[last].endMs
    val next = cues.getOrNull(last + 1)
    val bridged = next != null && next.startMs - end <= WEB_LINE_BRIDGE_MS
    return if (bridged || positionMs <= end + WEB_LINE_HOLD_MS) last else -1
}

/**
 * The lines a page showed one at a time, or live captions heard, kept with the place in the video where
 * each began, so they make a list and a tap can play one again. In order of time, never saved.
 */
@Stable
internal class WebHeardLines {
    var cues by mutableStateOf<List<RawCaptionCue>>(emptyList())
        private set

    /** The line still on the page; it has no end yet. */
    private var open by mutableStateOf<RawCaptionCue?>(null)

    fun clear() {
        cues = emptyList()
        open = null
    }

    /**
     * Notes that [text] came up at [startMs]. [endMs] is null while it stays on the page.
     * [sameLine] tells whether it is the line on the page with more words. True when it replaced that line.
     */
    fun hear(
        text: String,
        startMs: Long,
        endMs: Long? = null,
        sameLine: (old: String, new: String) -> Boolean = { old, new -> new.startsWith(old) },
    ): Boolean {
        val start = startMs.coerceAtLeast(0L)
        val current = open
        if (current != null && current.text == text) return false
        if (current != null && endMs == null && start >= current.startMs - SAME_LINE_EARLY_MS && sameLine(current.text, text)) {
            val grown = current.copy(text = text)
            cues = cues.map { if (it === current) grown else it }
            open = grown
            return true
        }
        quiet(start)
        // Played again: the line is in the list already, even while the page has only its first words.
        val known =
            cues.firstOrNull {
                start >= it.startMs - SAME_LINE_EARLY_MS &&
                    (it.text == text && start <= it.endMs + SAME_LINE_LATE_MS || start <= it.endMs && sameLine(text, it.text))
            }
        val line = known ?: RawCaptionCue(start, endMs ?: (start + FIRST_LINE_LENGTH_MS), text)
        if (known == null) cues = (cues + line).sortedBy { it.startMs }.takeLast(MAX_HEARD_LINES)
        open = line.takeIf { endMs == null }
        return false
    }

    /** The line left the page at [positionMs]. */
    fun quiet(positionMs: Long) {
        val current = open ?: return
        open = null
        val length = positionMs - current.startMs
        if (length !in 1L..LONGEST_LINE_MS) return
        val closed = current.copy(endMs = positionMs)
        cues = cues.map { if (it === current) closed else it }
    }

    fun indexAt(positionMs: Long): Int {
        val current = open
        if (current != null && positionMs >= current.startMs) {
            val index = cues.indexOfFirst { it === current }
            if (index >= 0) return index
        }
        return heldLineIndex(cues, positionMs)
    }
}

/** Live captions correct their last words as they listen, so a line is the same while it starts alike. */
internal fun sameLiveLine(
    old: String,
    new: String,
): Boolean = old.commonPrefixWith(new).length * 2 >= minOf(old.length, new.length)
