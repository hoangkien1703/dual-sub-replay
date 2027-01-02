package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.GEMINI_AUDIO_RATE
import com.kienhoang.dualsubreplay.data.LocalTranscript
import com.kienhoang.dualsubreplay.data.LocalTranscriptSource
import com.kienhoang.dualsubreplay.data.LocalVideo
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.localVideoId
import com.kienhoang.dualsubreplay.data.wavFile
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Explore: videos saved on the phone with dual subtitles (docs/specs/2026-12-19-explore-local-video.md). */
class ExploreUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val store = exploreStore(context)

    // No real file: the player shows its message and the subtitle lines still show and translate.
    private val uri = "content://com.kienhoang.dualsubreplay.test/video/1"
    private val video = LocalVideo(localVideoId(uri), uri, "Tokyo walk.mp4", positionMs = 65_000L, durationMs = 600_000L)

    private val translations =
        mapOf(
            "こんにちは、元気ですか？" to "Hello, how are you?",
            "今日は駅まで歩きます。" to "Today I'll walk to the station.",
            "transport" to "vận chuyển",
            "deport" to "trục xuất",
            "deportation" to "sự trục xuất",
            "export" to "xuất khẩu",
            "exporting" to "đang xuất khẩu",
            "import" to "nhập khẩu",
            "importance" to "tầm quan trọng",
            "important" to "quan trọng",
            "importantly" to "một cách quan trọng",
            "importer" to "nhà nhập khẩu",
        )

    private var selected: com.kienhoang.dualsubreplay.data.LearningWordSelection? = null
    private val actions =
        ExploreActions(
            transcribe = { _, _ -> AiSubtitlePart("ja", emptyList()) },
            translate = { _, _, lines -> lines.map(translations::get) },
            selectWord = { selected = it },
        )

    @Before
    fun seed() {
        // The phone's files are on Explore's second tab; the first one has the video shelves (ExploreVideoShelvesUiTest).
        preferences.edit().putBoolean(EXPLORE_FILES_TAB_PREFERENCE, true).commit()
        store.saveRecent(listOf(video))
        store.saveTranscript(
            video.id,
            LocalTranscript(
                source = LocalTranscriptSource.FILE,
                language = "ja",
                cues =
                    listOf(
                        RawCaptionCue(60_000L, 63_000L, "こんにちは、元気ですか？"),
                        RawCaptionCue(64_000L, 68_000L, "今日は駅まで歩きます。"),
                    ),
            ),
        )
    }

    @After
    fun forget() {
        WebTabIcons.clear(context)
        store.saveRecent(emptyList())
        store.deleteTranscript(video.id)
        context
            .getSharedPreferences("explore_places", Context.MODE_PRIVATE)
            .edit()
            .remove("layout_${video.id}mode")
            .remove("layout_${video.id}")
            .remove("speed_${video.id}")
            .remove("sync_${video.id}")
            .commit()
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(EXPLORE_FILES_TAB_PREFERENCE)
            .commit()
    }

    private fun light() {
        composeRule.runOnIdle {
            preferences
                .edit()
                .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
                .commit()
        }
        composeRule.waitForIdle()
    }

    private fun showExplore(
        target: String = "en",
        tabs: BrowserTabs = BrowserTabs(),
    ) {
        composeRule.setContent {
            DualSubTheme {
                ExplorePage(DualSubUiState(sourcePreference = "ja", targetLanguage = target, browserTabs = tabs), actions) {}
            }
        }
    }

    /** The page reads its recent list off the main thread, which the test rule doesn't wait for by itself. */
    private fun waitForRecent(video: LocalVideo) =
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodesWithTag("explore_recent_${video.id}").fetchSemanticsNodes().isNotEmpty()
        }

    private fun openRecent(video: LocalVideo) {
        waitForRecent(video)
        composeRule.onNodeWithTag("explore_recent_${video.id}").performClick()
    }

    @Test
    fun dictionaryOpensAnEnglishFamily() {
        showExplore("vi")
        // Explore renders only its header until the video catalog finishes loading.
        composeRule.waitUntil(10_000L) { composeRule.onAllNodesWithTag("explore_dictionary").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("explore_dictionary").performClick()
        composeRule.onNodeWithTag("dictionary_query").performTextInput("port")
        composeRule.waitUntil(10000) { composeRule.onAllNodesWithTag("dictionary_part_port").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("dictionary_part_port").performClick()
        composeRule.onNodeWithText("transport").assertIsDisplayed()
        composeRule.onNodeWithText("port — mang").assertIsDisplayed()
        composeRule.waitUntil(10_000L) { composeRule.onAllNodes(hasText("vận chuyển")).fetchSemanticsNodes().isNotEmpty() }
        saveUiEvidence("explore-dictionary")
        light()
        saveUiEvidence("explore-dictionary-light")
        composeRule.onNodeWithText("transport").performClick()
        composeRule.runOnIdle {
            assertEquals("transport", selected?.token?.text)
            assertEquals("en", selected?.wordLanguage)
            assertEquals("vi", selected?.meaningLanguage)
            assertEquals(null, selected?.videoId)
        }
    }

    @Test
    fun homeOffersAVideoFromThePhoneAndRemembersWhereYouStopped() {
        showExplore()
        waitForRecent(video)
        composeRule.onNodeWithTag("explore_open_video").assertIsDisplayed()
        composeRule.onNodeWithText("(beta)").assertIsDisplayed()
        composeRule.onNodeWithText("Recent files").assertIsDisplayed()
        composeRule.onNodeWithText("Tokyo walk.mp4").assertIsDisplayed()
        composeRule.onNodeWithText("Stopped at 1:05").assertIsDisplayed()
        saveUiEvidence("explore-home-dark")
        light()
        saveUiEvidence("explore-home-light")
    }

    @Test
    fun continueSectionShowsExploreWebTabLogos() {
        val logoBitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        Canvas(logoBitmap).drawCircle(
            24f,
            24f,
            20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(66, 133, 244)
            },
        )
        WebTabIcons.put(
            "https://www.google.com/search?q=japanese",
            WebTabIcon(logoBitmap.asImageBitmap(), WebIconContrast.NEUTRAL),
        )
        val openTabs =
            BrowserTabs()
                .opened("https://m.youtube.com/watch?v=dQw4w9WgXcQ")!!
                .withActiveTitle("YouTube study video")
                .opened("https://noicon.example.org/watch", webBrowser = true)!!
                .withActiveTitle("Example Episode 1")
                .opened("https://www.google.com/search?q=japanese", webBrowser = true)!!
                .withActiveTitle("Google")
        showExplore(tabs = openTabs)
        waitForRecent(video)
        composeRule.onNodeWithTag("explore_home").performScrollToNode(hasText("Google"))
        composeRule.onNodeWithTag("explore_continue_tab_logo_3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("explore_continue_tab_logo_2", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("explore_continue_tab_logo_1", useUnmergedTree = true).assertDoesNotExist()
        saveUiEvidence("explore-continue-web-logos-dark")
        light()
        saveUiEvidence("explore-continue-web-logos-light")
    }

    @Test
    fun aRecentVideoOpensWithItsSubtitlesTranslated() {
        showExplore()
        openRecent(video)
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasText("Hello, how are you?")).fetchSemanticsNodes().isNotEmpty()
        }
        saveUiEvidence("explore-player-compact")
        saveUiMotion("explore-minimize", composeRule, captureDisplay = true) {
            composeRule.onNodeWithTag("subtitle_panel_close").performClick()
        }
        composeRule.onNodeWithTag("explore_lines").assertDoesNotExist()
        composeRule.onNodeWithTag("show_subtitles").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("explore_lines").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.player_subtitle_settings)).performClick()
        composeRule.onNodeWithTag("quick_language_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("source_language_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("target_language_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_source").performScrollTo().performClick()
        composeRule.onNodeWithTag("explore_add_subtitles").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_remove_subtitles").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("explore_sync_later").performScrollTo().assertIsDisplayed()
        saveUiEvidence("explore-video-dark")
        light()
        saveUiEvidence("explore-video-light")
    }

    @Test
    fun videoMenuKeepsSizingAndStudyOutOfQuickSettings() {
        showExplore()
        openRecent(video)
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodesWithTag("explore_lines").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("explore_video_menu").performClick()
        composeRule.onNodeWithText(context.getString(R.string.explore_study)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.explore_fit)).assertIsDisplayed()
        saveUiEvidence("explore-video-menu")
        composeRule.onNodeWithText(context.getString(R.string.explore_original)).performClick()
        composeRule.onNodeWithTag("explore_lines").assertIsDisplayed()
    }

    @Test
    fun speedAndTimingBelongToTheFileAndRemovalResetsTiming() {
        runBlocking {
            fun session() = ExploreSession(context, video, store, actions, this, "ja", "en")
            val first = session()
            first.load()
            first.shiftSubtitleOffset(500L)
            val reopened = session()
            reopened.load()
            assertEquals(500L, reopened.subtitleOffsetMs)
            reopened.removeSubtitles()
            assertEquals(0L, reopened.subtitleOffsetMs)
            val layout = VideoLayout(context, video.id)
            layout.cycleSpeed()
            assertEquals(1.25f, VideoLayout(context, video.id).speed, 0f)
            assertEquals(1f, VideoLayout(context, "different-local-file").speed, 0f)
        }
    }

    /** jhonecard, #81: an MP3 podcast opens like a video, with its lines, and a note where the picture would be. */
    @Test
    fun anAudioFilePlaysWithItsSubtitles() {
        val folder = File(context.filesDir, "line-audio").apply { mkdirs() }
        val file = File(folder, "explore-ui-test.wav").apply { writeBytes(wavFile(ShortArray(GEMINI_AUDIO_RATE * 60))) }
        val address = FileProvider.getUriForFile(context, "${context.packageName}.cardaudio", file).toString()
        val sound = LocalVideo(localVideoId(address), address, "Podcast.wav")
        try {
            store.saveRecent(listOf(sound))
            store.saveTranscript(
                sound.id,
                LocalTranscript(LocalTranscriptSource.FILE, "ja", listOf(RawCaptionCue(0L, 59_000L, "こんにちは、元気ですか？"))),
            )
            showExplore()
            openRecent(sound)
            // The note only shows once the file has opened, is playing, and the controls have gone.
            composeRule.waitUntil(20_000L) {
                composeRule.onAllNodesWithTag("explore_sound_only").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodes(hasText("Hello, how are you?")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("explore_error").assertDoesNotExist()
            saveUiEvidence("explore-audio-dark")
            light()
            saveUiEvidence("explore-audio-light")
        } finally {
            store.deleteTranscript(sound.id)
            file.delete()
        }
    }

    @Test
    fun longLanguageNamesWrapAndRemovingSubtitlesAsksFirst() {
        showExplore(target = "vi")
        openRecent(video)
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasText("Hello, how are you?")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.player_subtitle_settings)).performClick()
        composeRule.onNodeWithTag("quick_language_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("source_language_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("target_language_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_source").performScrollTo().performClick()
        // Next to long language names, the button keeps its one line instead of a letter per line.
        val remove =
            composeRule
                .onNodeWithTag("explore_remove_subtitles")
                .performScrollTo()
                .assertIsDisplayed()
                .fetchSemanticsNode()
        val oneLine = with(composeRule.density) { 64.dp.toPx() }
        assertTrue("Remove subtitles is ${remove.size.height}px tall", remove.size.height < oneLine)

        composeRule.onNodeWithTag("explore_remove_subtitles").performClick()
        composeRule.onNodeWithTag("explore_remove_subtitles_keep").performClick()
        composeRule.onNodeWithTag("explore_remove_subtitles").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("explore_remove_subtitles").performClick()
        composeRule.onNodeWithTag("explore_remove_subtitles_yes").performClick()
        composeRule.onNodeWithTag("explore_no_subtitles").assertIsDisplayed()
    }

    @Test
    fun aiOverlayRendersVisiblyAboveLocalVideoInsideExplorePage() {
        composeRule.setContent {
            DualSubTheme {
                ExplorePage(
                    state = DualSubUiState(sourcePreference = "he", targetLanguage = "en"),
                    actions = actions,
                    aiOverlay = { Text("Local AI overlay", modifier = Modifier.testTag("explore_ai_overlay_probe")) },
                ) {}
            }
        }
        openRecent(video)
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasText("Hello, how are you?")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("explore_ai_overlay_probe").assertIsDisplayed()
    }
}
