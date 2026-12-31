package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.net.Uri
import android.webkit.WebView

/** Bookmarks are explicit. Recent tabs already belong to the browser, so don't log browsing URLs. */
internal object ExplorePlaces {
    private fun prefs(context: Context) = context.getSharedPreferences("explore_places", Context.MODE_PRIVATE)

    fun links(context: Context) =
        prefs(context)
            .all.keys
            .filter(::isWebBrowserUrl)
            .sorted()

    fun saved(
        context: Context,
        url: String,
    ) = prefs(context).contains(url)

    fun remove(
        context: Context,
        url: String,
    ) = prefs(context)
        .edit()
        .remove(url)
        .remove("video:$url")
        .remove("reader:$url")
        .apply()

    fun toggle(
        view: WebView,
        position: Long,
    ): Boolean {
        val url = view.url ?: return false
        if (!isWebBrowserUrl(url) || Uri.parse(url).userInfo != null) return false
        if (saved(view.context, url)) {
            remove(view.context, url)
            return false
        }
        prefs(view.context)
            .edit()
            .putInt(url, view.scrollY)
            .putLong("video:$url", position)
            .apply()
        return true
    }

    fun readerPosition(
        context: Context,
        url: String,
        fallback: Int,
    ) = prefs(context).getInt("reader:$url", fallback)

    fun saveReaderPosition(
        context: Context,
        url: String,
        row: Int,
    ) {
        if (saved(context, url)) prefs(context).edit().putInt("reader:$url", row).apply()
    }

    fun videoPosition(view: WebView) = prefs(view.context).getLong("video:${view.url}", 0L)

    fun rememberPosition(
        view: WebView,
        position: Long,
    ) {
        val url = view.url ?: return
        val prefs = prefs(view.context)
        if (!prefs.contains(url)) return
        val edit = prefs.edit().putInt(url, view.scrollY)
        if (position > 0) edit.putLong("video:$url", position)
        edit.apply()
    }

    fun restore(
        view: WebView,
        url: String,
    ) {
        val y = prefs(view.context).getInt(url, 0)
        if (y > 0) view.post { if (view.url == url && view.scrollY == 0) view.scrollTo(0, y) }
    }
}
