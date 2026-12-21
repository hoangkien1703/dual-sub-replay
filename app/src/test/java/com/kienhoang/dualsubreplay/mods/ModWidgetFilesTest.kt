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

/** Where a widget may load from and navigate to (spec section 5.3), and how widget mods import. */
class ModWidgetFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val store by lazy { ModStore(File(temp.root, "mods"), appVersion = 100) }

    private fun widgetManifest(extra: String = "") =
        manifestJson("test.quiz", "\"widget\"", ", \"permissions\": [\"read_subtitles\"]$extra")

    @Test
    fun onlyTheModsOwnWidgetFolderIsAPage() {
        assertTrue(isModWidgetPage("https://mod.dsr.local/test.quiz/widget/index.html", "test.quiz"))
        assertTrue(isModWidgetPage("https://mod.dsr.local/test.quiz/widget/app.js?v=2", "test.quiz"))
        assertFalse(isModWidgetPage("https://mod.dsr.local/other.mod/widget/index.html", "test.quiz"))
        assertFalse(isModWidgetPage("https://mod.dsr.local/test.quiz/manifest.json", "test.quiz"))
        assertFalse(isModWidgetPage("https://mod.dsr.local/test.quiz/widget/../manifest.json", "test.quiz"))
        assertFalse(isModWidgetPage("https://mod.dsr.local/test.quiz/widget/%2e%2e/manifest.json", "test.quiz"))
        assertFalse(isModWidgetPage("http://mod.dsr.local/test.quiz/widget/index.html", "test.quiz"))
        assertFalse(isModWidgetPage("https://mod.dsr.local:8443/test.quiz/widget/index.html", "test.quiz"))
        assertFalse(isModWidgetPage("https://user@mod.dsr.local/test.quiz/widget/index.html", "test.quiz"))
        assertFalse(isModWidgetPage("https://example.com/test.quiz/widget/index.html", "test.quiz"))
        assertFalse(isModWidgetPage("intent://scan/#Intent;end", "test.quiz"))
        assertFalse(isModWidgetPage("javascript:alert(1)", "test.quiz"))
        assertFalse(isModWidgetPage("file:///sdcard/test.quiz/widget/index.html", "test.quiz"))
    }

    @Test
    fun filesAreServedOnlyFromInsideTheFolder() {
        val mod = temp.newFolder("test.quiz")
        val widget = File(mod, "widget").apply { mkdirs() }
        File(widget, "index.html").writeText("<p>hi</p>")
        File(widget, ".hidden.js").writeText("x")
        File(widget, "notes.md").writeText("x")
        File(mod, "manifest.json").writeText("{}")
        assertEquals("index.html", modWidgetFile(widget, "index.html")?.name)
        assertNull(modWidgetFile(widget, "../manifest.json"))
        assertNull(modWidgetFile(widget, ".hidden.js"))
        assertNull(modWidgetFile(widget, "notes.md"))
        assertNull(modWidgetFile(widget, "missing.css"))
        assertNull(modWidgetFile(widget, "/etc/hosts"))
        assertEquals("text/javascript", modWidgetMimeType("app.js"))
        assertNull(modWidgetMimeType("app.dex"))
    }

    @Test
    fun theCspShutsOutTheNetwork() {
        assertTrue("connect-src 'none'" in MOD_WIDGET_CSP)
        assertTrue("script-src 'self'" in MOD_WIDGET_CSP)
        assertTrue("frame-ancestors 'none'" in MOD_WIDGET_CSP)
        assertEquals(MOD_WIDGET_CSP, MOD_WIDGET_HEADERS["Content-Security-Policy"])
    }

    @Test
    fun aWidgetModImportsAtTheWidgetsLevelOnly() {
        val bytes = zipOf("manifest.json" to widgetManifest(), "widget/index.html" to "<p>quiz</p>", "widget/app.js" to "1")
        val low = ModArchiveImporter(store).import(bytes.inputStream(), ModTier.THEMES) as ModImportResult.Refused
        assertEquals(ModTier.WIDGETS, low.neededTier)
        val mod = (ModArchiveImporter(store).import(bytes.inputStream(), ModTier.WIDGETS) as ModImportResult.Installed).mod
        assertEquals(DEFAULT_WIDGET_ENTRY, mod.manifest.widgetEntry)
        assertEquals(setOf(ModPermission.READ_SUBTITLES), mod.manifest.permissions)
        assertEquals(listOf(ModWidgetChip("test.quiz", "Test Ocean")), modLookFor(store.installed(), ModTier.WIDGETS).widgets)
        assertTrue(modLookFor(store.installed(), ModTier.THEMES).widgets.isEmpty())
    }

    @Test
    fun aMissingOrOddWidgetPageIsRefused() {
        fun refused(vararg files: Pair<String, Any?>) =
            (ModArchiveImporter(store).import(zipOf(*files).inputStream(), ModTier.WIDGETS) as ModImportResult.Refused).problem
        assertEquals(ModProblem.BAD_WIDGET, refused("manifest.json" to widgetManifest()))
        assertEquals(
            ModProblem.BAD_WIDGET,
            refused("manifest.json" to widgetManifest(", \"widgetEntry\": \"widget/../index.html\""), "widget/index.html" to "x"),
        )
        assertEquals(
            ModProblem.BAD_WIDGET,
            refused("manifest.json" to widgetManifest(", \"widgetEntry\": \"index.html\""), "index.html" to "x"),
        )
        assertEquals(
            ModProblem.BAD_WIDGET,
            refused("manifest.json" to widgetManifest(", \"widgetEntry\": \"widget/app.js\""), "widget/app.js" to "x"),
        )
    }

    @Test
    fun theExampleWidgetModInTheDocsImports() {
        val folder = File("../docs/examples/mods/line-flash-quiz")
        val files =
            folder
                .walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.path }
                .map { it.relativeTo(folder).invariantSeparatorsPath to it.readText() }
                .toList()
        assertTrue(files.any { it.first == "widget/app.js" })
        val mod =
            (
                ModArchiveImporter(
                    store,
                ).import(zipOf(*files.toTypedArray()).inputStream(), ModTier.WIDGETS) as ModImportResult.Installed
            ).mod
        assertEquals("examples.line_flash_quiz", mod.manifest.id)
        assertEquals(setOf(ModPermission.READ_SUBTITLES, ModPermission.CONTROL_PLAYBACK), mod.manifest.permissions)
        assertTrue(File(store.dir, "examples.line_flash_quiz/widget/index.html").isFile)
    }
}
