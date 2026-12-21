package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.ui.ModTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Tier 3's site rules (spec section 9): plain hosts, a hard block list, adapters as data, and one yes per site. */
class ModSitesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val store by lazy { ModStore(File(temp.root, "mods"), appVersion = 100) }

    private fun import(
        bytes: ByteArray,
        tier: ModTier = ModTier.SCRIPTS,
    ) = ModArchiveImporter(store).import(bytes.inputStream(), tier)

    private fun refused(
        bytes: ByteArray,
        tier: ModTier = ModTier.SCRIPTS,
    ): ModProblem = (import(bytes, tier) as ModImportResult.Refused).problem

    private fun siteMod(
        hosts: String = "\"example.org\", \"www.example.org\"",
        adapter: String = ADAPTER_JSON,
        script: String? = null,
        id: String = "test.sites",
    ): ByteArray {
        val capabilities = if (script == null) "\"site_adapter\"" else "\"site_adapter\", \"userscript\""
        val files = mutableListOf<Pair<String, Any?>>("manifest.json" to manifestJson(id, capabilities, ", \"hosts\": [$hosts]"))
        files += "site-adapter.json" to adapter
        script?.let { files += "script/main.js" to it }
        return zipOf(*files.toTypedArray())
    }

    @Test
    fun onlyPlainPublicHostsPass() {
        listOf("example.org", "www.example.org", "sub-1.example.co.uk", "xn--bcher-kva.example").forEach { assertTrue(it, isModHost(it)) }
        listOf("localhost", "127.0.0.1", "*.example.org", "Example.org", "example.org:8080", "exa_mple.org", "-x.org", "a.b.c.123")
            .forEach { assertFalse(it, isModHost(it)) }
    }

    @Test
    fun youTubeGoogleSignInAndBankSitesAreAlwaysBlocked() {
        listOf(
            "youtube.com",
            "m.youtube.com",
            "youtu.be",
            "google.com",
            "accounts.google.com",
            "www.google.com.vn",
            "mail.google.co.uk",
            "gmail.com",
            "login.example.org",
            "accounts.example.org",
            "auth.example.org",
            "sso.example.org",
            "vietcombank.com.vn",
            "online.mybank.example",
            "paypal.com",
            "www.paypal.com",
            "printer.local",
        ).forEach { assertTrue(it, isBlockedModHost(it)) }
        listOf("example.org", "www.example.org", "notgoogle.example", "learn.example.org").forEach { assertFalse(it, isBlockedModHost(it)) }
    }

    @Test
    fun aSiteModNeedsHostsAndOnlySiteModsMayNameThem() {
        assertEquals(ModProblem.BAD_MANIFEST, refused(zipOf("manifest.json" to manifestJson(capabilities = "\"site_adapter\""))))
        assertEquals(ModProblem.BAD_MANIFEST, refused(siteMod(hosts = "")))
        assertEquals(ModProblem.BAD_MANIFEST, refused(siteMod(hosts = "\"example.org\", \"example.org\"")))
        assertEquals(ModProblem.BAD_MANIFEST, refused(siteMod(hosts = "\"*.example.org\"")))
        val themeWithHosts = manifestJson(extra = ", \"hosts\": [\"example.org\"]")
        assertEquals(
            ModProblem.BAD_MANIFEST,
            refused(zipOf("manifest.json" to themeWithHosts, "theme.json" to THEME_JSON, "actions.json" to ACTIONS_JSON)),
        )
    }

    @Test
    fun aModThatNamesABlockedSiteIsRefusedWhole() {
        assertEquals(ModProblem.BLOCKED_SITE, refused(siteMod(hosts = "\"example.org\", \"m.youtube.com\"")))
        assertEquals(ModProblem.BLOCKED_SITE, refused(siteMod(hosts = "\"accounts.google.com\"")))
        assertTrue(store.installed().isEmpty())
    }

    @Test
    fun aSiteModNeedsThePageScriptsLevel() {
        val result = import(siteMod(), ModTier.WIDGETS) as ModImportResult.Refused
        assertEquals(ModProblem.NEEDS_TIER, result.problem)
        assertEquals(ModTier.SCRIPTS, result.neededTier)
    }

    @Test
    fun anAdapterIsCheckedDataOnly() {
        val hosts = listOf("example.org")
        val ok = parseSiteAdapter(ADAPTER_JSON, hosts) as ModCheck.Ok
        assertEquals(".captions-line", ok.value.captionSelector)
        assertEquals(listOf("*/subtitles/*.vtt"), ok.value.subtitleUrlPatterns)
        assertEquals(hosts, ok.value.hosts)

        fun problem(text: String) = (parseSiteAdapter(text, hosts) as ModCheck.Refused).problem
        assertEquals(ModProblem.NEWER_APP, problem("""{"videoSelector": "video"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"captionSelector": ".a", "script": "alert(1)"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"captionSelector": ".a{color:red}"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"captionSelector": 3}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"subtitleUrlPatterns": ["*"]}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"subtitleUrlPatterns": ["(a+)+$"]}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"customCss": "body{background:url(https://x.example/a.png)}"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"customCss": "body{background:u\\72l(x)}"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"customCss": "@import 'x.css';"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"customCss": "</style><script>"}"""))
        assertEquals(ModProblem.BAD_ADAPTER, problem("""{"captionSelector": ".a", "hosts": ["other.example"]}"""))
    }

    @Test
    fun anAddedSiteModRunsNowhereUntilTheLearnerAllowsASite() {
        val mod = (import(siteMod()) as ModImportResult.Installed).mod
        assertEquals(listOf("example.org", "www.example.org"), mod.manifest.hosts)
        assertTrue(mod.allowedHosts.isEmpty())
        store.setAllowedHosts("test.sites", setOf("example.org", "evil.example"))
        assertEquals(setOf("example.org"), store.installed().single().allowedHosts)
    }

    @Test
    fun anUpdateKeepsOnlyTheYesForSitesItStillNames() {
        import(siteMod())
        store.setAllowedHosts("test.sites", setOf("example.org", "www.example.org"))
        import(siteMod(hosts = "\"www.example.org\", \"learn.example.org\""))
        assertEquals(setOf("www.example.org"), store.installed().single().allowedHosts)
        store.remove("test.sites")
        import(siteMod())
        assertTrue(
            store
                .installed()
                .single()
                .allowedHosts
                .isEmpty(),
        )
    }

    @Test
    fun aPageScriptMustBeAPlainFileInsideScript() {
        val mod = (import(siteMod(script = "dsrMod.postCaption('hi');")) as ModImportResult.Installed).mod
        assertEquals(DEFAULT_USERSCRIPT, mod.manifest.userscript)
        assertTrue(isUserscriptPath("script/lines/main.js"))
        listOf("main.js", "script/../main.js", "script/.hidden.js", "script/main.ts", "widget/main.js").forEach {
            assertFalse(it, isUserscriptPath(it))
        }
        val missing = zipOf("manifest.json" to manifestJson(capabilities = "\"userscript\"", extra = ", \"hosts\": [\"example.org\"]"))
        assertEquals(ModProblem.BAD_SCRIPT, refused(missing))
        val outside =
            manifestJson(capabilities = "\"userscript\"", extra = ", \"hosts\": [\"example.org\"], \"userscript\": \"widget/main.js\"")
        assertEquals(ModProblem.BAD_SCRIPT, refused(zipOf("manifest.json" to outside, "widget/main.js" to "1")))
    }

    @Test
    fun theExampleSiteModsInTheDocsImport() {
        listOf("examples.heading_captions", "examples.page_script_captions").forEach { id ->
            val folder = File("../docs/examples/mods/${id.removePrefix("examples.").replace('_', '-')}")
            val files =
                folder
                    .walkTopDown()
                    .filter { it.isFile }
                    .sortedBy { it.path }
                    .map { it.relativeTo(folder).invariantSeparatorsPath to it.readText() }
                    .toList()
            assertTrue(id, files.isNotEmpty())
            val mod = (import(zipOf(*files.toTypedArray())) as ModImportResult.Installed).mod
            assertEquals(id, mod.manifest.id)
            assertEquals(listOf("example.com"), mod.manifest.hosts)
        }
        assertNull(store.installed().firstOrNull { it.allowedHosts.isNotEmpty() })
    }

    private companion object {
        const val ADAPTER_JSON =
            """{"captionSelector": ".captions-line", "subtitleUrlPatterns": ["*/subtitles/*.vtt"], "customCss": ".ads { display: none !important; }"}"""
    }
}
