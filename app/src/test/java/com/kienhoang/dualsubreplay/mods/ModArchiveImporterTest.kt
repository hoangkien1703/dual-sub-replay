package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.ui.ModTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ModArchiveImporterTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val store by lazy { ModStore(File(temp.root, "mods"), appVersion = 100) }

    private fun import(
        bytes: ByteArray,
        tier: ModTier = ModTier.THEMES,
    ) = ModArchiveImporter(store).import(bytes.inputStream(), tier)

    private fun refused(
        bytes: ByteArray,
        tier: ModTier = ModTier.THEMES,
    ): ModProblem = (import(bytes, tier) as ModImportResult.Refused).problem

    private fun leftovers() =
        store.dir
            .listFiles()
            .orEmpty()
            .filter { it.name.startsWith(".staging") || it.name.startsWith(".old") }

    @Test
    fun aValidModInstallsUnderItsIdAndStartsOn() {
        val result = import(oceanMod()) as ModImportResult.Installed
        assertFalse(result.replaced)
        assertEquals("test.ocean", result.mod.manifest.id)
        assertTrue(File(store.dir, "test.ocean/theme.json").isFile)
        val mod = store.installed().single()
        assertTrue(mod.enabled)
        assertEquals(65, mod.theme?.boxOpacity)
        assertEquals("nuance", mod.actions.single().id)
        assertTrue(leftovers().isEmpty())
    }

    /** The two mods the website's guide offers, exactly as people download them. */
    @Test
    fun theModsOnTheWebsitesGuideImport() {
        val downloads =
            File("../site/mods")
                .listFiles()
                .orEmpty()
                .filter { it.extension == "dsrmod" }
                .map { (import(it.readBytes(), ModTier.WIDGETS) as ModImportResult.Installed).mod }
        assertEquals(
            mapOf("examples.ocean_high_contrast" to ModTier.THEMES, "examples.line_flash_quiz" to ModTier.WIDGETS),
            downloads.associate { it.manifest.id to it.manifest.tier },
        )
        assertTrue(downloads.all { it.problem == null })
    }

    @Test
    fun theExampleModInTheDocsImports() {
        val folder = File("../docs/examples/mods/ocean-high-contrast")
        val files =
            folder
                .listFiles()
                .orEmpty()
                .sortedBy { it.name }
                .map { it.name to it.readText() }
        assertTrue(files.isNotEmpty())
        val mod = (import(zipOf(*files.toTypedArray())) as ModImportResult.Installed).mod
        assertEquals("examples.ocean_high_contrast", mod.manifest.id)
        assertEquals(85, mod.theme?.boxOpacity)
        assertEquals(2, mod.actions.size)
    }

    @Test
    fun aZippedFolderIsReadFromInsideTheFolder() {
        val bytes =
            zipOf(
                "ocean/" to null,
                "ocean/manifest.json" to manifestJson(),
                "ocean/theme.json" to THEME_JSON,
                "ocean/actions.json" to ACTIONS_JSON,
                "__MACOSX/ocean/._manifest.json" to "junk",
                "ocean/.DS_Store" to "junk",
            )
        assertTrue(import(bytes) is ModImportResult.Installed)
        assertEquals(setOf("manifest.json", "theme.json", "actions.json"), File(store.dir, "test.ocean").list()!!.toSet())
    }

    @Test
    fun zipSlipAndOddPathsAreRefused() {
        listOf("../evil.json", "/abs.json", "a/../../evil.json", "a\\b.json", "C:/x.json", "a//b.json", ".hidden.json").forEach {
            assertEquals(it, ModProblem.UNSAFE_PATH, refused(zipOf("manifest.json" to manifestJson(), it to "{}")))
        }
        assertFalse(File(temp.root, "evil.json").exists())
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun appCodeAndUnknownFileTypesAreRefused() {
        listOf("classes.dex", "lib/x.so", "a.apk", "b.jar", "C.class", "run.sh", "noextension").forEach {
            assertEquals(it, ModProblem.BLOCKED_FILE, refused(zipOf("manifest.json" to manifestJson(), it to "x")))
        }
    }

    @Test
    fun sizesAreMeasuredWhileInflating() {
        val bomb = ByteArray((MAX_MOD_FILE_BYTES + 1).toInt())
        assertEquals(ModProblem.TOO_BIG, refused(zipOf("manifest.json" to manifestJson(), "big.txt" to bomb)))
        val nearlyFull = ByteArray((MAX_MOD_FILE_BYTES - 10).toInt())
        val total = zipOf("manifest.json" to manifestJson(), "a.txt" to nearlyFull, "b.txt" to nearlyFull, "c.txt" to nearlyFull)
        assertEquals(ModProblem.TOO_BIG, refused(total))
        val many = (1..MAX_MOD_FILES).map { "f$it.txt" to "x" }.toTypedArray()
        assertEquals(ModProblem.TOO_BIG, refused(zipOf("manifest.json" to manifestJson(), *many)))
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun badManifestsFailClosed() {
        assertEquals(ModProblem.NOT_A_MOD, refused(zipOf("readme.txt" to "hi")))
        assertEquals(ModProblem.NOT_A_MOD, refused("not a zip at all".toByteArray()))
        assertEquals(ModProblem.NEWER_APP, refused(zipOf("manifest.json" to manifestJson(capabilities = "\"native_code\""))))
        assertEquals(ModProblem.NEWER_APP, refused(zipOf("manifest.json" to manifestJson(extra = ", \"minAppVersion\": 101"))))
        assertEquals(
            ModProblem.UNKNOWN_PERMISSION,
            refused(
                zipOf(
                    "manifest.json" to manifestJson(capabilities = "\"actions\"", extra = ", \"permissions\": [\"read_cookies\"]"),
                    "actions.json" to ACTIONS_JSON,
                ),
            ),
        )
        assertEquals(ModProblem.BAD_THEME, refused(zipOf("manifest.json" to manifestJson())))
    }

    @Test
    fun aModAboveTheChosenLevelIsRefusedWithTheLevelItNeeds() {
        val result = import(oceanMod(), ModTier.OFF) as ModImportResult.Refused
        assertEquals(ModProblem.NEEDS_TIER, result.problem)
        assertEquals(ModTier.THEMES, result.neededTier)
        assertTrue(store.installed().isEmpty())
    }

    @Test
    fun aFailedReimportKeepsTheInstalledCopy() {
        import(oceanMod())
        val broken =
            zipOf(
                "manifest.json" to manifestJson(),
                "theme.json" to """{"palette": {"surface": "blue"}}""",
                "actions.json" to ACTIONS_JSON,
            )
        assertEquals(ModProblem.BAD_THEME, refused(broken))
        assertEquals(
            65,
            store
                .installed()
                .single()
                .theme
                ?.boxOpacity,
        )
        val again = import(oceanMod()) as ModImportResult.Installed
        assertTrue(again.replaced)
        assertEquals(1, store.installed().size)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun onlyOneThemeModStaysOnAndResetTurnsThemesOff() {
        import(oceanMod("test.first"))
        import(oceanMod("test.second"))
        assertEquals(listOf("test.second"), store.installed().filter { it.enabled }.map { it.manifest.id })
        store.setEnabled("test.first", true)
        assertEquals(listOf("test.first"), store.installed().filter { it.enabled }.map { it.manifest.id })
        store.turnOffThemes()
        assertTrue(store.installed().none { it.enabled })
        store.remove("test.first")
        assertEquals(listOf("test.second"), store.installed().map { it.manifest.id })
    }

    @Test
    fun aModThatNoLongerReadsShowsOffWithItsProblem() {
        import(oceanMod())
        File(store.dir, "test.ocean/theme.json").writeText("{")
        val mod = store.installed().single()
        assertFalse(mod.enabled)
        assertEquals(ModProblem.BAD_THEME, mod.problem)
        assertEquals(ModLook(), modLookFor(store.installed(), ModTier.SCRIPTS))
    }
}
