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
    ) = prefs(context).edit().remove(url).apply()

    fun toggle(view: WebView): Boolean {
        val url = view.url ?: return false
        if (!isWebBrowserUrl(url) || Uri.parse(url).userInfo != null) return false
        if (saved(view.context, url)) {
            remove(view.context, url)
            return false
        }
        prefs(view.context).edit().putInt(url, view.scrollY).apply()
        return true
    }

    fun rememberPosition(view: WebView) {
        val url = view.url ?: return
        if (saved(view.context, url)) prefs(view.context).edit().putInt(url, view.scrollY).apply()
    }

    fun restore(
        view: WebView,
        url: String,
    ) {
        val y = prefs(view.context).getInt(url, 0)
        if (y > 0) view.post { if (view.url == url && view.scrollY == 0) view.scrollTo(0, y) }
    }
}
