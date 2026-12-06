package com.kienhoang.dualsubreplay.data

/** The Google Play build keeps to YouTube and compiles out Bilibili caption fetching. */
internal fun createSiteCaptionProvider(
    youtube: CaptionProvider,
    cookies: (String) -> String?,
): CaptionProvider = youtube

internal fun Throwable.meansBilibiliSignInNeeded(): Boolean = false
