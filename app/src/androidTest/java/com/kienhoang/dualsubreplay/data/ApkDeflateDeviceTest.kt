package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Format 2 update patches (owner pick 2026-12-20) need Android's own zlib to compress a patched file
 * into the very bytes that Gradle's packager and Python's zlib made. Unit tests run the desktop JVM's
 * zlib, so this checks Android's. A phone where it differs falls back to the format 1 patch.
 */
class ApkDeflateDeviceTest {
    @Test
    fun androidDeflatesLikeTheApkPackager() {
        val raw = sample()
        assertEquals("7842984308ca1b558bf7fa88a03cb8f81daf3d2efa4d148986b189a2a4e1e2f7", sha256Hex(raw))
        val deflated = deflateLikeApkPackager(raw)
        assertEquals(91_474, deflated.size)
        assertEquals("788f324fdd76b043c4efcf6253011f9fb8af49ad36a6ebe69f1d7f610ca2b2a5", sha256Hex(deflated))
    }

    private fun sha256Hex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The same made-up words and noise as FineUpdatePatchesTest's deflateSample. */
    private fun sample(): ByteArray {
        var seed = 20_261_220L
        val next = {
            seed = (seed * 1_103_515_245L + 12_345L) and 0x7FFFFFFFL
            seed.toInt()
        }
        val words = List(500) { ByteArray(2 + next() % 10) { (97 + next() % 26).toByte() } }
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < 400_000) {
            val roll = next()
            if (roll % 7 == 0) {
                repeat(1 + roll % 50) { out.write(next() and 0xFF) }
            } else {
                out.write(words[(roll shr 3) % 500])
                out.write(32)
            }
        }
        return out.toByteArray().copyOf(400_000)
    }
}
