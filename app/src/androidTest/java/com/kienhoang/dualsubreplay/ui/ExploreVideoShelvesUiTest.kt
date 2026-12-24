package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.ExploreVideo
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.VideoPace
import com.kienhoang.dualsubreplay.data.VideoTopic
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
        return ExploreVideo("sample%05d".format(number), language, shown, band, rank, pace, 200 + number * 67, topic, title, channel)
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
        videos.forEachIndexed { index, video ->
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

    private fun showShelves(shown: List<ExploreVideo> = videos) {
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
                            files = { Text("Files here") },
                        )
                    }
                }
            }
        }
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
        composeRule.onNodeWithTag("explore_topic_society").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("explore_topic_food_travel").performScrollTo().performClick()
        composeRule.onNodeWithTag("explore_video_sample00001").assertDoesNotExist()
        composeRule.onNodeWithTag("explore_video_sample00002").assertIsDisplayed()
        saveUiEvidence("explore-all-dark")
        light()
        // The same chip again takes the choice away.
        composeRule.onNodeWithTag("explore_topic_food_travel").performClick()
        composeRule.onNodeWithTag("explore_level_beginner").performClick()
        composeRule.onNodeWithTag("explore_all_videos").performScrollToNode(hasTestTag("explore_video_sample00007"))
        composeRule.onNodeWithTag("explore_all_videos").performScrollToNode(hasTestTag("explore_video_sample00001"))
        saveUiEvidence("explore-all-light")
        closeSystemDialogs()
        Espresso.pressBack()
        composeRule.onNodeWithTag("explore_videos").assertIsDisplayed()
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

    @Test
    fun withoutAnyVideoExploreKeepsItsOldPage() {
        showShelves(emptyList())
        composeRule.onNodeWithText("Files here").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_tab_videos").assertDoesNotExist()
    }

    /** The page itself with the list the APK carries, so a list that is not packed is caught here. */
    @Test
    fun theRealListOpensInExplore() {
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
                ) {}
            }
        }
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasTestTag("explore_videos")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("explore_language_ja").assertIsSelected()
        composeRule.onNodeWithTag("explore_all_beginner").assertIsDisplayed()
        saveUiEvidence("explore-real-list-dark")
        composeRule.onNodeWithTag("explore_videos").performScrollToNode(hasTestTag("explore_all_food_travel"))
        saveUiEvidence("explore-real-list-topics-dark")
    }
}
