package com.kienhoang.dualsubreplay.ui

/** Only the latest verified track of this load can be applied on release. Kept on the main thread. */
internal class ReplayRefresh {
    private var held = false
    private var pending: Pair<String, Long>? = null

    fun defer(
        video: String,
        generation: Long,
    ): Boolean {
        if (held) pending = video to generation
        return held
    }

    fun update(
        holding: Boolean,
        video: String,
        generation: Long,
    ): Boolean {
        held = holding
        if (held) return false
        val ready = pending == (video to generation)
        pending = null
        return ready
    }

    fun reset() {
        pending = null
        held = false
    }
}
