package com.kienhoang.dualsubreplay.mods

import java.io.File
import java.net.URI

/** The made-up host every widget page loads from; it never reaches the network (spec section 5.3). */
internal const val MOD_WIDGET_HOST = "mod.dsr.local"
internal const val MOD_WIDGET_ORIGIN = "https://$MOD_WIDGET_HOST"

/** The page's own files only: no network, no outside scripts, no frames, no plugins. */
internal const val MOD_WIDGET_CSP =
    "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; " +
        "connect-src 'none'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"

/** Headers on every file a widget gets. */
internal val MOD_WIDGET_HEADERS =
    mapOf(
        "Content-Security-Policy" to MOD_WIDGET_CSP,
        "X-Content-Type-Options" to "nosniff",
        "Referrer-Policy" to "no-referrer",
        "Cache-Control" to "no-store",
    )

/** Where the widget's own files are served from: `https://mod.dsr.local/<mod id>/widget/`. */
internal fun modWidgetPrefix(modId: String): String = "/$modId/$WIDGET_FOLDER/"

/** The address the widget opens at. */
internal fun modWidgetUrl(
    modId: String,
    entry: String,
): String = "$MOD_WIDGET_ORIGIN/$modId/$entry"

/** True only for a page inside this mod's own widget folder; everything else (other mods, the web, intents) is blocked. */
internal fun isModWidgetPage(
    url: String,
    modId: String,
): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val path = uri.rawPath ?: return false
    return uri.scheme == "https" &&
        uri.host == MOD_WIDGET_HOST &&
        uri.port == -1 &&
        uri.rawUserInfo == null &&
        path.startsWith(modWidgetPrefix(modId)) &&
        isWidgetPath(path.removePrefix("/$modId/"))
}

/**
 * The file [relativePath] names inside [widgetDir], or null when the path leaves the folder, names a hidden file,
 * uses an odd character or is not a file. [relativePath] is what follows `/<mod id>/widget/`.
 */
internal fun modWidgetFile(
    widgetDir: File,
    relativePath: String,
): File? {
    if (!isWidgetPath("$WIDGET_FOLDER/$relativePath")) return null
    val root = runCatching { widgetDir.canonicalFile }.getOrNull() ?: return null
    val file = runCatching { File(root, relativePath).canonicalFile }.getOrNull() ?: return null
    if (!file.path.startsWith(root.path + File.separator) || !file.isFile) return null
    return file.takeIf { modWidgetMimeType(it.name) != null }
}

/** The type a widget file is served as; null for a kind the importer would never let in. */
internal fun modWidgetMimeType(name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "html" -> "text/html"
        "css" -> "text/css"
        "js" -> "text/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "txt" -> "text/plain"
        "woff2" -> "font/woff2"
        else -> null
    }
