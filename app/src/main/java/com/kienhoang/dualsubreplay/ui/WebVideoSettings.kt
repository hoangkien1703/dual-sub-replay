package com.kienhoang.dualsubreplay.ui

/** What the website browser can change in the app's subtitle settings. */
internal class WebVideoSettings(
    val source: (String) -> Unit,
    val target: (String) -> Unit,
    val visibility: (Boolean, CaptionVisibility) -> Unit,
    val onOpenAll: () -> Unit,
)
