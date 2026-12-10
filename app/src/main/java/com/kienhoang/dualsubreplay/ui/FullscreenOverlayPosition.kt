package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences

/**
 * The fullscreen subtitle box's own place (Discussion #81, jhonecard, owner pick 2026-12-10): with
 * Movable subtitle controls on, dragging the box in fullscreen no longer moves it in portrait, and
 * the other way round. Until it is dragged in fullscreen it follows the normal place, like
 * Fullscreen text size, so nothing changes for anyone who never moves it there.
 */
internal const val FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE = "overlay_fullscreen_vertical_position"
internal const val FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE = "overlay_fullscreen_side_position"

/** The stored fullscreen place for [key], or null while fullscreen still follows the normal place. */
internal fun storedFullscreenOverlayPosition(
    preferences: SharedPreferences,
    key: String,
): Float? =
    if (preferences.contains(key)) {
        preferences.getFloat(key, Float.NaN).takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    } else {
        null
    }

/** Where the fullscreen box sits: its own place once dragged there, else the normal one. */
internal data class FullscreenOverlayPlace(
    /** Dragged in fullscreen; null follows the normal place (fullscreen landscape starts near the top). */
    val vertical: Float? = null,
    val horizontal: Float? = null,
) {
    fun verticalPosition(
        normalVertical: Float,
        orientation: Int,
    ): Float = vertical ?: fullscreenOverlayVerticalPosition(normalVertical, orientation)

    fun horizontalPosition(normalHorizontal: Float): Float = horizontal ?: normalHorizontal

    /** After a drag in fullscreen both axes are pinned, so moving the normal box later leaves this one. */
    fun pinned(
        normalVertical: Float,
        normalHorizontal: Float,
        orientation: Int,
    ): FullscreenOverlayPlace =
        FullscreenOverlayPlace(
            vertical = verticalPosition(normalVertical, orientation),
            horizontal = horizontalPosition(normalHorizontal),
        )

    fun store(editor: SharedPreferences.Editor) {
        vertical?.let { editor.putFloat(FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE, it) }
        horizontal?.let { editor.putFloat(FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE, it) }
    }

    companion object {
        fun stored(preferences: SharedPreferences): FullscreenOverlayPlace =
            FullscreenOverlayPlace(
                vertical = storedFullscreenOverlayPosition(preferences, FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE),
                horizontal = storedFullscreenOverlayPosition(preferences, FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE),
            )
    }
}
