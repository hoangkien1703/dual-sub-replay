package com.kienhoang.dualsubreplay.ui

internal data class ExploreVideoSize(
    val width: Int = 0,
    val height: Int = 0,
) {
    val portrait get() = width > 0 && height > width

    // A new surface may report zero until the first decoded frame.
    fun updated(
        width: Int,
        height: Int,
    ): ExploreVideoSize = if (width > 0 && height > 0) ExploreVideoSize(width, height) else this

    fun playerHeight(
        saved: Float,
        screenHeightDp: Int,
        screenWidthDp: Int,
    ): Float = saved.takeIf { it > 0 } ?: if (portrait) screenHeightDp * .56f else screenWidthDp / (16f / 9f)

    fun scale(
        availableWidth: Int,
        availableHeight: Int,
        mode: Int,
    ): Float? {
        if (width <= 0 || height <= 0 || availableWidth <= 0 || availableHeight <= 0) return null
        val x = availableWidth.toFloat() / width
        val y = availableHeight.toFloat() / height
        return when (mode) {
            1 -> maxOf(x, y)
            2 -> 1f
            else -> minOf(x, y)
        }
    }
}
