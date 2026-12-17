package com.kienhoang.dualsubreplay.data

import okhttp3.HttpUrl
import java.io.IOException

/*
 * The Google Play build never calls YouTube's private search endpoint
 * (docs/specs/2026-12-17-play-page-captions-only.md): the assistant has no Find YouTube videos, and
 * TV home opens YouTube's own results page ([youTubeResultsPageUrl]) instead.
 */

internal fun youTubeSearchRequest(
    query: String,
    subtitlesOnly: Boolean,
    country: String,
): Pair<HttpUrl, String>? = null

internal object YouTubeVideoSearch {
    suspend fun search(
        query: String,
        subtitlesOnly: Boolean,
        country: String,
        limit: Int = TV_YOUTUBE_SEARCH_RESULTS,
    ): List<YouTubeVideoResult> = throw IOException("YouTube search is not part of the Google Play build.")
}
