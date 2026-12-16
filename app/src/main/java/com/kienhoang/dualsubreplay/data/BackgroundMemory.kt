package com.kienhoang.dualsubreplay.data

import android.content.ComponentCallbacks2
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** Something big the app keeps in memory and can rebuild later, such as a word analyzer or a picture cache. */
internal fun interface Releasable {
    fun releaseMemory()
}

/**
 * Frees big in-memory data while Android keeps the app in the background
 * (docs/specs/2026-12-16-free-memory-in-background.md): Google Play's memory rule
 * (Feb 15, 2027) compares an app's memory with other apps', and a cached app that holds the Japanese analyzer
 * (~50 MB) is among the first Android closes. Everything released here loads again the next time it is used.
 */
internal object BackgroundMemory {
    // Weak, so a registered holder that is no longer used can still be collected.
    private val holders = CopyOnWriteArrayList<WeakReference<Releasable>>()

    fun register(holder: Releasable) {
        holders += WeakReference(holder)
    }

    /** From [android.app.Application.onTrimMemory]. */
    fun onTrimMemory(level: Int) {
        if (shouldReleaseMemory(level)) releaseAll()
    }

    fun releaseAll() {
        holders.removeAll { it.get() == null }
        holders.forEach { reference -> reference.get()?.let { runCatching { it.releaseMemory() } } }
    }
}

/**
 * True once the app is in Android's background list (not just hidden for a moment, and never while it plays with
 * the screen off: a foreground service keeps it out of that list). Brief app switches keep everything loaded.
 */
internal fun shouldReleaseMemory(level: Int): Boolean = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
