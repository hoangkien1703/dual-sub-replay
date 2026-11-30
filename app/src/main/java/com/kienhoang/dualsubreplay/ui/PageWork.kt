package com.kienhoang.dualsubreplay.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest

// Battery use (owner request 2026-11-30, docs/specs/2026-11-30-battery-use.md): Compose does not
// recompose while the app is stopped, so a LaunchedEffect keyed on "the app is on screen" never
// restarted when the app left the screen, and the page helpers went on polling in the background.
// They now follow a flow instead, which changes without any recomposition.

/**
 * How long the page helpers keep going after the app left the screen with no video playing, or after
 * the video stopped off screen. Longer than [com.kienhoang.dualsubreplay.playback.OFF_SCREEN_AD_RESUME_WINDOW_MS],
 * so an ad that stops the hidden video is still skipped and played past.
 */
internal const val PAGE_WORK_STOP_DELAY_MS = 30_000L

/** How often the page's video is read off screen while it is paused: only to notice that it plays. */
internal const val OFF_SCREEN_MEDIA_STATE_POLL_MS = 5_000L

/**
 * Whether the page helpers (transcript readers, ad skip, line audio, blur box, TV focus) run: while
 * the app is on screen, or off screen while the page video plays there (background play).
 */
internal fun pageWorkWanted(
    onScreen: Boolean,
    videoPlaying: Boolean,
    playsOffScreen: Boolean,
): Boolean = onScreen || (playsOffScreen && videoPlaying)

/**
 * Runs [block] each time this turns true and cancels it when it turns false. A block that ends by
 * itself is not started again until this goes false and true again, like a LaunchedEffect.
 */
internal suspend fun StateFlow<Boolean>.whileOn(block: suspend CoroutineScope.() -> Unit) {
    collectLatest { on -> if (on) coroutineScope(block) }
}
