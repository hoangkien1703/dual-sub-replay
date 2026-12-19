package com.kienhoang.dualsubreplay.ui

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

internal const val WEB_BROWSER_HOME_URL = "https://www.google.com"

private const val GOOGLE_SEARCH_PREFIX = "https://www.google.com/search?q="
private const val DESKTOP_CHROME_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val DOMAIN_LIKE_REGEX =
    Regex("""^(?:localhost(?::\d+)?|\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?|[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?::\d+)?)(?:[/?#].*)?$""")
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
