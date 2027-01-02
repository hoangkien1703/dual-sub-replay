package com.kienhoang.dualsubreplay.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Validates damaged local audio track metadata before decoding or resampling. */
class LocalAudioDecoderTest {
    @Test
    fun validatedAudioFormatRejectsMissingZeroAndNegativeValues() {
        assertEquals(DecodedAudioFormat(48_000, 2), validatedAudioFormat(48_000, 2))
        val invalid =
            listOf(
                null to 2,
                48_000 to null,
                0 to 2,
                -16_000 to 2,
                48_000 to 0,
                48_000 to -1,
            )
        for ((rate, channels) in invalid) {
            val error = runCatching { validatedAudioFormat(rate, channels) }.exceptionOrNull()
            assertTrue("Expected IOException for rate=$rate, channels=$channels, got $error", error is IOException)
        }
    }
}
