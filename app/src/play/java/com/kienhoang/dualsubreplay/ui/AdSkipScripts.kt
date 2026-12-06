package com.kienhoang.dualsubreplay.ui

import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.Composable
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import kotlinx.coroutines.flow.StateFlow

/** The Google Play build never skips YouTube ads or sponsor parts (docs/specs/2026-12-06-play-strip-forbidden-code.md). */
@Composable
internal fun AdSkipPageScripts(
    webView: WebView,
    active: StateFlow<Boolean>,
    resting: () -> Boolean = { false },
    pageView: () -> View = { webView },
) = Unit

internal fun adSkipRests(
    onScreen: Boolean,
    playback: WebVideoPlayback?,
): Boolean = true

@Composable
internal fun AdSkipSettingsSection() = Unit
