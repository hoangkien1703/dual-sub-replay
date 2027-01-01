package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The licence screen shows the licences of what the APK actually contains. */
class LicenseAssetsTest {
    @Test
    fun sharedLicenceFilesExistAndTheGplIsGone() {
        for (name in LICENSE_ASSETS) {
            assertTrue(name, File("src/main/assets/$name").isFile)
        }
        assertFalse(File("src/main/assets/licenses/GPL-3.0.txt").exists())
        assertTrue("Apache License" in File("src/main/assets/licenses/libraries.txt").readText())
    }

    @Test
    fun onlyThePlayBuildListsThePlayCoreTerms() {
        assertEquals(
            LICENSE_ASSETS + GITHUB_TRANSLATION_LICENSE_ASSET + GITHUB_LICENSE_ASSET,
            licenseAssets(playBuild = false),
        )
        assertEquals(LICENSE_ASSETS + PLAY_LICENSE_ASSET, licenseAssets(playBuild = true))
        assertTrue("Play Core" in File("src/play/assets/$PLAY_LICENSE_ASSET").readText())
        assertFalse(File("src/main/assets/$PLAY_LICENSE_ASSET").exists())
    }

    @Test
    fun onlyTheGitHubBuildCreditsSponsorBlock() {
        assertTrue("SponsorBlock" in File("src/github/assets/$GITHUB_LICENSE_ASSET").readText())
        for (name in LICENSE_ASSETS) assertFalse(name, "SponsorBlock" in File("src/main/assets/$name").readText())
    }

    @Test
    fun onlyTheGitHubBuildHasMozillasEngineAndItsLicences() {
        val library = "libdualsub_bergamot.so"
        assertTrue(library in File("src/github/assets/$GITHUB_TRANSLATION_LICENSE_ASSET").readText())
        for (name in LICENSE_ASSETS) assertFalse(name, library in File("src/main/assets/$name").readText())
        assertTrue(File("src/github/jniLibs/arm64-v8a/$library").isFile)
        for (sources in listOf("src/main", "src/play")) {
            assertFalse(sources, File(sources).walk().any { it.name == library })
        }
    }

    @Test
    fun theLibrariesNoticeNamesOkHttpsPublicSuffixList() {
        val text = File("src/main/assets/licenses/libraries.txt").readText()
        assertTrue("https://publicsuffix.org" in text && "Mozilla Public License 2.0" in text)
    }

    @Test
    fun theTranslationNoticeNamesMlKitAndHasGooglesDisclaimer() {
        val text = File("src/main/assets/licenses/translation.txt").readText()
        assertTrue("ML Kit" in text)
        assertTrue("GOOGLE DISCLAIMS ALL WARRANTIES RELATED TO THE TRANSLATIONS" in text)
    }

    @Test
    fun noLicenceTextClaimsTheGpl() {
        val summaries = File("src/main/res").walk().filter { it.name == "strings_navigation.xml" }.toList()
        assertTrue(summaries.isNotEmpty())
        for (file in summaries) assertFalse(file.path, "GPL" in file.readText())
    }
}
