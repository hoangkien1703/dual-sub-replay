package com.kienhoang.dualsubreplay.playback

import android.content.Context
import android.webkit.WebView

/** The Google Play build never keeps YouTube playing off screen or runs the media foreground service. */
internal fun installKeepPlayingWhenHiddenScript(
    webView: WebView,
    origins: Set<String>,
) = Unit

internal fun evaluateKeepPlayingWhenHiddenScript(webView: WebView) = Unit

internal fun startPlaybackServiceIfNeeded(context: Context) = Unit
