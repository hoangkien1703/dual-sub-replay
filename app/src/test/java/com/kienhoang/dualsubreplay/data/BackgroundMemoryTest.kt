package com.kienhoang.dualsubreplay.data

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@Suppress("DEPRECATION") // Older trim levels still arrive on Android 13 and older.
class BackgroundMemoryTest {
    @Test
    fun releasesOnlyOnceTheAppIsInTheBackgroundList() {
        assertFalse(shouldReleaseMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertFalse(shouldReleaseMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(shouldReleaseMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertTrue(shouldReleaseMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }

    @Test
    fun releasedAnalyzerLoadsAgainOnNextUse() {
        val loads = AtomicInteger(0)
        val loader = BackgroundLoaded("test-release-loader", generation = { 0 }) { "analyzer ${loads.incrementAndGet()}" }
        assertTrue(loader.awaitReady(timeoutMs = 2_000))

        // A brief app switch keeps it loaded.
        BackgroundMemory.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals("analyzer 1", loader.get())

        // In the background list it is freed, and the next use loads it again.
        BackgroundMemory.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertNull(loader.get())
        assertTrue(loader.awaitReady(timeoutMs = 2_000))
        assertEquals("analyzer 2", loader.get())
    }

    @Test
    fun registeredHoldersAreAllReleased() {
        val released = AtomicInteger(0)
        val first = Releasable { released.incrementAndGet() }
        val second = Releasable { released.incrementAndGet() }
        BackgroundMemory.register(first)
        BackgroundMemory.register(second)

        BackgroundMemory.releaseAll()

        assertEquals(2, released.get())
        // Keeps both holders reachable until here (the list holds them weakly).
        assertTrue(first !== second)
    }

    @Test
    fun japaneseAnalyzerIsFreedAndLoadsAgain() {
        assertTrue(JapaneseMorphology.awaitReady())

        JapaneseMorphology.releaseMemory()

        assertNull(JapaneseMorphology.analyze("食べる"))
        assertTrue(JapaneseMorphology.awaitReady())
        assertTrue(JapaneseMorphology.analyze("食べる").orEmpty().isNotEmpty())
    }
}
