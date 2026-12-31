package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.assistant.AI_CHATS_DIRECTORY
import com.kienhoang.dualsubreplay.assistant.AI_KEYS_PREFERENCES
import com.kienhoang.dualsubreplay.assistant.AI_MEMORY_DIRECTORY
import com.kienhoang.dualsubreplay.data.LINE_AUDIO_DIRECTORY
import com.kienhoang.dualsubreplay.data.LINE_PICTURE_DIRECTORY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Backups leave out the large downloads the app can fetch again, the WebView profile with the
 * YouTube/Google sign-in cookies, and the AI assistant's keys and chats, on every Android version.
 */
class BackupRulesTest {
    private val regenerable = setOf("japanese-dictionary/", "translation-models/")
    private val aiPrivate =
        setOf("sharedpref:$AI_KEYS_PREFERENCES.xml", "file:$AI_CHATS_DIRECTORY/", "file:$AI_MEMORY_DIRECTORY/")
    private val excluded =
        regenerable.map { "file:$it" }.toSet() + "root:app_webview/" + aiPrivate + "sharedpref:explore_places.xml"

    /**
     * The sentence clips and pictures for Anki cards and the learner's own font file (size), and the transcripts they
     * pasted (private), stay out of cloud backups; a phone-to-phone transfer keeps them, or a new phone would lose them.
     */
    private val transferOnly =
        setOf(
            "file:$LINE_AUDIO_DIRECTORY/",
            "file:$LINE_PICTURE_DIRECTORY/",
            "file:$SUBTITLE_FONT_DIRECTORY/",
            "file:my-transcripts/",
        )

    @Test
    fun everyBackupPathLeavesOutTheDownloadsTheWebViewProfileAndAiData() {
        assertEquals(excluded + transferOnly, excludedPaths(rules("backup_rules.xml")))
        val extraction = rules("data_extraction_rules.xml")
        for ((section, expected) in listOf("cloud-backup" to excluded + transferOnly, "device-transfer" to excluded)) {
            val element = extraction.getElementsByTagName(section).item(0) as Element
            assertEquals(section, expected, excludedPaths(element))
        }
    }

    @Test
    fun excludedFoldersAreTheOnesTheAppDownloadsInto() {
        val viewModel = File("src/main/java/com/kienhoang/dualsubreplay/ui/AppViewModel.kt").readText()
        for (path in regenerable) {
            assertTrue(path, "File(application.filesDir, \"${path.removeSuffix("/")}\")" in viewModel)
        }
    }

    @Test
    fun theManifestUsesBothRuleFiles() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android:fullBackupContent=\"@xml/backup_rules\"" in manifest)
        assertTrue("android:dataExtractionRules=\"@xml/data_extraction_rules\"" in manifest)
    }

    private fun rules(name: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(File("src/main/res/xml/$name"))
            .documentElement

    private fun excludedPaths(parent: Element): Set<String> {
        val excludes = parent.getElementsByTagName("exclude")
        return (0 until excludes.length)
            .map { excludes.item(it) as Element }
            .map { "${it.getAttribute("domain")}:${it.getAttribute("path")}" }
            .toSet()
    }
}
