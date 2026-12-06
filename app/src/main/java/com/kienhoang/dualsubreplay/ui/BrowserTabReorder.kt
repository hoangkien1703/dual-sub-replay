package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

// Hold-and-drag tab reordering in Menu -> Tabs (N) (owner request 2026-12-06).
// Pure math functions below handle variable-height rows (1-line home, 2-line video, Account badge)
// without swap oscillation, and are unit-tested directly in BrowserTabsTest.

/**
 * Returns the slot index for a tab dragged from [startIndex] whose visual top is [draggedTop].
 * Using each other row's midpoint against [draggedTop] makes the up and down swap thresholds
 * coincide identically, preventing oscillation even when adjacent rows have different heights.
 */
internal fun targetTabIndex(
    heights: List<Float>,
    startIndex: Int,
    draggedTop: Float,
): Int {
    if (heights.isEmpty()) return 0
    if (startIndex !in heights.indices) return startIndex.coerceIn(0, heights.lastIndex)
    var cursor = 0f
    var slot = 0
    for (index in heights.indices) {
        if (index == startIndex) continue
        val otherHeight = heights[index]
        if (draggedTop < cursor + otherHeight / 2f) return slot
        cursor += otherHeight
        slot++
    }
    return slot
}

/**
 * Vertical translation in pixels for a non-dragged row at [index] while the row from [startIndex]
 * is targeting [targetIndex]. Exact for arbitrary row heights.
 */
internal fun nonDraggedRowDisplacement(
    index: Int,
    startIndex: Int,
    targetIndex: Int,
    draggedHeight: Float,
): Float =
    when {
        index == startIndex -> 0f
        startIndex < targetIndex && index in (startIndex + 1)..targetIndex -> -draggedHeight
        startIndex > targetIndex && index in targetIndex until startIndex -> draggedHeight
        else -> 0f
    }

/** Clamps the dragged row's vertical offset so it stays within the tab list bounds. */
internal fun clampTabDragOffset(
    rawOffsetY: Float,
    startTop: Float,
    draggedHeight: Float,
    totalHeight: Float,
): Float {
    val minOffset = -startTop
    val maxOffset = (totalHeight - draggedHeight - startTop).coerceAtLeast(minOffset)
    return rawOffsetY.coerceIn(minOffset, maxOffset)
}

/**
 * Returns the per-frame drawer scroll delta in pixels when the dragged tab approaches the top or
 * bottom edge of the drawer viewport, or 0 when outside the edge zone or already at the tab list end.
 */
internal fun tabDragAutoScrollStep(
    visualTop: Float,
    visualBottom: Float,
    viewportTop: Float,
    viewportBottom: Float,
    edgeZone: Float,
    maxStep: Float,
    canScrollUp: Boolean,
    canScrollDown: Boolean,
): Float {
    if (edgeZone <= 0f || maxStep <= 0f || viewportBottom <= viewportTop) return 0f
    val bottomTrigger = viewportBottom - edgeZone
    if (canScrollDown && visualBottom > bottomTrigger) {
        val fraction = ((visualBottom - bottomTrigger) / edgeZone).coerceIn(0f, 1f)
        return maxStep * fraction
    }
    val topTrigger = viewportTop + edgeZone
    if (canScrollUp && visualTop < topTrigger) {
        val fraction = ((topTrigger - visualTop) / edgeZone).coerceIn(0f, 1f)
        return -maxStep * fraction
    }
    return 0f
}

/**
 * Returns the index of the tab row at ([x], [y]) inside the tab list Column, or null when the
 * touch falls outside the rows or lands on a row's close button.
 */
internal fun hitTestTabRow(
    x: Float,
    y: Float,
    rowTops: List<Float>,
    rowHeights: List<Float>,
    closeRanges: List<ClosedFloatingPointRange<Float>?>,
): Int? {
    val count = minOf(rowTops.size, rowHeights.size)
    for (index in 0 until count) {
        val top = rowTops[index]
        val bottom = top + rowHeights[index]
        val inRow = y >= top && (y < bottom || (index == count - 1 && y <= bottom))
        if (!inRow) continue
        val closeRange = closeRanges.getOrNull(index)
        return if (closeRange != null && x in closeRange) null else index
    }
    return null
}

/** Transient UI state for dragging a tab row inside [DrawerTabsSection]. */
@Stable
internal class BrowserTabReorderState {
    var draggingIndex by mutableStateOf<Int?>(null)
        private set
    var targetIndex by mutableStateOf<Int?>(null)
        private set
    var dragOffsetY by mutableFloatStateOf(0f)
        private set
    var listTopInRoot by mutableFloatStateOf(0f)
    var pendingBeforeIds by mutableStateOf<List<Long>?>(null)
        private set

    private var pendingTabs: List<BrowserTab>? = null
    private var snapshotTops: List<Float> = emptyList()
    private var snapshotHeights: List<Float> = emptyList()
    private var snapshotTotalHeight = 0f

    private val rowTops = mutableMapOf<Long, Float>()
    private val rowHeights = mutableMapOf<Long, Float>()
    private val closeRanges = mutableMapOf<Long, ClosedFloatingPointRange<Float>>()

    val isDragging: Boolean get() = draggingIndex != null

    val draggedHeight: Float
        get() = draggingIndex?.let { snapshotHeights.getOrNull(it) } ?: 0f

    fun recordRowBounds(
        tabId: Long,
        top: Float,
        height: Float,
    ) {
        rowTops[tabId] = top
        rowHeights[tabId] = height
    }

    fun recordCloseButtonRange(
        tabId: Long,
        startX: Float,
        endX: Float,
    ) {
        closeRanges[tabId] = minOf(startX, endX)..maxOf(startX, endX)
    }

    fun syncTabs(tabs: List<BrowserTab>) {
        val ids = tabs.map { it.id }
        val idSet = ids.toSet()
        rowTops.keys.retainAll(idSet)
        rowHeights.keys.retainAll(idSet)
        closeRanges.keys.retainAll(idSet)
        if (pendingBeforeIds != null && pendingBeforeIds != ids) {
            clearPending()
        }
        if (isDragging) cancelDrag()
    }

    fun clearPending() {
        pendingBeforeIds = null
        pendingTabs = null
    }

    fun displayTabs(tabs: List<BrowserTab>): List<BrowserTab> {
        val pending = pendingTabs
        return if (pending != null && pendingBeforeIds == tabs.map { it.id }) pending else tabs
    }

    fun displacementFor(index: Int): Float {
        val start = draggingIndex ?: return 0f
        val target = targetIndex ?: return 0f
        if (index == start) return dragOffsetY
        return nonDraggedRowDisplacement(index, start, target, draggedHeight)
    }

    fun startDrag(
        offset: Offset,
        tabs: List<BrowserTab>,
        haptics: HapticFeedback,
    ): Boolean {
        if (tabs.size < 2) return false
        val tops = tabs.map { rowTops[it.id] ?: return false }
        val heights = tabs.map { rowHeights[it.id] ?: return false }
        val closes = tabs.map { closeRanges[it.id] }
        val hit = hitTestTabRow(offset.x, offset.y, tops, heights, closes) ?: return false
        snapshotTops = tops
        snapshotHeights = heights
        snapshotTotalHeight = heights.sum()
        draggingIndex = hit
        targetIndex = hit
        dragOffsetY = 0f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    fun dragBy(
        deltaY: Float,
        haptics: HapticFeedback,
    ) {
        val start = draggingIndex ?: return
        val startTop = snapshotTops.getOrNull(start) ?: return
        val height = snapshotHeights.getOrNull(start) ?: return
        val clamped = clampTabDragOffset(dragOffsetY + deltaY, startTop, height, snapshotTotalHeight)
        dragOffsetY = clamped
        val next = targetTabIndex(snapshotHeights, start, startTop + clamped)
        if (next != targetIndex) {
            targetIndex = next
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun finishDrag(
        tabs: List<BrowserTab>,
        onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    ) {
        val start = draggingIndex ?: return
        val target = targetIndex ?: start
        cancelDrag()
        if (start != target && start in tabs.indices && target in tabs.indices) {
            pendingBeforeIds = tabs.map { it.id }
            pendingTabs = BrowserTabs(tabs).moved(start, target).tabs
            onMove(start, target)
        }
    }

    fun cancelDrag() {
        draggingIndex = null
        targetIndex = null
        dragOffsetY = 0f
    }

    fun autoScrollStep(
        viewportTop: Float,
        viewportBottom: Float,
        edgeZone: Float,
        maxStep: Float,
    ): Float {
        val start = draggingIndex ?: return 0f
        val startTop = snapshotTops.getOrNull(start) ?: return 0f
        val height = snapshotHeights.getOrNull(start) ?: return 0f
        val draggedTop = startTop + dragOffsetY
        val draggedBottom = draggedTop + height
        return tabDragAutoScrollStep(
            visualTop = listTopInRoot + draggedTop,
            visualBottom = listTopInRoot + draggedBottom,
            viewportTop = viewportTop,
            viewportBottom = viewportBottom,
            edgeZone = edgeZone,
            maxStep = maxStep,
            canScrollUp = draggedTop > 0.5f,
            canScrollDown = draggedBottom < snapshotTotalHeight - 0.5f,
        )
    }
}
