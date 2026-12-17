package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/*
 * GitHub builds only: the request youtube.com sends when someone searches (YouTubeVideoSearch.kt
 * reads the replies). The Google Play build never calls YouTube's private search endpoint
 * (docs/specs/2026-12-17-play-page-captions-only.md).
 */

/** The search address; nothing else is ever asked. */
internal val YOUTUBE_SEARCH_URL: HttpUrl = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false".toHttpUrl()

/** The search request for [query]: the address and the body, or null in a build that never asks. */
internal fun youTubeSearchRequest(
    query: String,
    subtitlesOnly: Boolean,
    country: String,
): Pair<HttpUrl, String>? = YOUTUBE_SEARCH_URL to youTubeSearchRequestBody(query, subtitlesOnly, country)

private const val WEB_CLIENT_VERSION = "2.20250101.00.00"

/** YouTube's search filters: videos only, or videos with subtitles. */
private const val VIDEOS_ONLY_FILTER = "EgIQAQ=="
private const val VIDEOS_WITH_SUBTITLES_FILTER = YOUTUBE_SUBTITLES_FILTER

/** The search request: the web client, English texts, the phone's country, and the filter. */
internal fun youTubeSearchRequestBody(
    query: String,
    subtitlesOnly: Boolean,
    country: String,
): String {
    val client =
        JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", WEB_CLIENT_VERSION)
            .put("hl", "en")
            .apply { country.takeIf { it.matches(Regex("[A-Z]{2}")) }?.let { put("gl", it) } }
    return JSONObject()
        .put("context", JSONObject().put("client", client))
        .put("query", query)
        .put("params", if (subtitlesOnly) VIDEOS_WITH_SUBTITLES_FILTER else VIDEOS_ONLY_FILTER)
        .toString()
}

/** YouTube's web search for TV home: the videos found, or an [IOException] when YouTube cannot be asked. */
internal object YouTubeVideoSearch {
    private val client by lazy {
        OkHttpClient
            .Builder()
            .callTimeout(YOUTUBE_SEARCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    suspend fun search(
        query: String,
        subtitlesOnly: Boolean,
        country: String,
        limit: Int = TV_YOUTUBE_SEARCH_RESULTS,
    ): List<YouTubeVideoResult> =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(YOUTUBE_SEARCH_URL)
                    .header("Accept", "application/json")
                    .post(youTubeSearchRequestBody(query, subtitlesOnly, country).toRequestBody("application/json".toMediaType()))
                    .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("YouTube answered HTTP ${response.code}.")
                val source = response.body.source()
                source.request(MAX_YOUTUBE_SEARCH_BYTES + 1L)
                if (source.buffer.size > MAX_YOUTUBE_SEARCH_BYTES) throw IOException("YouTube's reply was too large.")
                parseYouTubeSearchReply(source.buffer.readUtf8(), limit)
            }
        }
}
