package com.kienhoang.dualsubreplay.update

import com.kienhoang.dualsubreplay.data.UPDATE_REMINDER_AGAIN_MS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Google Play build offers a new version on its own only after Play has known about it for this
 * many days (owner pick 2026-12-06, docs/specs/2026-12-06-play-in-app-updates.md): Play's own
 * auto-update installs most updates first, so only people who turned that off are asked.
 */
internal const val PLAY_UPDATE_WAIT_DAYS = 3

/**
 * Whether the Play build may open Play's update offer by itself: the update has waited
 * [PLAY_UPDATE_WAIT_DAYS], and the last offer was at least a week ago (the GitHub banner's pace), so
 * daily releases never bring a daily question. A clock set back never hides the offer for long.
 * Check for updates asks Play at once and ignores this.
 */
internal fun playUpdateOfferDue(
    stalenessDays: Int?,
    lastOfferedMs: Long,
    nowMs: Long,
): Boolean {
    if (stalenessDays == null || stalenessDays < PLAY_UPDATE_WAIT_DAYS) return false
    val elapsed = nowMs - lastOfferedMs
    return lastOfferedMs <= 0 || elapsed >= UPDATE_REMINDER_AGAIN_MS || elapsed < 0
}

/**
 * The Google Play build's "A new version is ready" card with Restart: Play downloaded the update in
 * the background, and Restart lets Play install it and open the app again. Not now hides it until the
 * app is opened fresh. The GitHub build never offers it.
 */
internal object PlayUpdateRestart {
    private val mutableReady = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = mutableReady.asStateFlow()

    private var restartAction: (() -> Unit)? = null
    private var declined = false

    /** Play has a downloaded update; [restart] installs it. */
    fun offer(restart: () -> Unit) {
        restartAction = restart
        if (!declined) mutableReady.value = true
    }

    fun restart() {
        mutableReady.value = false
        restartAction?.invoke()
    }

    fun notNow() {
        declined = true
        mutableReady.value = false
    }

    /** Check for updates found the downloaded update again: show the card even after Not now. */
    fun offerAgain(restart: () -> Unit) {
        declined = false
        offer(restart)
    }

    /** The update was installed, failed or cancelled. */
    fun clear() {
        restartAction = null
        mutableReady.value = false
    }
}
