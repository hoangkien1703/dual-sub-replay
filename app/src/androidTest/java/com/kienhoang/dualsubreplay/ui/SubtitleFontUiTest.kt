package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Settings → Subtitle text → Subtitle font (asked for by two learners, 2026-12-23). */
class SubtitleFontUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val fontFolder = File(context.filesDir, SUBTITLE_FONT_DIRECTORY)
    private val picked = File(context.cacheDir, "My Font.ttf")

    /** One of the phone's own fonts, handed to the app as a file the learner picked: narrow letters, unlike the app's font. */
    private fun pickAFont(): Boolean {
        val font = File("/system/fonts").listFiles().orEmpty().first { it.name in listOf("CutiveMono.ttf", "DroidSansMono.ttf") }
        font.copyTo(picked, overwrite = true)
        return SubtitleFonts.pick(context, Uri.fromFile(picked))
    }

    @Before
    @After
    fun theAppFont() {
        preferences
            .edit()
            .remove(SUBTITLE_FONT_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
        SubtitleFonts.load(context)
        picked.delete()
    }

    private fun showTranscript() {
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        CompactSubtitleCard(
                            SubtitleSegment(1, 0, 2_000, "Little by little, will win", "Từng chút một, rồi sẽ thắng"),
                            false,
                            1f,
                            {},
                        )
                        CompactSubtitleCard(
                            SubtitleSegment(2, 2_000, 4_000, "毎日少しずつ練習します", "I practice a little every day"),
                            true,
                            1f,
                            {},
                            wordLearningEnabled = true,
                            resolvedSourceLanguage = "ja",
                            targetLanguage = "en",
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun lineWidth(text: String = "Little by little, will win"): Float =
        composeRule
            .onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .size.width
            .toFloat()

    @Test
    fun aPickedFontDrawsTheSubtitleLinesAndTheAppFontComesBack() {
        showTranscript()
        val withTheAppFont = lineWidth()
        saveUiEvidence("subtitle-font-app-dark", composeRule.onRoot().captureToImage())

        assertTrue(pickAFont())
        composeRule.waitUntil(5_000) { lineWidth() != withTheAppFont }
        assertNotEquals(withTheAppFont, lineWidth())
        // The app keeps its own copy, so the picked file can go.
        picked.delete()
        assertEquals(1, fontFolder.listFiles().orEmpty().size)
        saveUiEvidence("subtitle-font-own-dark", composeRule.onRoot().captureToImage())

        // "Reset all settings" and "Use the app font" both take the setting off.
        preferences.edit().remove(SUBTITLE_FONT_PREFERENCE).commit()
        composeRule.waitUntil(5_000) { lineWidth() == withTheAppFont }
        composeRule.waitUntil(5_000) { !fontFolder.exists() }
    }

    /** Explore draws its own line over a phone video, small on the page and larger in full screen. */
    @Test
    fun aPickedFontDrawsExploresLineOverTheVideoToo() {
        val small = SubtitleSegment(1, 0, 2_000, "Little by little, will win", "Từng chút một, rồi sẽ thắng")
        val fullScreen = SubtitleSegment(2, 2_000, 4_000, "Practice makes perfect", "Có công mài sắt, có ngày nên kim")
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        VideoLine(small, compact = true, modifier = Modifier)
                        VideoLine(fullScreen, compact = false, modifier = Modifier)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val texts = listOf(small, fullScreen).flatMap { listOf(it.originalText, checkNotNull(it.translatedText)) }
        val withTheAppFont = texts.map(::lineWidth)

        assertTrue(pickAFont())
        composeRule.waitUntil(5_000) { texts.map(::lineWidth).zip(withTheAppFont).all { (own, app) -> own != app } }
        saveUiEvidence("subtitle-font-own-explore", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theLightThemeShowsTheFontToo() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        assertTrue(pickAFont())
        showTranscript()
        saveUiEvidence("subtitle-font-own-light", composeRule.onRoot().captureToImage())
    }

    @Test
    fun aFileThatIsNotAFontChangesNothing() {
        assertTrue(pickAFont())
        val before = preferences.getString(SUBTITLE_FONT_PREFERENCE, null)
        picked.writeText("This is not a font.")
        assertFalse(SubtitleFonts.pick(context, Uri.fromFile(picked)))
        assertFalse(SubtitleFonts.pick(context, Uri.fromFile(File(context.cacheDir, "missing.ttf"))))
        assertEquals(before, preferences.getString(SUBTITLE_FONT_PREFERENCE, null))
        assertEquals(1, fontFolder.listFiles().orEmpty().size)
    }

    @Test
    fun aBadFilePickedInTheSameMillisecondKeepsTheActiveFont() {
        assertTrue(pickAFont())
        val before = checkNotNull(preferences.getString(SUBTITLE_FONT_PREFERENCE, null))
        val activeId = checkNotNull(storedSubtitleFont(before)).id
        picked.writeText("This is not a font.")
        assertFalse(SubtitleFonts.pick(context, Uri.fromFile(picked), nowMs = activeId.toLong()))
        assertEquals(before, preferences.getString(SUBTITLE_FONT_PREFERENCE, null))
        val activeCopy = File(fontFolder, activeId)
        assertTrue(activeCopy.isFile)
        assertNotNull(Typeface.Builder(activeCopy).build())
        assertEquals(1, fontFolder.listFiles().orEmpty().size)
    }

    @Test
    fun aMissingCopyFallsBackToTheAppFont() {
        preferences.edit().putString(SUBTITLE_FONT_PREFERENCE, StoredSubtitleFont("1", "Gone").asPreference()).commit()
        assertNull(SubtitleFonts.load(context))
        showTranscript()
        composeRule.onNodeWithText("Little by little, will win", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theSettingNamesTheFontAndTakesItOff() {
        assertTrue(pickAFont())
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("settings_section_reading").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_font_reset").performScrollTo()
        composeRule.onNodeWithTag("subtitle_font_name").assertTextEquals("My Font")
        saveUiEvidence("settings-subtitle-font")

        composeRule.onNodeWithTag("subtitle_font_reset").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasTestTag("subtitle_font_reset")).fetchSemanticsNodes().isEmpty()
        }
        composeRule
            .onNodeWithTag("subtitle_font_name")
            .assertTextEquals(context.getString(R.string.settings_subtitle_font_default))
        assertNull(preferences.getString(SUBTITLE_FONT_PREFERENCE, null))
    }

    @Test
    fun leftoverFontFilesAreCleanedUpOnStartAndWhenAnActiveFontLoads() {
        // Leftover file with no font set (e.g. app killed mid-copy or after reset) is cleaned on start.
        fontFolder.mkdirs()
        val orphan = File(fontFolder, "999").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(orphan.isFile)
        showTranscript()
        composeRule.waitUntil(5_000) { !fontFolder.exists() }

        // Leftover file beside an active font is removed by load() while keeping the active font intact.
        assertTrue(pickAFont())
        val activeId = checkNotNull(storedSubtitleFont(preferences.getString(SUBTITLE_FONT_PREFERENCE, null))).id
        val stray = File(fontFolder, "888").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        assertTrue(stray.isFile)
        assertNotNull(SubtitleFonts.load(context))
        assertFalse(stray.exists())
        assertTrue(File(fontFolder, activeId).isFile)
    }

    @Test
    fun anUnsupportedUriReturnsFalseWithoutCrashingOrDroppingTheActiveFont() {
        assertTrue(pickAFont())
        val before = preferences.getString(SUBTITLE_FONT_PREFERENCE, null)
        assertFalse(SubtitleFonts.pick(context, Uri.parse("http://example.invalid/font.ttf")))
        assertFalse(SubtitleFonts.pick(context, Uri.parse("content://com.kienhoang.dualsubreplay.missing/font.ttf")))
        assertEquals(before, preferences.getString(SUBTITLE_FONT_PREFERENCE, null))
        assertEquals(1, fontFolder.listFiles().orEmpty().size)
    }
}
