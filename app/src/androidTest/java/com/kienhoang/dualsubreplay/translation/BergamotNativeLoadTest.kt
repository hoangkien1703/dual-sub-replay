package com.kienhoang.dualsubreplay.translation

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Verifies the prebuilt Mozilla Bergamot JNI library (`libdualsub_bergamot.so`) loads cleanly on
 * the 64-bit Android emulator and surfaces C++ errors as Java exceptions without crashing.
 */
class BergamotNativeLoadTest {
    @Test
    fun loadsBergamotNativeLibraryOn64BitDevice() {
        assertTrue("Expected Bergamot ABI support on 64-bit device", BergamotNative.isSupported())
        assertTrue("Expected libdualsub_bergamot.so to load on 64-bit device", BergamotNative.ensureLoaded())
    }

    @Test
    fun rejectsInvalidConfigWithoutCrashingProcess() {
        assertTrue(BergamotNative.isSupported())
        try {
            BergamotNative.engine.loadModel("not-a-valid-marian-config: [")
            fail("Expected invalid Marian YAML config to throw")
        } catch (_: IllegalStateException) {
            // Expected JNI exception translated from std::exception.
        }
    }
}
