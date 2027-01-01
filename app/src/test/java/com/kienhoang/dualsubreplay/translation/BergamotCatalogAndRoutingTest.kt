package com.kienhoang.dualsubreplay.translation

import com.kienhoang.dualsubreplay.data.BackgroundMemory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class BergamotCatalogAndRoutingTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesNewestReleaseModelAndSkipsFilteredOrUnsafeRecords() {
        val sha = "a".repeat(64)
        val json =
            """
            {
              "data": [
                {"fromLang":"en","toLang":"az","version":"1.0","fileType":"model","attachment":{"filename":"model.enaz.v1.bin","location":"models/v1.bin","hash":"$sha","size":100}},
                {"fromLang":"en","toLang":"az","version":"1.0","fileType":"lex","attachment":{"filename":"lex.enaz.v1.bin","location":"models/v1.lex","hash":"$sha","size":50}},
                {"fromLang":"en","toLang":"az","version":"1.0","fileType":"vocab","attachment":{"filename":"vocab.enaz.v1.spm","location":"models/v1.spm","hash":"$sha","size":20}},
                {"fromLang":"en","toLang":"az","version":"2.1","fileType":"model","attachment":{"filename":"model.enaz.v2.bin","location":"models/v2.bin","hash":"$sha","size":200}},
                {"fromLang":"en","toLang":"az","version":"2.1","fileType":"lex","attachment":{"filename":"lex.enaz.v2.bin","location":"models/v2.lex","hash":"$sha","size":60}},
                {"fromLang":"en","toLang":"az","version":"2.1","fileType":"vocab","attachment":{"filename":"vocab.enaz.v2.spm","location":"models/v2.spm","hash":"$sha","size":30}},
                {"fromLang":"en","toLang":"az","version":"3.0a1","fileType":"model","filter_expression":"env.channel == 'nightly'","attachment":{"filename":"nightly.bin","location":"models/n.bin","hash":"$sha","size":300}},
                {"fromLang":"en","toLang":"sr","version":"2.0","fileType":"model","attachment":{"filename":"../evil.bin","location":"models/sr.bin","hash":"$sha","size":100}},
                {"fromLang":"en","toLang":"sr","version":"2.0","fileType":"lex","attachment":{"filename":"lex.sr.bin","location":"https://evil.example/lex","hash":"$sha","size":100}},
                {"fromLang":"en","toLang":"sr","version":"2.0","fileType":"vocab","attachment":{"filename":"vocab.sr.spm","location":"models/sr.spm","hash":"not-a-sha","size":100}}
              ]
            }
            """.trimIndent()

        val catalog = parseBergamotCatalog(json)
        val enAz = catalog[BergamotPair("en", "az")]
        assertNotNull(enAz)
        assertEquals("2.1", enAz?.version)
        assertEquals(3, enAz?.files?.size)
        assertEquals("https://firefox-settings-attachments.cdn.mozilla.net/models/v2.bin", enAz?.model?.url)
        assertNull(catalog[BergamotPair("en", "sr")])
    }

    @Test
    fun comparesReleaseAndPreReleaseVersions() {
        assertTrue(compareModelVersions("2.1", "1.0") > 0)
        assertTrue(compareModelVersions("2.0", "2.0a1") > 0)
        assertTrue(compareModelVersions("2.10", "2.2") > 0)
        assertEquals(0, compareModelVersions("2.1", "2.1"))
    }

    @Test
    fun resolvesHybridMlKitHanLpAndBergamotRoutes() {
        // Traditional Chinese routes keep distinct cache target zh-TW and work even without Bergamot (32-bit).
        val enZhTw = resolveOnDeviceRouteOrNull("en", TRADITIONAL_CHINESE, bergamotSupported = false)
        assertEquals("zh-TW", enZhTw?.cacheTarget)
        assertEquals(OnDeviceRoute.MlKitDirect(MlKitPair("en", "zh"), convertTraditionalTaiwan = true), enZhTw?.route)

        val zhToZhTw = resolveOnDeviceRouteOrNull("zh-CN", TRADITIONAL_CHINESE, bergamotSupported = false)
        assertEquals(OnDeviceRoute.SimplifiedToTraditional, zhToZhTw?.route)

        val zhTwToZhTw = resolveOnDeviceRouteOrNull("zh-TW", TRADITIONAL_CHINESE, bergamotSupported = false)
        assertEquals(OnDeviceRoute.NoOp, zhTwToZhTw?.route)

        // Direct English <-> Bergamot extra language.
        val enAz = resolveOnDeviceRouteOrNull("en", "az", bergamotSupported = true)
        assertEquals(OnDeviceRoute.BergamotDirect(listOf(BergamotPair("en", "az"))), enAz?.route)
        assertNull(resolveOnDeviceRouteOrNull("en", "az", bergamotSupported = false))

        // Hybrid pivots through English.
        val jaAz = resolveOnDeviceRouteOrNull("ja", "az", bergamotSupported = true)
        assertEquals(
            OnDeviceRoute.MlKitThenBergamot(MlKitPair("ja", "en"), BergamotPair("en", "az")),
            jaAz?.route,
        )

        val azZhTw = resolveOnDeviceRouteOrNull("az", TRADITIONAL_CHINESE, bergamotSupported = true)
        assertEquals(
            OnDeviceRoute.BergamotThenMlKit(BergamotPair("az", "en"), MlKitPair("en", "zh"), convertTraditionalTaiwan = true),
            azZhTw?.route,
        )

        // Two Bergamot extra languages pivot via BergamotNative.pivot.
        val azSr = resolveOnDeviceRouteOrNull("az", "sr", bergamotSupported = true)
        assertEquals(
            OnDeviceRoute.BergamotDirect(listOf(BergamotPair("az", "en"), BergamotPair("en", "sr"))),
            azSr?.route,
        )

        // Online-only language stays unsupported offline (including same-language probes used by onlineOnlyError).
        assertNull(resolveOnDeviceRouteOrNull("en", "kk", bergamotSupported = true))
        assertNull(resolveOnDeviceRouteOrNull("kk", "kk", bergamotSupported = true))
    }

    @Test
    fun bergamotTranslatorLoadsPivotsEvictsAndReleasesMemory() =
        runBlocking {
            val dir = tempFolder.newFolder("translation-models")
            val catalogJson =
                writeFakeLocalModels(
                    dir,
                    listOf(
                        BergamotPair("en", "az"),
                        BergamotPair("az", "en"),
                        BergamotPair("en", "sr"),
                    ),
                )
            File(dir, "catalog.json").writeText(catalogJson)

            val fakeEngine = FakeBergamotEngine()
            val translator = BergamotTranslator(BergamotModelStore(dir), engine = fakeEngine, registerMemory = true)

            assertTrue(translator.isLanguageDownloaded("az", requireBoth = true))
            assertFalse(translator.isLanguageDownloaded("eu"))

            val direct = translator.translate(listOf(BergamotPair("en", "az")), "Hello")
            assertEquals("[1]Hello", direct)
            assertEquals(1, fakeEngine.activeHandles.size)

            val pivoted = translator.translate(listOf(BergamotPair("az", "en"), BergamotPair("en", "sr")), "Salam")
            assertEquals("[2->3]Salam", pivoted)
            // Stale en-az handle (1) was evicted when switching to az-en + en-sr.
            assertEquals(setOf(2L, 3L), fakeEngine.activeHandles)

            // BackgroundMemory frees all native handles cleanly.
            BackgroundMemory.releaseAll()
            assertTrue(fakeEngine.activeHandles.isEmpty())

            // Remove deletes model files on disk.
            translator.removeLanguage("az")
            assertFalse(translator.isLanguageDownloaded("az"))
        }

    private fun writeFakeLocalModels(
        root: File,
        pairs: List<BergamotPair>,
    ): String {
        val entries = mutableListOf<String>()
        for (pair in pairs) {
            val pairDir = File(root, "${pair.key}/2.0").apply { mkdirs() }
            val files =
                listOf(
                    "model" to "model.${pair.source}${pair.target}.bin",
                    "lex" to "lex.${pair.source}${pair.target}.bin",
                    "vocab" to "vocab.${pair.source}${pair.target}.spm",
                )
            for ((type, name) in files) {
                val content = "fake-$name".toByteArray()
                File(pairDir, name).writeBytes(content)
                val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
                entries +=
                    """{"fromLang":"${pair.source}","toLang":"${pair.target}","version":"2.0","fileType":"$type","attachment":{"filename":"$name","location":"models/$name","hash":"$sha","size":${content.size}}}"""
            }
        }
        return """{"data":[${entries.joinToString(",")}]}"""
    }

    private class FakeBergamotEngine : BergamotEngine {
        private var nextHandle = 1L
        val activeHandles = mutableSetOf<Long>()

        override fun loadModel(config: String): Long {
            val handle = nextHandle++
            activeHandles += handle
            return handle
        }

        override fun translate(
            model: Long,
            texts: Array<String>,
        ): Array<String> = texts.map { "[$model]$it" }.toTypedArray()

        override fun pivot(
            first: Long,
            second: Long,
            texts: Array<String>,
        ): Array<String> = texts.map { "[$first->$second]$it" }.toTypedArray()

        override fun releaseModel(model: Long) {
            activeHandles -= model
        }
    }
}
