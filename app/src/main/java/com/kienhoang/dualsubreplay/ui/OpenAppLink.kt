package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

private const val YOUTUBE_APP_PACKAGE = "com.google.android.youtube"
private const val YOUTUBE_APP_STORE_PAGE = "https://play.google.com/store/apps/details?id=$YOUTUBE_APP_PACKAGE"

/**
 * YouTube's own "Open App" button stays on the page in the Play build ([IS_PLAY_BUILD]), and a tap on it
 * opens the YouTube app. The GitHub build hides the button ([WEB_HIDE_OPEN_APP_SCRIPT]) and closes the
 * "Watch in YouTube app" pop-up ([WEB_CLOSE_APP_POPUP_SCRIPT]); the Play build leaves both alone.
 */
internal fun hidesOpenAppButton(playStore: Boolean = IS_PLAY_BUILD): Boolean = !playStore

/** The links behind that button: YouTube's own `vnd.youtube:` scheme, or an Android intent for its app only. */
internal fun isYouTubeAppLink(url: String): Boolean {
    if (url.startsWith("vnd.youtube:", ignoreCase = true)) return true
    val intentParts = url.substringAfter("#Intent;", "").split(';')
    return url.startsWith("intent:", ignoreCase = true) && "package=$YOUTUBE_APP_PACKAGE" in intentParts
}

/** Only a tap counts: a page that sends itself to the YouTube app must not take the user out of this one. */
internal fun opensYouTubeApp(
    url: String,
    hasGesture: Boolean,
    playStore: Boolean = IS_PLAY_BUILD,
): Boolean = hasGesture && !hidesOpenAppButton(playStore) && isYouTubeAppLink(url)

/** What the YouTube app is asked to show: the video of the page the button is on, or YouTube's home page. */
internal fun youTubeAppTarget(pageUrl: String?): String =
    pageUrl?.takeIf(::isYouTubeWebUrl)?.let(::browseVideoSelection)?.canonicalUrl ?: YOUTUBE_HOME_URL

/**
 * Opens [pageUrl]'s video in the YouTube app, or YouTube's page on Google Play when the app is missing.
 * The address is built here: the intent written in the page is never started.
 */
internal fun openInYouTubeApp(
    context: Context,
    pageUrl: String?,
) {
    val inApp = Intent(Intent.ACTION_VIEW, Uri.parse(youTubeAppTarget(pageUrl))).setPackage(YOUTUBE_APP_PACKAGE)
    if (!context.starts(inApp)) context.starts(Intent(Intent.ACTION_VIEW, Uri.parse(YOUTUBE_APP_STORE_PAGE)))
}

private fun Context.starts(intent: Intent): Boolean =
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
