package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import org.json.JSONException
import org.json.JSONObject

/*
 * Explore's own list of YouTube videos for learners (docs/specs/2026-12-24-explore-video-shelves.md):
 * reading `remote-config/explore/explore-videos.json` and sorting it into shelves. The list holds only facts about
 * each video, never code, captions or addresses. tools/explore_videos.py checks the same rules before a PR merges.
 */

/** Phones read the newest list from `main`, so a video is added or taken out without a new APK. */
internal const val EXPLORE_VIDEOS_URL =
    "https://raw.githubusercontent.com/$UPDATE_REPOSITORY/main/remote-config/explore/explore-videos.json"
internal const val MAX_EXPLORE_VIDEOS_BYTES = 256 * 1024

private const val MAX_VIDEOS = 1000
private const val MAX_TITLE = 120
private const val MAX_CHANNEL = 60
private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val VIDEO_SECONDS = 30..14_400
private val VIDEO_PUBLISHED = Regex("20[0-9]{2}(-(0[1-9]|1[0-2]))?")

/** Fewer videos than this look like a mistake, not a shelf; "All" still finds them. */
private const val SMALLEST_SHELF = 2

/** The level scales learners know, easiest step first. A video keeps its maker's scale: nobody agrees how they match. */
private val CEFR = listOf("A1", "A2", "B1", "B2", "C1", "C2")
private val JLPT = listOf("N5", "N4", "N3", "N2", "N1")
private val HSK = listOf("HSK1", "HSK2", "HSK3", "HSK4", "HSK5", "HSK6")

/** The three level shelves. */
internal enum class VideoBand(
    val key: String,
) {
    BEGINNER("beginner"),
    INTERMEDIATE("intermediate"),
    ADVANCED("advanced"),
}

/** How fast people speak in the video, measured from its captions. */
internal enum class VideoPace(
    val key: String,
) {
    SLOW("slow"),
    NORMAL("normal"),
    FAST("fast"),
}

internal enum class VideoTopic(
    val key: String,
) {
    LIFE("life"),
    FOOD_TRAVEL("food_travel"),
    SCIENCE("science"),
    WORK("work"),
    SOCIETY("society"),
    CULTURE("culture"),
    STORIES("stories"),
}

/** The length choices, in whole minutes: from [fromMinutes] up to, but not with, [toMinutes]; no end for the longest. */
internal enum class VideoLength(
    val key: String,
    val fromMinutes: Int,
    val toMinutes: Int?,
) {
    UNDER_5("under_5", 0, 5),
    FROM_5("5_10", 5, 10),
    FROM_10("10_20", 10, 20),
    FROM_20("over_20", 20, null),
    ;

    fun holds(seconds: Int): Boolean = seconds >= fromMinutes * 60 && (toMinutes == null || seconds < toMinutes * 60)
}

/**
 * One video of the list. [level] is a step such as "A2", "N5-N4" or "HSK1", or null when the maker says only
 * beginner, intermediate or advanced; [rank] puts easier videos first. [published] is when it went up on YouTube, a
 * year or a year and month ("2024", "2026-11"), or null when the list doesn't say.
 */
internal data class ExploreVideo(
    val id: String,
    val language: String,
    val level: String?,
    val band: VideoBand,
    val rank: Int,
    val pace: VideoPace,
    val seconds: Int,
    val topic: VideoTopic,
    val title: String,
    val channel: String,
    val published: String? = null,
) {
    /** The steps of [level]: "A2-B1" is both an A2 and a B1 video. */
    val steps: List<String> get() = level?.split('-').orEmpty()

    val publishedYear: String? get() = published?.substringBefore('-')
}

/**
 * What a shelf, or the page behind its All button, shows: every choice that is made, together. [step] is one step of
 * the language's own scale ("A2", "N4", "HSK3"), so a video whose maker says only "beginner" is found by [band].
 */
internal data class VideoFilter(
    val band: VideoBand? = null,
    val topic: VideoTopic? = null,
    val step: String? = null,
    val length: VideoLength? = null,
    val channel: String? = null,
) {
    fun matches(video: ExploreVideo): Boolean =
        (band == null || video.band == band) &&
            (topic == null || video.topic == topic) &&
            (step == null || step in video.steps) &&
            (length == null || length.holds(video.seconds)) &&
            (channel == null || video.channel == channel)
}

/** This filter, or none at all when nothing in [videos] fits it any more: YouTube took the last one down. */
internal fun VideoFilter.whileItFinds(videos: List<ExploreVideo>): VideoFilter = if (videos.any(::matches)) this else VideoFilter()

internal data class VideoShelf(
    val filter: VideoFilter,
    val videos: List<ExploreVideo>,
)

/** The usable videos of [json]. A broken or unknown entry is left out, so one mistake never empties Explore. */
internal fun parseExploreVideos(json: String): List<ExploreVideo> {
    val entries =
        try {
            val root = JSONObject(json)
            if (root.optInt("schema") != 1) return emptyList()
            root.optJSONArray("videos") ?: return emptyList()
        } catch (_: JSONException) {
            return emptyList()
        }
    return (0 until minOf(entries.length(), MAX_VIDEOS))
        .mapNotNull { index -> entries.optJSONObject(index)?.let(::exploreVideo) }
        .distinctBy { it.id }
}

private fun exploreVideo(entry: JSONObject): ExploreVideo? {
    val id = entry.optString("id").takeIf(VIDEO_ID::matches) ?: return null
    val language = entry.optString("language").takeIf(TranslationLanguages::isSupported) ?: return null
    val (band, rank) = videoLevel(entry.optString("level"), language) ?: return null
    val pace = VideoPace.entries.firstOrNull { it.key == entry.optString("pace") } ?: return null
    val topic = VideoTopic.entries.firstOrNull { it.key == entry.optString("topic") } ?: return null
    val seconds = entry.optInt("seconds").takeIf { it in VIDEO_SECONDS } ?: return null
    val title = plainLine(entry.optString("title"), MAX_TITLE) ?: return null
    val channel = plainLine(entry.optString("channel"), MAX_CHANNEL) ?: return null
    val level = entry.optString("level").takeIf { word -> VideoBand.entries.none { it.key == word } }
    // A missing or odd date only puts the video last under "Newest first".
    val published = entry.optString("published").takeIf(VIDEO_PUBLISHED::matches)
    return ExploreVideo(id, language, level, band, rank, pace, seconds, topic, title, channel, published)
}

private fun plainLine(
    text: String,
    longest: Int,
): String? =
    text.takeIf {
        it.isNotBlank() &&
            it.codePointCount(0, it.length) <= longest &&
            it.none { char -> char.isISOControl() || char == '\u2028' || char == '\u2029' } &&
            "://" !in it
    }

/**
 * The shelf and the order of a level, or null when it is not one we know for [language]. A video between two steps
 * goes by the harder one: "A2-B1" is an intermediate video.
 */
internal fun videoLevel(
    level: String,
    language: String,
): Pair<VideoBand, Int>? {
    VideoBand.entries.firstOrNull { it.key == level }?.let { band -> return band to band.ordinal * 4 + 2 }
    val steps = level.split('-')
    val scale =
        when {
            steps.first() in CEFR -> CEFR
            steps.first() in JLPT && language == "ja" -> JLPT
            steps.first() in HSK && language == "zh" -> HSK
            else -> return null
        }
    val low = scale.indexOf(steps.first())
    val high = if (steps.size == 1) low else scale.indexOf(steps[1])
    if (steps.size > 2 || high < 0 || (steps.size == 2 && high != low + 1)) return null
    return VideoBand.entries[high / 2] to low + high
}

/** A step as learners write it: "HSK1-HSK2" shows as "HSK 1-2", the others stay as they are. */
internal fun videoLevelLabel(level: String): String = if (level.startsWith("HSK")) "HSK " + level.replace("HSK", "") else level

/** The steps [videos] have, easiest first. */
internal fun videoSteps(videos: List<ExploreVideo>): List<String> {
    val used = videos.flatMapTo(mutableSetOf()) { it.steps }
    return (CEFR + JLPT + HSK).filter { it in used }
}

/** The channels of [videos], the one with the most videos first. */
internal fun videoChannels(videos: List<ExploreVideo>): List<String> =
    videos
        .groupingBy { it.channel }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .map { it.key }

/** The languages the list has videos in, the learner's own first. */
internal fun videoLanguages(
    videos: List<ExploreVideo>,
    learning: String?,
): List<String> = videos.map { it.language }.distinct().sortedByDescending { it == learning }

/**
 * The language to open with: the one picked in Explore last time, else the one the learner studies. When the list has
 * neither, English, or the first other language for somebody who already reads the app's translations in English.
 */
internal fun startVideoLanguage(
    available: List<String>,
    picked: String?,
    learning: String?,
    target: String,
): String? =
    listOf(picked, learning).firstOrNull { it in available }
        ?: "en".takeIf { it in available && target != "en" }
        ?: available.firstOrNull { it != target }
        ?: available.firstOrNull()

/** "zh-CN" and "zh-TW" study the list's "zh"; every other code is its own. */
internal fun videoLanguageOf(code: String?): String? = code?.takeIf { it.isNotBlank() && it != "auto" }?.substringBefore('-')

/** Beginner, Intermediate and Advanced, then the topics, each with at least [SMALLEST_SHELF] of [videos]. */
internal fun videoShelves(videos: List<ExploreVideo>): List<VideoShelf> {
    val ordered = shelfOrder(videos)
    val filters = VideoBand.entries.map { VideoFilter(band = it) } + VideoTopic.entries.map { VideoFilter(topic = it) }
    return filters
        .map { filter -> VideoShelf(filter, ordered.filter(filter::matches)) }
        .filter { it.videos.size >= SMALLEST_SHELF }
}

/** Easiest first, and within a level the channels take turns, so one channel never fills the start of a shelf. */
internal fun shelfOrder(videos: List<ExploreVideo>): List<ExploreVideo> =
    videos
        .groupBy { it.rank }
        .toSortedMap()
        .values
        .flatMap(::channelsTakeTurns)

/**
 * Newest on YouTube first; videos of the same month or year stay easiest first. A video with only a year comes after
 * the ones of that year with a month, and undated ones come last.
 */
internal fun newestFirst(videos: List<ExploreVideo>): List<ExploreVideo> = shelfOrder(videos).sortedByDescending { it.published.orEmpty() }

private fun channelsTakeTurns(videos: List<ExploreVideo>): List<ExploreVideo> {
    val channels = videos.groupBy { it.channel }.values
    return (0 until channels.maxOf { it.size }).flatMap { turn -> channels.mapNotNull { it.getOrNull(turn) } }
}

/** Same language, catalog and local day give friends the same exercise without an account. */
internal fun dailyPicks(
    videos: List<ExploreVideo>,
    day: Long,
): Map<VideoBand, ExploreVideo> =
    VideoBand.entries
        .mapNotNull { band ->
            val pool = videos.filter { it.band == band }.sortedBy { it.id }
            if (pool.isEmpty()) null else band to pool[Math.floorMod(day, pool.size.toLong()).toInt()]
        }.toMap()
