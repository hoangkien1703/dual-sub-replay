package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.YouTubeUrlParser
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

internal const val WEB_BROWSER_HOME_URL = "https://www.google.com"

private const val GOOGLE_SEARCH_PREFIX = "https://www.google.com/search?q="
private const val DESKTOP_CHROME_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val MAIN_YOUTUBE_PROMPT_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")

private val DOMAIN_LIKE_REGEX =
    Regex("""^(?:localhost(?::\d+)?|\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?|[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?::\d+)?)(?:[/?#].*)?$""")
private val PLAYLIST_PARAMETER = Regex("""[?&]list=([A-Za-z0-9_-]{2,64})(?=[&#]|$)""")
private val WEBVIEW_TOKEN_REGEX = Regex(""";\s*wv\b""")

/** True when [url] is a valid `http` or `https` web address with a non-blank host. */
internal fun isWebBrowserUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
    if (scheme != "https" && scheme != "http") return false
    return !uri.host.isNullOrBlank()
}

/**
 * Resolves address-bar input into a navigable URL: explicit `http`/`https` URLs pass through,
 * bare domains/hosts get `https://`, and everything else becomes a Google search query.
 */
internal fun resolveWebBrowserInput(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return WEB_BROWSER_HOME_URL
    if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
        if (isWebBrowserUrl(trimmed)) return trimmed
    }
    if (!trimmed.any(Char::isWhitespace) && DOMAIN_LIKE_REGEX.matches(trimmed)) {
        val candidate = "https://$trimmed"
        if (isWebBrowserUrl(candidate)) return candidate
    }
    val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
    return GOOGLE_SEARCH_PREFIX + encoded
}

/**
 * Clean mobile or desktop User-Agent for general web browsing. Strips the Android WebView `; wv`
 * marker so streaming portals and Google sign-in treat the tab like a normal Chrome browser.
 */
internal fun webBrowserUserAgent(
    defaultUserAgent: String,
    desktopMode: Boolean = false,
): String {
    if (desktopMode) return DESKTOP_CHROME_UA
    return defaultUserAgent.replace(WEBVIEW_TOKEN_REGEX, "").trim()
}

/** Short host label for a web browser tab when the page has no title yet. */
internal fun webBrowserDisplayHost(url: String): String =
    runCatching { URI(url).host }
        .getOrNull()
        ?.removePrefix("www.")
        ?.removePrefix("m.")
        .orEmpty()

/**
 * True when [url] is a main YouTube page (`youtube.com`, `m.youtube.com`, `www.youtube.com`, or
 * `youtu.be`) where the app's dedicated YouTube player gives full dual subtitles. Excludes Google
 * sign-in pages and unrelated YouTube subdomains such as Studio or Music.
 */
internal fun isMainYouTubePromptUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
    if (scheme != "https" && scheme != "http") return false
    if (uri.rawUserInfo != null || uri.port !in setOf(-1, 80, 443)) return false
    val host = uri.host?.lowercase(Locale.US)?.removeSuffix(".") ?: return false
    return host in MAIN_YOUTUBE_PROMPT_HOSTS
}

/**
 * Normalizes a main YouTube URL visited in Browse the web into an HTTPS URL ready for main YouTube,
 * carrying [positionMs] forward on video pages when past 5 s. Before the video has played, the link's own start time
 * counts instead, and a playlist stays. Returns null for non-YouTube URLs.
 */
internal fun mainYouTubeRedirectUrl(
    url: String?,
    positionMs: Long = 0L,
): String? {
    if (!isMainYouTubePromptUrl(url)) return null
    val trimmed = url!!.trim()
    val videoId = YouTubeUrlParser.extractVideoId(trimmed)
    if (videoId != null) {
        val startMs = if (positionMs > 0L) positionMs else (YouTubeUrlParser.extractStartSeconds(trimmed) ?: 0) * 1_000L
        val playlist = PLAYLIST_PARAMETER.find(trimmed)?.groupValues?.get(1)
        val watchUrl = VideoKeys.watchUrl(videoId)
        return watchUrlAt(if (playlist == null) watchUrl else "$watchUrl&list=$playlist", startMs)
    }
    val httpsUrl =
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring("http://".length)
        } else {
            trimmed
        }
    return httpsUrl.takeIf(::isYouTubeWebUrl) ?: YOUTUBE_HOME_URL
}
