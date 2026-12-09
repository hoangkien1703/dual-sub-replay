package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicInteger

class LearnerDataTest {
    @Test
    fun earlyFailureRetriesOnceAssetGenerationAdvances() {
        val generation = AtomicInteger(0)
        val attempts = AtomicInteger(0)
        val revisionBefore = TokenizerRevisions.revision.value
        val loader =
            BackgroundLoaded("test-retry-loader", generation = generation::get) {
                if (attempts.incrementAndGet() == 1) throw FileNotFoundException("not attached yet")
                "loaded"
            }

        assertFalse(loader.awaitReady(timeoutMs = 2_000))
        assertNull(loader.get())
        assertEquals(1, attempts.get())

        // Same generation does not spin on repeated failures.
        assertFalse(loader.awaitReady(timeoutMs = 2_000))
        assertEquals(1, attempts.get())

        // Attaching assets bumps the generation so the next load succeeds.
        generation.incrementAndGet()
        assertTrue(loader.awaitReady(timeoutMs = 2_000))
        assertEquals("loaded", loader.get())
        assertEquals(2, attempts.get())
        assertTrue(TokenizerRevisions.revision.value > revisionBefore)
    }

    @Test
    fun outOfMemoryFailureStaysFinalEvenAfterGenerationAdvances() {
        val generation = AtomicInteger(0)
        val attempts = AtomicInteger(0)
        val loader =
            BackgroundLoaded("test-oom-loader", generation = generation::get) {
                attempts.incrementAndGet()
                throw OutOfMemoryError("simulated low memory")
            }

        assertFalse(loader.awaitReady(timeoutMs = 2_000))
        generation.incrementAndGet()
        assertFalse(loader.awaitReady(timeoutMs = 2_000))
        assertEquals(1, attempts.get())
    }
}
