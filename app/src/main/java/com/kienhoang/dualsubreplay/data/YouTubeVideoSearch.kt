package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder

/*
 * YouTube's own web search, the request youtube.com sends when someone searches. It needs no key
 * or cookies but is not an official API, so the request itself lives only in the GitHub build
 * (`src/github/.../YouTubeSearchRequests.kt`); this file reads its replies. The AI assistant uses it
 * to suggest videos, and TV home to find them with a remote. The Google Play build never calls it
 * (docs/specs/2026-12-17-play-page-captions-only.md): TV home there opens YouTube's own results page.
 */

/** A search reply is about 0.5 MiB for 20 videos. */
internal const val MAX_YOUTUBE_SEARCH_BYTES = 4 * 1024 * 1024

/** Videos given to the model at most. */
internal const val MAX_YOUTUBE_SEARCH_RESULTS = 10

private const val MAX_TEXT_CHARS = 200

/** One video in the results; the texts are YouTube's, in English, and may be empty. */
internal data class YouTubeVideoResult(
    val videoId: String,
    val title: String,
    val channel: String,
    val length: String,
    val views: String,
    val published: String,
    /** YouTube marks the video CC: it has subtitles someone wrote. */
    val subtitles: Boolean,
)

/**
 * The videos in a search reply, in YouTube's order, at most [limit]. Anything else in the reply
 * (channels, playlists, shelves, ads) is skipped, and so is a video without a usable ID or title.
 */
internal fun parseYouTubeSearchReply(
    body: String,
    limit: Int = MAX_YOUTUBE_SEARCH_RESULTS,
): List<YouTubeVideoResult> {
    val root =
        try {
            JSONObject(body)
        } catch (_: JSONException) {
            return emptyList()
        }
    val renderers = mutableListOf<JSONObject>()
    collectVideoRenderers(root.opt("contents"), renderers, depth = 0)
    return renderers
        .mapNotNull(::videoResult)
        .distinctBy { it.videoId }
        .take(limit)
}

private const val MAX_SEARCH_DEPTH = 40

private fun collectVideoRenderers(
    node: Any?,
    found: MutableList<JSONObject>,
    depth: Int,
) {
    if (depth > MAX_SEARCH_DEPTH) return
    when (node) {
        is JSONObject ->
            node.keys().forEach { key ->
                val value = node.opt(key)
                if (key == "videoRenderer" && value is JSONObject) found += value else collectVideoRenderers(value, found, depth + 1)
            }
        is JSONArray -> for (index in 0 until node.length()) collectVideoRenderers(node.opt(index), found, depth + 1)
    }
}

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

private fun videoResult(renderer: JSONObject): YouTubeVideoResult? {
    val id = renderer.optString("videoId").takeIf(VIDEO_ID::matches) ?: return null
    val title = youTubeText(renderer.optJSONObject("title")).ifEmpty { return null }
    val badges = renderer.optJSONArray("badges") ?: JSONArray()
    val subtitles =
        (0 until badges.length()).any { index ->
            badges
                .optJSONObject(index)
                ?.optJSONObject("metadataBadgeRenderer")
                ?.optString("label")
                .equals("CC", ignoreCase = true)
        }
    return YouTubeVideoResult(
        videoId = id,
        title = title,
        channel = youTubeText(renderer.optJSONObject("ownerText") ?: renderer.optJSONObject("longBylineText")),
        length = youTubeText(renderer.optJSONObject("lengthText")),
        views = youTubeText(renderer.optJSONObject("viewCountText")),
        published = youTubeText(renderer.optJSONObject("publishedTimeText")),
        subtitles = subtitles,
    )
}

/** A YouTube text: `simpleText`, or its `runs` joined; one line, cut to [MAX_TEXT_CHARS]. */
private fun youTubeText(text: JSONObject?): String {
    if (text == null) return ""
    val raw =
        text.optString("simpleText").ifEmpty {
            val runs = text.optJSONArray("runs") ?: return ""
            (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
        }
    return raw.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT_CHARS)
}

/** TV home's grid holds more videos than the assistant is given. */
internal const val TV_YOUTUBE_SEARCH_RESULTS = 24

/** Where YouTube is blocked a search only ends at this timeout, so it is short (25kiuo's TV, #81, 2026-11-30). */
internal const val YOUTUBE_SEARCH_TIMEOUT_MS = 10_000L

/** Whether this build asks YouTube's search itself: never in the Google Play build. */
internal fun youTubeVideoSearchInBuild(playStore: Boolean = IS_PLAY_BUILD): Boolean = !playStore

/** YouTube's own results page for [query], as someone searching on m.youtube.com sees it. */
internal fun youTubeResultsPageUrl(
    query: String,
    subtitlesOnly: Boolean,
): String =
    "https://m.youtube.com/results?search_query=" + URLEncoder.encode(query.trim(), "UTF-8") +
        if (subtitlesOnly) "&sp=" + URLEncoder.encode(YOUTUBE_SUBTITLES_FILTER, "UTF-8") else ""

/** YouTube's search filter for videos with subtitles, in the request and on the results page. */
internal const val YOUTUBE_SUBTITLES_FILTER = "EgQQASgB"
