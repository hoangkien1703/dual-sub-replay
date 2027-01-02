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
            .put("published", "2026-11")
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
        seconds: Int = 372,
        published: String = "2026-11",
    ): ExploreVideo =
        parseExploreVideos(
            list(
                entry(number) {
                    put("level", level)
                    put("channel", channel)
                    put("topic", topic)
                    put("language", language)
                    put("seconds", seconds)
                    put("published", published)
                },
            ),
        ).single()

    @Test
    fun dailyPracticeRotatesWithinEachAvailableBand() {
        val pool = listOf(video(1, "A1"), video(2, "A2"), video(3, "C1"))
        assertTrue(dailyPicks(emptyList(), 0).isEmpty())
        assertEquals(dailyPicks(pool, 0), dailyPicks(pool.reversed(), 2))
        assertEquals(pool[1], dailyPicks(pool, 1)[VideoBand.BEGINNER])
        assertEquals(pool[2], dailyPicks(pool, 1)[VideoBand.ADVANCED])
        assertNull(dailyPicks(pool, 1)[VideoBand.INTERMEDIATE])
    }

    @Test
    fun aGoodVideoKeepsItsFacts() {
        val video = parseExploreVideos(list(entry(1))).single()
        assertEquals("video000001", video.id)
        assertEquals("N5-N4", video.level)
        assertEquals(VideoBand.BEGINNER, video.band)
        assertEquals(VideoPace.SLOW, video.pace)
        assertEquals(VideoTopic.LIFE, video.topic)
        assertEquals(372, video.seconds)
        assertEquals("2026", video.publishedYear)
    }

    @Test
    fun aVideoWithoutAUsableDateStaysAndComesLastUnderNewest() {
        val undated =
            listOf<JSONObject.() -> Unit>({ remove("published") }, { put("published", "2026-13") }, { put("published", "soon") })
                .map { parseExploreVideos(list(entry(1, it))).single() }
        undated.forEach { assertNull(it.publishedYear) }
        val videos =
            listOf(
                undated.first(),
                video(2, "B1", published = "2024"),
                video(3, "C1", published = "2026-02"),
                video(4, "A1", published = "2026-11"),
                video(5, "B2", published = "2024"),
                video(6, "A2", published = "2024"),
            )
        assertEquals(
            "the same year stays easiest first",
            listOf(4, 3, 6, 2, 5, 1).map { "video%06d".format(it) },
            newestFirst(videos).map { it.id },
        )
    }

    @Test
    fun aYearAloneComesAfterTheMonthsOfThatYear() {
        val videos =
            listOf(
                video(1, "A1", published = "2024"),
                video(2, "A1", published = "2024-01"),
                video(3, "C1", published = "2024-05"),
                video(4, "A1", published = "2023-12"),
                video(5, "A2", published = "2024-05"),
            )
        assertEquals(listOf(5, 3, 2, 1, 4).map { "video%06d".format(it) }, newestFirst(videos).map { it.id })
    }

    @Test
    fun everyLengthIsInOneChoiceAndTheLongestStartsAtTwentyMinutes() {
        val expected =
            mapOf(
                299 to VideoLength.UNDER_5,
                300 to VideoLength.FROM_5,
                599 to VideoLength.FROM_5,
                600 to VideoLength.FROM_10,
                1199 to VideoLength.FROM_10,
                1200 to VideoLength.FROM_20,
                1201 to VideoLength.FROM_20,
            )
        expected.forEach { (seconds, length) ->
            assertEquals("$seconds seconds", listOf(length), VideoLength.entries.filter { it.holds(seconds) })
        }
    }

    @Test
    fun aFilterThatFindsNothingAnyMoreIsCleared() {
        val videos = listOf(video(1, "A1", "Channel A"), video(2, "C2", "Channel B"))
        val hardest = VideoFilter(step = "C2", channel = "Channel B")
        assertEquals(hardest, hardest.whileItFinds(videos))
        assertEquals("its last video is gone", VideoFilter(), hardest.whileItFinds(videos.take(1)))
    }

    @Test
    fun everyChoiceNarrowsTheListTogether() {
        val videos =
            listOf(
                video(1, "A2-B1", "Channel B", seconds = 299),
                video(2, "B1", "Channel A", seconds = 300),
                video(3, "intermediate", "Channel A", seconds = 599),
                video(4, "C1", "Channel A", seconds = 1200),
            )

        fun found(filter: VideoFilter) = videos.filter(filter::matches).map { it.id.last().digitToInt() }
        assertEquals("a video between two steps is on both", listOf(1), found(VideoFilter(step = "A2")))
        assertEquals("a maker's word is no step", listOf(1, 2), found(VideoFilter(step = "B1")))
        assertEquals(listOf(1, 2, 3), found(VideoFilter(band = VideoBand.INTERMEDIATE)))
        assertEquals(listOf(1), found(VideoFilter(length = VideoLength.UNDER_5)))
        assertEquals(listOf(2, 3), found(VideoFilter(length = VideoLength.FROM_5)))
        assertEquals(listOf(4), found(VideoFilter(length = VideoLength.FROM_20)))
        assertEquals(listOf(2), found(VideoFilter(step = "B1", channel = "Channel A")))
        assertEquals(listOf("A2", "B1", "C1"), videoSteps(videos))
        assertEquals(listOf("Channel A", "Channel B"), videoChannels(videos))
        assertEquals("HSK 3", videoLevelLabel("HSK3"))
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
        assertTrue("Newest first needs a date for each", videos.all { it.published != null })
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
