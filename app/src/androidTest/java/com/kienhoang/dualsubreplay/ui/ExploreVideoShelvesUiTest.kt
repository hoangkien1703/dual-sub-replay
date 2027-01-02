package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ExploreVideo
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.VideoPace
import com.kienhoang.dualsubreplay.data.VideoTopic
import com.kienhoang.dualsubreplay.data.videoLanguages
import com.kienhoang.dualsubreplay.data.videoLevel
import com.kienhoang.dualsubreplay.data.videoShelves
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.update.ExploreVideoList
import com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Explore's video shelves, with made-up videos and pictures (docs/specs/2026-12-24-explore-video-shelves.md). */
class ExploreVideoShelvesUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    private fun video(
        number: Int,
        level: String,
        title: String,
        channel: String,
        topic: VideoTopic,
        pace: VideoPace,
        language: String = "ja",
    ): ExploreVideo {
        val (band, rank) = checkNotNull(videoLevel(level, language))
        val shown = level.takeIf { it.first().isUpperCase() }
        val id = "sample%05d".format(number)
        val seconds = 200 + number * 67
        // Higher numbers are newer, so "Newest first" turns the easiest-first order around.
        val published = "${2015 + number}"
        return ExploreVideo(id, language, shown, band, rank, pace, seconds, topic, title, channel, published)
    }

    private val videos =
        listOf(
            video(1, "N5", "My morning in Kyoto, told very slowly", "Slow Japanese Room", VideoTopic.LIFE, VideoPace.SLOW),
            video(2, "N5-N4", "おにぎりを作りましょう", "Kitchen Nihongo", VideoTopic.FOOD_TRAVEL, VideoPace.SLOW),
            video(3, "beginner", "At the station", "Slow Japanese Room", VideoTopic.FOOD_TRAVEL, VideoPace.NORMAL),
            video(4, "N3", "Why cats sleep so much", "Little Science", VideoTopic.SCIENCE, VideoPace.NORMAL),
            video(5, "N3", "A first job in Osaka", "Work Talk", VideoTopic.WORK, VideoPace.FAST),
            video(6, "N1", "How a newspaper is made", "City Stories", VideoTopic.SOCIETY, VideoPace.FAST),
            video(7, "N1", "The old roads of Japan", "City Stories", VideoTopic.CULTURE, VideoPace.NORMAL),
            video(8, "A2", "A day at the market", "Easy English Room", VideoTopic.LIFE, VideoPace.SLOW, language = "en"),
            video(9, "A1", "Hello and goodbye", "Easy English Room", VideoTopic.LIFE, VideoPace.SLOW, language = "en"),
        )

    private fun pictureUrl(video: ExploreVideo) = checkNotNull(browserTabThumbnailUrl(VideoKeys.watchUrl(video.id)))

    /** A plain picture of our own in the place of YouTube's, so the test needs no network. */
    private fun picture(number: Int): Bitmap =
        Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).also {
            val hue = number * 47f % 360
            val from = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.75f))
            val to = Color.HSVToColor(floatArrayOf((hue + 40) % 360, 0.6f, 0.35f))
            val paint = Paint().apply { shader = LinearGradient(0f, 0f, 320f, 180f, from, to, Shader.TileMode.CLAMP) }
            Canvas(it).drawPaint(paint)
        }

    @Before
    fun seed() {
        forget()
        manyLanguages.forEachIndexed { index, video ->
            TabThumbnails.put(pictureUrl(video), picture(index + 1).asImageBitmap())
        }
    }

    @After
    fun forget() {
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(EXPLORE_FILES_TAB_PREFERENCE)
            .remove(EXPLORE_VIDEO_LANGUAGE_PREFERENCE)
            .remove(UPDATE_REMINDERS_PREFERENCE)
            .commit()
    }

    private fun light() {
        composeRule.runOnIdle {
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        }
        composeRule.waitForIdle()
    }

    private val opened = mutableListOf<String>()

    private fun showShelves(
        shown: List<ExploreVideo> = videos,
        withFiles: Boolean = true,
    ) {
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding()) {
                        ExploreHomeTabs(
                            videos = shown,
                            sourcePreference = "ja",
                            targetLanguage = "vi",
                            onOpenVideo = { opened += it },
                            header = { Text("Explore", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineSmall) },
                            files = if (withFiles) ({ Text("Files here") }) else null,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun dailyExerciseOpensTheSelectedLevelWithoutChangingSettings() {
        showShelves(withFiles = false)
        composeRule.onNodeWithTag("daily_practice").performClick()
        composeRule.onNodeWithTag("daily_intermediate").performScrollTo().performClick()
        composeRule.onNodeWithTag("daily_intermediate").assertIsSelected()
        saveUiEvidence("explore-daily-practice")
        composeRule.onNodeWithTag("daily_start").performClick()
        composeRule.runOnIdle { assertTrue(opened.single() in listOf("sample00004", "sample00005")) }
    }

    @Test
    fun shelvesShowLevelLengthAndPaceAndOpenTheTappedVideo() {
        showShelves()
        composeRule.onNodeWithTag("explore_language_ja").assertIsSelected()
        composeRule.onNodeWithText("Beginner").assertIsDisplayed()
        composeRule.onNodeWithText("N5 · 4:27 · Slow speech", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("explore-shelves-dark")
        light()
        saveUiEvidence("explore-shelves-light")
        composeRule.onNodeWithTag("explore_video_sample00001").performClick()
        composeRule.runOnIdle { assertEquals(listOf("sample00001"), opened) }
    }

    @Test
    fun allOpensTheWholeListWithThatLevelPickedAndBackReturns() {
        showShelves()
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        composeRule.onNodeWithTag("explore_level_beginner").assertIsSelected()
        pick("explore_topic", "food_travel", greyed = "society")
        composeRule.onNodeWithTag("explore_video_sample00001").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_video_sample00002").assertIsDisplayed()
        saveUiEvidence("explore-all-dark")
        light()
        pick("explore_topic", "all")
        // The same chip again takes the choice away.
        composeRule.onNodeWithTag("explore_level_beginner").performClick()
        composeRule.onNodeWithTag("explore_all_videos").performScrollToNode(hasTestTag("explore_video_sample00007"))
        composeRule.onNodeWithTag("explore_all_videos").performScrollToNode(hasTestTag("explore_video_sample00001"))
        saveUiEvidence("explore-all-light")
        closeSystemDialogs()
        Espresso.pressBack()
        composeRule.onNodeWithTag("explore_videos").assertIsDisplayed()
    }

    /** Opens a menu chip and taps one of its choices; [greyed] is one that would show nothing. */
    private fun pick(
        menu: String,
        choice: String,
        greyed: String? = null,
        evidence: String? = null,
    ) {
        composeRule.onNodeWithTag(menu).performScrollTo().performClick()
        greyed?.let { composeRule.onNodeWithTag("${menu}_$it").assertIsNotEnabled() }
        composeRule.onNodeWithTag("${menu}_$choice").assertIsDisplayed()
        evidence?.let(::saveUiEvidence)
        composeRule.onNodeWithTag("${menu}_$choice").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun stepsLengthChannelAndNewestNarrowAndOrderTheList() {
        showShelves()
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        // A step takes the place of the shelf's level, and a video between two steps is on both.
        composeRule.onNodeWithTag("explore_step_N4").performScrollTo().performClick()
        composeRule.onNodeWithTag("explore_step_N4").assertIsSelected()
        composeRule.onNodeWithTag("explore_level_beginner").assertIsNotSelected()
        composeRule.onNodeWithTag("explore_video_sample00002").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_video_sample00001").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_step_A1").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_step_N4").performClick()

        pick("explore_sort", "newest", evidence = "explore-filters-sort-dark")
        composeRule.onNodeWithTag("explore_video_sample00007").assertIsDisplayed()
        composeRule.onNodeWithText("N1 · 11:09 · Normal speech", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" · 2022", useUnmergedTree = true).assertIsDisplayed()
        saveUiEvidence("explore-filters-newest-dark")

        pick("explore_length", "5_10", greyed = "over_20", evidence = "explore-filters-length-dark")
        composeRule.onNodeWithTag("explore_video_sample00007").assertDoesNotExist()
        light()
        // Channels come with the most videos first: Slow Japanese Room, then City Stories, whose videos are too long here.
        pick("explore_channel", "0", greyed = "1", evidence = "explore-filters-channel-light")
        composeRule.onNodeWithTag("explore_video_sample00003").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_video_sample00005").assertDoesNotExist()
        // The chip grew with the channel's name, and the row moved so all of it shows.
        val screen = composeRule.onNodeWithTag("explore_all_videos").getUnclippedBoundsInRoot()
        val chip = composeRule.onNodeWithTag("explore_channel").getUnclippedBoundsInRoot()
        assertTrue("$chip is inside $screen", chip.left >= screen.left && chip.right <= screen.right)
        saveUiEvidence("explore-filters-light")
        pick("explore_channel", "all")
        composeRule.onNodeWithTag("explore_video_sample00005").assertIsDisplayed()
    }

    @Test
    fun aLanguageWithOneChannelHasNoChannelChoice() {
        showShelves()
        composeRule.onNodeWithTag("explore_language_en").performClick()
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        composeRule.onNodeWithTag("explore_step_A1").assertExists()
        composeRule.onNodeWithTag("explore_length").assertExists()
        composeRule.onNodeWithTag("explore_channel").assertDoesNotExist()
    }

    @Test
    fun whenTheLastVideoOfAChoiceIsTakenDownTheOthersComeBack() {
        showShelves()
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        pick("explore_sort", "newest")
        // Both N3 videos are gone from YouTube, which shows once their rows ask for a picture.
        takenDown(4, 5)
        composeRule.onNodeWithTag("explore_step_N3").performScrollTo().performClick()
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodesWithTag("explore_step_N3").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("explore_video_sample00004").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_level_beginner").assertIsNotSelected()
        composeRule.onNodeWithTag("explore_video_sample00007").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_sort").assertIsSelected()
        saveUiEvidence("explore-filters-cleared-dark")
    }

    @Test
    fun aLanguageWhoseLastVideoIsTakenDownGivesWayToAnother() {
        showShelves()
        composeRule.onNodeWithTag("explore_language_en").performClick()
        // The English shelves are on screen with their pictures first, so the videos go on the page behind All.
        composeRule.onAllNodesWithTag("explore_video_sample00009").onFirst().assertIsDisplayed()
        takenDown(8, 9)
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodesWithTag("explore_video_sample00001").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("explore_videos").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_all_videos").assertDoesNotExist()
    }

    private fun takenDown(vararg numbers: Int) {
        numbers.forEach { number -> TabThumbnails.putMissing(pictureUrl(videos[number - 1])) }
    }

    @Test
    fun aPickedLanguageAndTheFilesTabAreRemembered() {
        showShelves()
        composeRule.onNodeWithTag("explore_language_en").performClick()
        // It sits on its level's shelf and on its topic's, like every video here.
        composeRule.onAllNodesWithTag("explore_video_sample00009").onFirst().assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("en", preferences.getString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, null)) }
        // The studied language again: Explore follows it from now on.
        composeRule.onNodeWithTag("explore_language_ja").performClick()
        composeRule.runOnIdle { assertEquals(null, preferences.getString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, null)) }
        composeRule.onNodeWithTag("explore_tab_files").performClick()
        composeRule.onNodeWithText("Files here").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(preferences.getBoolean(EXPLORE_FILES_TAB_PREFERENCE, false)) }
    }

    private val manyLanguages =
        videos +
            listOf("fr", "de", "es", "it", "pt", "ko", "ru").flatMapIndexed { index, language ->
                // Two each, the smallest shelf.
                listOf("A first walk in the city", "Breakfast with friends").mapIndexed { turn, title ->
                    video(10 + index * 2 + turn, "A1", title, "Slow Stories", VideoTopic.LIFE, VideoPace.SLOW, language = language)
                }
            }

    /** The search stays at the edge, finds a language by typing, and the picked language's button comes into view. */
    @Test
    fun aLanguageOutOfSightIsFoundByTyping() {
        showShelves(manyLanguages)
        val search = composeRule.onNodeWithContentDescription(context.getString(R.string.player_search_languages))
        search.assertIsDisplayed()
        saveUiEvidence("explore-language-row-dark")
        val last = videoLanguages(manyLanguages, "ja").last()
        composeRule.onNodeWithTag("explore_language_$last").assertDoesNotExist()
        search.performClick()
        val field = composeRule.onNodeWithTag("language_search")
        field.assertIsDisplayed()
        saveUiEvidence("explore-language-search-dark")
        field.performTextInput("zzz")
        composeRule.onNodeWithText(context.getString(R.string.player_no_languages_found)).assertIsDisplayed()
        field.performTextReplacement("rus")
        composeRule.onNodeWithTag("language_option_explore_video_$last").assertIsDisplayed()
        saveUiEvidence("explore-language-typed-dark")
        composeRule.onNodeWithTag("language_option_explore_video_$last").performClick()
        composeRule.onNodeWithTag("language_search").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_language_$last").assertIsDisplayed().assertIsSelected()
        search.assertIsDisplayed()
        saveUiEvidence("explore-language-picked-dark")
        // The last button is whole: it ends before the search begins.
        val button = composeRule.onNodeWithTag("explore_language_$last").getUnclippedBoundsInRoot()
        assertTrue(button.right <= composeRule.onNodeWithTag("explore_language_search").getUnclippedBoundsInRoot().left)
        composeRule.runOnIdle { assertEquals(last, preferences.getString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, null)) }
        light()
        saveUiEvidence("explore-language-picked-light")
        // Back at the start, where the next languages fade out beside the search.
        composeRule.onNodeWithTag("explore_languages").performScrollToIndex(0)
        // Asking for the button also lets the scroll reach the screen before the picture.
        composeRule.onNodeWithTag("explore_language_ja").assertIsDisplayed()
        saveUiEvidence("explore-language-row-light")
    }

    /** A TV remote walks along the language buttons to the search and opens it. */
    @Test
    fun aRemoteReachesTheLanguageSearch() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.setInTouchMode(false)
        showShelves(manyLanguages)
        composeRule.onNodeWithTag("explore_language_ja").requestFocus()
        repeat(videoLanguages(manyLanguages, "ja").size) {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("explore_language_search").assertIsFocused()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.onNodeWithTag("language_search").assertIsDisplayed()
    }

    @Test
    fun withoutAnyVideoExploreKeepsItsOldPage() {
        showShelves(emptyList())
        composeRule.onNodeWithText("Files here").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_tab_videos").assertDoesNotExist()
    }

    private fun showRealList(filesAndWeb: Boolean) {
        // Update checks off, and a picture for each video in sight: this test must not need the network either.
        preferences.edit().putBoolean(UPDATE_REMINDERS_PREFERENCE, false).commit()
        val shipped = runBlocking { ExploreVideoList.load(context) }
        assertTrue("the APK carries the list", shipped.size > 100)
        videoShelves(shipped.filter { it.language == "ja" }).flatMap { it.videos.take(4) }.distinct().forEachIndexed { index, video ->
            TabThumbnails.put(pictureUrl(video), picture(index + 1).asImageBitmap())
        }
        composeRule.setContent {
            DualSubTheme {
                ExplorePage(
                    state = DualSubUiState(sourcePreference = "ja", targetLanguage = "en"),
                    actions =
                        ExploreActions(
                            transcribe = { _, _ -> error("not used") },
                            translate = { _, _, lines -> lines.map { null } },
                            selectWord = {},
                        ),
                    filesAndWeb = filesAndWeb,
                ) {}
            }
        }
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasTestTag("explore_videos")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The page itself with the list the APK carries, so a list that is not packed is caught here. */
    @Test
    fun theRealListOpensInExplore() {
        showRealList(filesAndWeb = true)
        composeRule.onNodeWithTag("explore_language_ja").assertIsSelected()
        composeRule.onNodeWithTag("explore_all_beginner").assertIsDisplayed()
        saveUiEvidence("explore-real-list-dark")
        composeRule.onNodeWithTag("explore_videos").performScrollToNode(hasTestTag("explore_all_food_travel"))
        saveUiEvidence("explore-real-list-topics-dark")
        composeRule.onNodeWithTag("explore_all_food_travel").performClick()
        composeRule.onNodeWithTag("explore_sort").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_topic").assertIsSelected()
        saveUiEvidence("explore-real-list-all-dark")
    }

    /** The Play build's Explore: the same shelves, and no way to files, websites, mods or their settings. */
    @Test
    fun thePlayBuildShowsTheVideosAlone() {
        // Files left open in another build must not hide the videos.
        preferences.edit().putBoolean(EXPLORE_FILES_TAB_PREFERENCE, true).commit()
        showRealList(filesAndWeb = false)
        composeRule.onNodeWithTag("explore_all_beginner").assertIsDisplayed()
        listOf("explore_tab_videos", "explore_tab_files", "explore_settings", "explore_home").forEach {
            composeRule.onNodeWithTag(it).assertDoesNotExist()
        }
        saveUiEvidence("explore-play-dark")
        composeRule.onNodeWithTag("explore_all_beginner").performClick()
        composeRule.onNodeWithTag("explore_sort").assertIsDisplayed()
        saveUiEvidence("explore-play-all-dark")
        closeSystemDialogs()
        Espresso.pressBack()
        light()
        composeRule.onNodeWithTag("explore_videos").assertIsDisplayed()
        saveUiEvidence("explore-play-light")
    }

    @Test
    fun thePlayBuildSaysWhenThereIsNoVideo() {
        showShelves(emptyList(), withFiles = false)
        composeRule.onNodeWithTag("explore_no_videos").assertIsDisplayed()
        saveUiEvidence("explore-play-no-videos-dark")
    }
}
