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
        assertEquals(LICENSE_ASSETS, licenseAssets(playBuild = false))
        assertEquals(LICENSE_ASSETS + PLAY_LICENSE_ASSET, licenseAssets(playBuild = true))
        assertTrue("Play Core" in File("src/play/assets/$PLAY_LICENSE_ASSET").readText())
        assertFalse(File("src/main/assets/$PLAY_LICENSE_ASSET").exists())
    }

    @Test
    fun theTranslationNoticeNamesMlKit() {
        assertTrue("ML Kit" in File("src/main/assets/licenses/translation.txt").readText())
    }

    @Test
    fun noLicenceTextClaimsTheGpl() {
        val summaries = File("src/main/res").walk().filter { it.name == "strings_navigation.xml" }.toList()
        assertTrue(summaries.isNotEmpty())
        for (file in summaries) assertFalse(file.path, "GPL" in file.readText())
    }
}
