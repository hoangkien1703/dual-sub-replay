package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.update.isVideoListCheckDue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Explore's video list: reading it safely, and sorting it into shelves (docs/specs/2026-12-24-explore-video-shelves.md). */
class ExploreVideosTest {
    private fun entry(
        number: Int,
        change: JSONObject.() -> Unit = {},
    ): JSONObject =
        JSONObject()
            .put("id", "video%06d".format(number))
            .put("language", "ja")
            .put("level", "N5-N4")
            .put("level_from", "maker")
            .put("pace", "slow")
            .put("seconds", 372)
            .put("topic", "life")
            .put("title", "Morning $number")
            .put("channel", "Channel A")
            .apply(change)

    private fun list(vararg entries: Any) = JSONObject().put("schema", 1).put("videos", JSONArray(entries.toList())).toString()

    private fun video(
        number: Int,
        level: String,
        channel: String = "Channel A",
        topic: String = "life",
        language: String = "en",
    ): ExploreVideo =
        parseExploreVideos(
            list(
                entry(number) {
                    put("level", level)
                    put("channel", channel)
                    put("topic", topic)
                    put("language", language)
                },
            ),
        ).single()

    @Test
    fun aGoodVideoKeepsItsFacts() {
        val video = parseExploreVideos(list(entry(1))).single()
        assertEquals("video000001", video.id)
        assertEquals("N5-N4", video.level)
        assertEquals(VideoBand.BEGINNER, video.band)
        assertEquals(VideoPace.SLOW, video.pace)
        assertEquals(VideoTopic.LIFE, video.topic)
        assertEquals(372, video.seconds)
    }

    @Test
    fun oneBrokenVideoNeverHidesTheOthers() {
        val broken =
            listOf<JSONObject.() -> Unit>(
                { put("id", "../../evil") },
                { put("id", "abc") },
                { put("language", "not-a-language") },
                { put("level", "HSK1") },
                { put("level", "N5-N1") },
                { put("pace", "quick") },
                { put("topic", "cats") },
                { put("seconds", 5) },
                { put("title", "Two\nlines") },
                { put("title", "See https://example.org") },
                { put("title", "x".repeat(121)) },
                { put("channel", " ") },
                { remove("title") },
            ).map { entry(2, it) }
        broken.forEach { assertEquals(it.toString(), 1, parseExploreVideos(list(it, entry(1), "text")).size) }
        assertEquals("the same video twice counts once", 1, parseExploreVideos(list(entry(1), entry(1))).size)
    }

    @Test
    fun theAppReadsEveryVideoOfTheListWeShip() {
        val json = File("../remote-config/explore/explore-videos.json").readText()
        val videos = parseExploreVideos(json)
        assertEquals(JSONObject(json).getJSONArray("videos").length(), videos.size)
        videos.groupBy { it.language }.forEach { (language, own) ->
            assertTrue("$language needs shelves", videoShelves(own).size >= 2)
        }
    }

    @Test
    fun aFileTheAppCannotReadGivesNoVideos() {
        listOf("", "<html>", "[]", "{}", """{"schema":2,"videos":[]}""", """{"schema":1,"videos":{}}""")
            .forEach { assertTrue(it, parseExploreVideos(it).isEmpty()) }
    }

    @Test
    fun aVideoBetweenTwoStepsGoesByTheHarderOne() {
        assertEquals(VideoBand.BEGINNER, videoLevel("A1-A2", "en")?.first)
        assertEquals(VideoBand.INTERMEDIATE, videoLevel("A2-B1", "de")?.first)
        assertEquals(VideoBand.ADVANCED, videoLevel("B2-C1", "en")?.first)
        assertEquals(VideoBand.INTERMEDIATE, videoLevel("N4-N3", "ja")?.first)
        assertEquals(VideoBand.ADVANCED, videoLevel("N1", "ja")?.first)
        assertEquals(VideoBand.INTERMEDIATE, videoLevel("HSK4", "zh")?.first)
        assertEquals(VideoBand.ADVANCED, videoLevel("advanced", "ko")?.first)
        assertNull("a Japanese level on a Chinese video", videoLevel("N3", "zh"))
        assertNull(videoLevel("A2-A1", "en"))
        assertNull(videoLevel("A1-", "en"))
        assertNull(videoLevel("", "en"))
    }

    @Test
    fun levelsReadTheWayLearnersWriteThem() {
        assertEquals("HSK 1-2", videoLevelLabel("HSK1-HSK2"))
        assertEquals("HSK 4", videoLevelLabel("HSK4"))
        assertEquals("N5-N4", videoLevelLabel("N5-N4"))
        assertEquals("A2-B1", videoLevelLabel("A2-B1"))
        assertNull("the shelf's own word needs no step", video(1, "beginner").level)
    }

    @Test
    fun shelvesStartEasyAndLetChannelsTakeTurns() {
        val videos =
            listOf(
                video(1, "A2"),
                video(2, "A1", "Channel A"),
                video(3, "A1", "Channel A"),
                video(4, "A1", "Channel B"),
            )
        assertEquals(listOf("video000002", "video000004", "video000003", "video000001"), shelfOrder(videos).map { it.id })
    }

    @Test
    fun shelvesAreLevelsThenTopicsAndNeverASingleVideo() {
        val videos =
            listOf(
                video(1, "A1", topic = "science"),
                video(2, "A2", topic = "science"),
                video(3, "C1", topic = "work"),
            )
        assertEquals(
            listOf(VideoFilter(band = VideoBand.BEGINNER), VideoFilter(topic = VideoTopic.SCIENCE)),
            videoShelves(videos).map { it.filter },
        )
        assertTrue(videoShelves(emptyList()).isEmpty())
    }

    @Test
    fun exploreOpensInTheLanguageTheLearnerStudies() {
        val available = listOf("en", "ja", "zh")
        assertEquals("ja", startVideoLanguage(available, null, "ja", "en"))
        assertEquals("the language picked here wins", "zh", startVideoLanguage(available, "zh", "ja", "en"))
        assertEquals("no videos in it yet", "en", startVideoLanguage(available, null, "ru", "vi"))
        assertEquals("never the learner's own language", "ja", startVideoLanguage(available, null, null, "en"))
        assertNull(startVideoLanguage(emptyList(), null, "ja", "en"))
        assertEquals("zh", videoLanguageOf("zh-TW"))
        assertNull(videoLanguageOf("auto"))
        assertEquals(
            listOf("ja", "en"),
            videoLanguages(listOf(video(1, "A1"), video(2, "N5", language = "ja")), "ja"),
        )
    }

    @Test
    fun theListIsReadOnceADayAndRightAfterAnUpdate() {
        val day = 24 * 3_600_000L
        val installed = 10 * day
        assertTrue("after an update", isVideoListCheckDue(installed - 1, installed, installed + 1))
        assertFalse(isVideoListCheckDue(installed + 1, installed, installed + day))
        assertTrue(isVideoListCheckDue(installed + 1, installed, installed + 1 + day))
        assertTrue("the clock went back", isVideoListCheckDue(installed + 5, installed, installed + 2))
    }
}
