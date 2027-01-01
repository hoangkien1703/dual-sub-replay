package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI

/*
 * Celebrations, special effects, banners and notifications show only on the YouTube home page (owner rule
 * 2026-12-16, after a milestone card closed at once because the app opened straight into a video). One that comes
 * up anywhere else waits and shows the next time the person reaches the home page. Once shown it stays, whatever
 * page opens next, until it is tapped or [HOME_CARD_SHOW_MS] passes. Errors and important notices (the security
 * update, a crash, a remote notice) are not covered: they show where they happen. See docs/agents/ui-rules.md.
 */

/** How long a home-page card stays when nobody taps it. */
internal const val HOME_CARD_SHOW_MS = 10_000L

/** True for the YouTube home page itself (`https://m.youtube.com/`, `https://www.youtube.com/` and the like). */
internal fun isYouTubeHomeUrl(url: String?): Boolean {
    val uri = url?.let { runCatching { URI(it) }.getOrNull() } ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase()?.removeSuffix(".") ?: return false
    val youTube = host == "youtube.com" || host == "m.youtube.com" || host == "www.youtube.com"
    return youTube && uri.rawPath.orEmpty().let { it.isEmpty() || it == "/" }
}

/**
 * True while the YouTube home page shows: no video open and the page is YouTube's home. A Start page tab keeps the last
 * page's address, so it never counts.
 */
internal fun DualSubUiState.onYouTubeHome(): Boolean =
    activeVideoId == null && browserTabs.active?.startPage != true && isYouTubeHomeUrl(browserUrl)

/**
 * Whether the main screen shows the YouTube home page (on a TV, the app's own TV home), published to
 * [YouTubeHomePage] for the cards drawn outside the main screen.
 */
@Composable
internal fun rememberHomePageShown(
    state: DualSubUiState,
    tvLayout: Boolean,
    tvHomeShown: Boolean,
): Boolean {
    val onHome = if (tvLayout) tvHomeShown else state.onYouTubeHome()
    SideEffect { YouTubeHomePage.set(onHome) }
    DisposableEffect(Unit) { onDispose { YouTubeHomePage.set(false) } }
    return onHome
}

/** Whether the main screen shows the YouTube home page (TV: the app's own TV home), for cards drawn outside it. */
internal object YouTubeHomePage {
    private val mutableOnHome = MutableStateFlow(false)
    val onHome: StateFlow<Boolean> = mutableOnHome.asStateFlow()

    fun set(onHome: Boolean) {
        mutableOnHome.value = onHome
    }
}

/**
 * Whether a home-page card shows: it has something to show ([ready]), was not put away after its time, and is on
 * the home page now or has already shown there ([shownOnHome]), so a page change never takes it away.
 */
internal fun homeCardShows(
    ready: Boolean,
    onHome: Boolean,
    shownOnHome: Boolean,
    putAway: Boolean,
): Boolean = ready && !putAway && (shownOnHome || onHome)

/**
 * Whether a home-page card shows now. [ready] says it has something to show; [key] tells one card from the next, so
 * a new one waits for the home page again. After [HOME_CARD_SHOW_MS] with no tap it is put away and [onTimeout] runs
 * (a celebration then counts as seen); a card put away that is still unanswered comes back after the app opens again.
 */
@Composable
internal fun rememberHomeCardShows(
    ready: Boolean,
    onHome: Boolean,
    key: Any? = null,
    onTimeout: () -> Unit = {},
): Boolean {
    var shownOnHome by remember(key) { mutableStateOf(false) }
    var putAway by remember(key) { mutableStateOf(false) }
    val shows = homeCardShows(ready, onHome, shownOnHome, putAway)
    val timeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(key, ready) {
        if (!ready) {
            shownOnHome = false
            putAway = false
        }
    }
    LaunchedEffect(key, shows) {
        if (shows) {
            shownOnHome = true
            delay(HOME_CARD_SHOW_MS)
            putAway = true
            shownOnHome = false
            timeout()
        }
    }
    LifecycleStartEffect(key) {
        putAway = false
        onStopOrDispose { }
    }
    return shows
}
