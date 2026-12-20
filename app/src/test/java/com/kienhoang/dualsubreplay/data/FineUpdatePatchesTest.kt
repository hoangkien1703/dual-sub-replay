package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Format 2 patches, which patch inside changed files (owner pick 2026-12-20). */
class FineUpdatePatchesTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Made by `tools/apk_patch.py` (see `tools/tests/test_apk_patch.py`), so both sides read one format. */
    private fun fixture(name: String): File {
        val bytes = requireNotNull(javaClass.getResource("/update-patch/$name")).readBytes()
        return File(folder.root, name).apply { writeBytes(bytes) }
    }

    private fun sha256Hex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun aFinePatchFromThePythonToolRebuildsTheNewApkExactly() {
        val output = folder.newFile("out.apk")
        val patch = fixture("fine-new-from-old.patch")
        assertEquals(FINE_PATCH_VERSION, patch.readBytes()[8].toInt())
        val hash = applyUpdatePatch(fixture("fine-old.zip"), patch, output)
        val expected = fixture("fine-new.zip").readBytes()
        assertArrayEquals(expected, output.readBytes())
        assertEquals(sha256Hex(expected), hash)
    }

    @Test
    fun theFileOperationIsRefusedInAFormat1Patch() {
        val bytes = fixture("fine-new-from-old.patch").readBytes().also { it[8] = PATCH_VERSION.toByte() }
        val patch = folder.newFile("v1.patch").apply { writeBytes(bytes) }
        assertRefused { applyUpdatePatch(fixture("fine-old.zip"), patch, folder.newFile("out.apk")) }
    }

    @Test
    fun aCutFinePatchIsRefused() {
        val bytes = fixture("fine-new-from-old.patch").readBytes()
        val patch = folder.newFile("cut.patch").apply { writeBytes(bytes.copyOf(bytes.size - 40)) }
        assertRefused { applyUpdatePatch(fixture("fine-old.zip"), patch, folder.newFile("out.apk")) }
    }

    /** The phone compresses a patched file again; its zlib has to give back the bytes Python's zlib (and Gradle) made. */
    @Test
    fun deflatingGivesTheSameBytesAsTheApkPackager() {
        val raw = deflateSample()
        assertEquals(RAW_SHA256, sha256Hex(raw))
        val deflated = deflateLikeApkPackager(raw)
        assertEquals(DEFLATED_LENGTH, deflated.size)
        assertEquals(DEFLATED_SHA256, sha256Hex(deflated))
    }

    private val hash = "a".repeat(64)

    @Test
    fun updateInfoOffersTheFinePatchFirstAndKeepsTheOtherForFallback() {
        val json =
            """
            {"schema":1,"version":"1.12.4","version_code":300,"apk":"DualSub-Replay.apk","sha256":"${"b".repeat(64)}","size":30800000,
             "patches":[
              {"from_version_code":299,"format":2,"name":"update-from-v1.12.3-v2.patch","sha256":"$hash","size":1800000},
              {"from_version_code":299,"name":"update-from-v1.12.3.patch","sha256":"${"c".repeat(64)}","size":4300000},
              {"from_version_code":298,"format":2,"name":"update-from-v1.12.2.patch","sha256":"$hash","size":1800000},
              {"from_version_code":297,"name":"update-from-v1.12.1-v2.patch","sha256":"$hash","size":1800000},
              {"from_version_code":296,"format":3,"name":"update-from-v1.12.0-v2.patch","sha256":"$hash","size":1800000}
             ]}
            """.trimIndent()
        val info = requireNotNull(parseUpdateInfo(json))
        // A name that does not fit its format, or a format the app does not know, is left out.
        assertEquals(listOf(299L, 299L), info.patches.map { it.fromVersionCode })
        val update = requireNotNull(updateFromInfo(info, installedVersionCode = 299))
        val base = "https://github.com/hoangkien1703/dual-sub-replay/releases/download/v1.12.4"
        assertEquals(UpdatePatch("$base/update-from-v1.12.3-v2.patch", hash, 1_800_000, FINE_PATCH_VERSION), update.patch)
        assertEquals(UpdatePatch("$base/update-from-v1.12.3.patch", "c".repeat(64), 4_300_000), update.fallbackPatch)
        assertEquals(1_800_000L, update.downloadBytes)
        // A phone that could not rebuild a format 2 patch before shows and downloads the other one.
        val withoutFine = update.withoutFinePatch()
        assertEquals(update.fallbackPatch, withoutFine.patch)
        assertNull(withoutFine.fallbackPatch)
        assertEquals(4_300_000L, withoutFine.downloadBytes)
        assertNull(requireNotNull(updateFromInfo(info, installedVersionCode = 298)).patch)
    }

    @Test
    fun aPreviewBuildTakesItsFinePatchFirst() {
        val download = "https://github.com/hoangkien1703/dual-sub-replay/releases/download/preview"
        val release =
            """
            {"html_url":"https://github.com/hoangkien1703/dual-sub-replay/releases/tag/preview","assets":[
              {"name":"DualSub-Replay-PR207-build701-preview.apk","size":40000000,"digest":"sha256:$hash",
               "browser_download_url":"$download/DualSub-Replay-PR207-build701-preview.apk"},
              {"name":"DualSub-Replay-PR207-build701-from-build700.patch","size":4300000,"digest":"sha256:${"d".repeat(64)}",
               "browser_download_url":"$download/DualSub-Replay-PR207-build701-from-build700.patch"},
              {"name":"DualSub-Replay-PR207-build701-from-build700-v2.patch","size":1800000,"digest":"sha256:${"e".repeat(64)}",
               "browser_download_url":"$download/DualSub-Replay-PR207-build701-from-build700-v2.patch"}
            ]}
            """.trimIndent()
        val update = requireNotNull(parsePreviewRelease(release, UpdateChannel.Preview(207, 700)))
        assertEquals("e".repeat(64), update.patch?.sha256)
        assertEquals(FINE_PATCH_VERSION, update.patch?.format)
        assertEquals("d".repeat(64), update.fallbackPatch?.sha256)
        assertEquals(1_800_000L, update.downloadBytes)
    }

    private fun assertRefused(block: () -> Unit) {
        val refused =
            try {
                block()
                false
            } catch (_: IOException) {
                true
            }
        assertTrue("the patch should be refused", refused)
    }
}

/** Python's zlib level 6 made these from [deflateSample] (tools/tests/test_apk_patch.py checks the same numbers). */
internal const val RAW_SHA256 = "7842984308ca1b558bf7fa88a03cb8f81daf3d2efa4d148986b189a2a4e1e2f7"
internal const val DEFLATED_LENGTH = 91_474
internal const val DEFLATED_SHA256 = "788f324fdd76b043c4efcf6253011f9fb8af49ad36a6ebe69f1d7f610ca2b2a5"

/** 400 kB of made-up words and noise, the same every time, that compress somewhat like code does. */
internal fun deflateSample(): ByteArray {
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
