package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.kienhoang.dualsubreplay.ui.theme.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.playback.AdHold
import com.kienhoang.dualsubreplay.playback.OffScreenAdResume
import com.kienhoang.dualsubreplay.playback.PlaybackGap
import com.kienhoang.dualsubreplay.playback.VideoPositionStore
import com.kienhoang.dualsubreplay.playback.VideoResumeKeeper
import com.kienhoang.dualsubreplay.playback.WEB_VIDEO_STATE_SCRIPT
import com.kienhoang.dualsubreplay.playback.VIDEO_SITE_DOCUMENT_START_ORIGINS
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand
import com.kienhoang.dualsubreplay.playback.evaluateKeepPlayingWhenHiddenScript
import com.kienhoang.dualsubreplay.playback.installKeepPlayingWhenHiddenScript
import com.kienhoang.dualsubreplay.playback.isPlaying
import com.kienhoang.dualsubreplay.playback.parseWebVideoPlayback
import com.kienhoang.dualsubreplay.playback.startPlaybackServiceIfNeeded
import com.kienhoang.dualsubreplay.playback.watchEarphonesUnplugged
import com.kienhoang.dualsubreplay.playback.webVideoAnswer
import com.kienhoang.dualsubreplay.playback.webVideoCommandScript
import java.net.URI
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener

private const val BROWSER_LOG_TAG = "DualSubBrowser"
// Keep native karaoke tracking close to YouTube's own transcript cadence. 250 ms
// polling made spoken-word changes visibly trail fast speech by up to a quarter
// second; 100 ms keeps the highlight responsive without polling every frame.
// A paused video or a page without one is read less often (PagePollPacing.kt).
private const val PLAYBACK_POLL_INTERVAL_MS = PLAYBACK_POLL_PLAYING_MS
private const val SIGN_IN_POLL_INTERVAL_MS = 500L

// Earphone buttons and the media notification need the video's state also off screen.
private const val MEDIA_STATE_POLL_INTERVAL_MS = 1_000L
private val OFF_SCREEN_REPEAT_DELAYS_MS = listOf(300L, 1_500L)
private val destroyedWebViews = Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())
private val trustedGoogleSignInHosts = setOf(
    "accounts.google.com",
    "accounts.googleusercontent.com",
    "accounts.youtube.com",
    "consent.google.com",
    "google.com",
    "myaccount.google.com",
)
private val authenticatedYouTubeCookieNames = setOf(
    "APISID",
    "HSID",
    "LOGIN_INFO",
    "SAPISID",
    "SID",
    "SSID",
    "__Secure-1PAPISID",
    "__Secure-1PSID",
    "__Secure-3PAPISID",
    "__Secure-3PSID",
)

internal data class BrowseVideoSelection(val videoId: String, val canonicalUrl: String)

internal enum class EmbeddedNavigationDecision {
    YOUTUBE_WEB,

    /** A Bilibili page (and its sign-in pages) while that Beta site is on. */
    BILIBILI_WEB,
    GOOGLE_SIGN_IN,
    OPEN_EXTERNAL,
    BLOCK,
}

/** The video a page [url] plays: a YouTube id, or a Bilibili key on a Beta Bilibili page. */
internal fun browseVideoSelection(url: String): BrowseVideoSelection? {
    val videoId = VideoKeys.fromUrl(url) ?: return null
    if (VideoKeys.isBilibili(videoId) && !isVideoSiteUrl(url)) return null
    return BrowseVideoSelection(videoId, VideoKeys.watchUrl(videoId))
}

internal fun isYouTubeWebUrl(url: String): Boolean {
    return classifyMainFrameUrl(url) == EmbeddedNavigationDecision.YOUTUBE_WEB
}

/** A page the app shows and reads: YouTube, or a Bilibili site whose Beta switch is on. */
internal fun isVideoSiteUrl(url: String): Boolean = classifyMainFrameUrl(url).isVideoSite()

/**
 * A watch page whose video gets the notification, earphone buttons and off-screen playback: a YouTube
 * video, or a Bilibili one while its Beta switch is on (25kiuo, Discussion #81, 2026-11-29: Bilibili still
 * paused with the screen off, because the app published no video for its page and paused it).
 */
internal fun isPlayableVideoPage(url: String): Boolean = isVideoSiteUrl(url) && browseVideoSelection(url) != null

internal fun EmbeddedNavigationDecision.isVideoSite(): Boolean =
    this == EmbeddedNavigationDecision.YOUTUBE_WEB || this == EmbeddedNavigationDecision.BILIBILI_WEB

internal fun classifyMainFrameUrl(url: String): EmbeddedNavigationDecision {
    val uri = runCatching { URI(url) }.getOrNull() ?: return EmbeddedNavigationDecision.BLOCK
    if (!uri.scheme.equals("https", ignoreCase = true)) return EmbeddedNavigationDecision.BLOCK
    if (uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) {
        return EmbeddedNavigationDecision.BLOCK
    }
    val host = uri.host?.lowercase()?.removeSuffix(".")
        ?: return EmbeddedNavigationDecision.BLOCK
    return when {
        host in trustedGoogleSignInHosts -> EmbeddedNavigationDecision.GOOGLE_SIGN_IN
        host == "youtube.com" || host.endsWith(".youtube.com") -> {
            EmbeddedNavigationDecision.YOUTUBE_WEB
        }
        isBilibiliAppDownload(host, uri.rawQuery) -> EmbeddedNavigationDecision.BLOCK
        VideoKeys.bilibiliSiteOfHost(host)?.let(BetaSites::isOn) == true -> EmbeddedNavigationDecision.BILIBILI_WEB
        else -> EmbeddedNavigationDecision.OPEN_EXTERNAL
    }
}

/** Bilibili's own app pages: its download pages, and Google Play's pages for its apps (Bilibili beta). */
private val BILIBILI_APP_PACKAGES = setOf("tv.danmaku.bili", "com.bilibili.app.in", "com.bstar.intl")

private fun isBilibiliAppDownload(
    host: String,
    rawQuery: String?,
): Boolean =
    host == "d.bilibili.com" || host == "d.biliintl.com" ||
        (host == "play.google.com" && rawQuery.orEmpty().split('&').any { it.removePrefix("id=") in BILIBILI_APP_PACKAGES })

/**
 * A Bilibili page that sends itself to another site with no tap (its app fallback, seen on the laptop
 * emulator 2026-11-20) must not open the browser or another app; a link the user taps still does.
 */
internal fun blocksUntappedExit(
    currentUrl: String?,
    destination: EmbeddedNavigationDecision,
    hasGesture: Boolean,
): Boolean =
    !hasGesture && destination == EmbeddedNavigationDecision.OPEN_EXTERNAL &&
        currentUrl?.let(::classifyMainFrameUrl) == EmbeddedNavigationDecision.BILIBILI_WEB

/** The open tab's id, so a tab switch can drop the shared web view's Back history. */
internal val LocalBrowserTabId = compositionLocalOf<Long?> { null }

internal fun isSignOutNavigation(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return false
    val host = uri.host?.lowercase()?.removeSuffix(".") ?: return false
    if (host != "accounts.google.com" && host != "accounts.youtube.com") return false
    val path = uri.path?.trimEnd('/')?.lowercase() ?: return false
    return path == "/logout" || path == "/signoutoptions"
}

internal fun shouldOpenInsideApp(destination: EmbeddedNavigationDecision): Boolean =
    destination.isVideoSite() || destination == EmbeddedNavigationDecision.GOOGLE_SIGN_IN

/**
 * While Google sign-in runs, its steps pass through Google's other hosts (country domains such as
 * google.com.vn, gstatic.com, googleusercontent.com), and their cookies must land in this WebView, so
 * those stay inside. Any other page opens in the browser as usual: the WebView shows no address, so
 * a page outside Google would be one the user cannot check.
 */
internal fun shouldOpenInsideApp(
    url: String,
    destination: EmbeddedNavigationDecision,
    signInEmbeddingActive: Boolean,
): Boolean {
    if (shouldOpenInsideApp(destination)) return true
    return signInEmbeddingActive && destination == EmbeddedNavigationDecision.OPEN_EXTERNAL && isGoogleSignInStepUrl(url)
}

private val googleSignInStepDomains =
    listOf(
        """google(?:\.com|\.co)?\.[a-z]{2,3}""",
        """gstatic\.com""",
        """googleusercontent\.com""",
        """googleapis\.com""",
        """withgoogle\.com""",
    )
private val googleSignInStepHost = Regex("^(?:[a-z0-9-]+\\.)*(?:" + googleSignInStepDomains.joinToString("|") + ")$")

/** An `https` address on one of Google's own hosts ([classifyMainFrameUrl] has checked scheme, port and user info). */
internal fun isGoogleSignInStepUrl(url: String): Boolean {
    val host = runCatching { URI(url).host }.getOrNull()?.lowercase()?.removeSuffix(".") ?: return false
    return googleSignInStepHost.matches(host)
}

internal fun trustedEmbeddedUrlOrHome(url: String): String =
    url.takeIf { shouldOpenInsideApp(classifyMainFrameUrl(it)) } ?: YOUTUBE_HOME_URL

private fun openExternalHttpsUrl(context: android.content.Context, url: String) {
    if (classifyMainFrameUrl(url) != EmbeddedNavigationDecision.OPEN_EXTERNAL) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure { error ->
        Log.w(BROWSER_LOG_TAG, "No activity could open external HTTPS navigation.", error)
    }
}

internal fun WebSettings.applyEmbeddedSecurityPolicy() {
    allowFileAccess = false
    allowContentAccess = false
    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    safeBrowsingEnabled = true
}

internal fun hasAuthenticatedYouTubeCookie(cookieHeader: String?): Boolean {
    if (cookieHeader.isNullOrBlank()) return false
    return cookieHeader.split(';').any { cookie ->
        cookie.substringBefore('=').trim() in authenticatedYouTubeCookieNames
    }
}

internal fun shouldAutoReturnAfterSignIn(
    startedWithSessionCookies: Boolean,
    sessionCookiesPresent: Boolean,
): Boolean = !startedWithSessionCookies && sessionCookiesPresent

private fun CookieManager.hasStoredYouTubeSessionCookie(): Boolean =
    sequenceOf("https://www.youtube.com", "https://m.youtube.com").any { url ->
        hasAuthenticatedYouTubeCookie(getCookie(url))
    }

internal val youtubePlayerControlsVisible = MutableStateFlow(false)
internal val youtubeNativeDialogVisible = MutableStateFlow(false)
internal val youtubeFullscreenActive = MutableStateFlow(false)

/** The watch page player's last reported frame; kept while the page briefly has no player. */
internal val youtubePlayerFrame = MutableStateFlow<PagePlayerFrame?>(null)

/** Optional request substitution lets integration tests run the complete player with offline pages. */
internal val LocalYouTubeRequestInterceptor =
    staticCompositionLocalOf<((WebView, WebResourceRequest) -> WebResourceResponse?)?> { null }

private data class WebFullscreenSession(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback,
)

internal class YouTubeWebController {
    private var bindingToken: Any? = null
    private var replayAction: ((Float) -> Unit)? = null
    private var scriptAction: ((String) -> Unit)? = null
    private var pendingClip: com.kienhoang.dualsubreplay.data.SavedWord? = null
    private var pendingClipMuted = false
    private var playingClipVideo: String? = null

    /** Told of each seek to a line that does not come from the play modes (a tapped line, the AI, the TV remote). */
    var learnerSeekListener: ((Float) -> Unit)? = null

    fun bindScripts(action: (String) -> Unit) { scriptAction = action }
    fun pause() {
        pendingClip = null
        playingClipVideo = null
        scriptAction?.invoke(webPauseScript())
    }

    /** Plays the page video on from where it is. */
    fun play() {
        scriptAction?.invoke(webPlayScript())
    }

    /** Plays [word]'s clip in the page video; [muted] (a replay only for the card's sound) keeps it silent. */
    fun replayClip(
        word: com.kienhoang.dualsubreplay.data.SavedWord,
        muted: Boolean = false,
    ) {
        pause()
        seekAfterAd = null
        pendingClip = word
        pendingClipMuted = muted
    }
    fun pageChanged(url: String) {
        if (playingClipVideo != null && playingClipVideo != browseVideoSelection(url)?.videoId) pause()
    }
    fun observePage(url: String) {
        val videoId = browseVideoSelection(url)?.videoId
        if (playingClipVideo != null && playingClipVideo != videoId) pause()
        val clip = pendingClip ?: return
        if (videoId != clip.videoId) return
        pendingClip = null
        playingClipVideo = videoId
        scriptAction?.invoke(webClipReplayScript(videoId.orEmpty(), clip.startMs, clip.endMs, pendingClipMuted))
    }

    fun bind(replayFrom: (Float) -> Unit): Any {
        val token = Any()
        bindingToken = token
        replayAction = replayFrom
        return token
    }

    fun unbind(token: Any) {
        if (bindingToken !== token) return
        bindingToken = null
        replayAction = null
        scriptAction = null
        pendingClip = null
        playingClipVideo = null
    }

    fun replayFrom(
        second: Float,
        byPlayMode: Boolean = false,
    ) {
        val target = second.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
        if (adShowing) {
            if (!byPlayMode) seekAfterAd = target
            return
        }
        pause()
        if (!byPlayMode) learnerSeekListener?.invoke(target)
        replayAction?.invoke(target)
    }

    fun setPlaybackSpeed(rate: Float) {
        if (adShowing) {
            speedAfterAd = rate
            return
        }
        scriptAction?.invoke(webPlaybackSpeedScript(rate))
    }

    /**
     * True while YouTube plays an ad, until the video itself is back ([AdHold]): the page's time is not the
     * video's, so subtitles, play modes and watch time wait. The app never seeks or changes the speed of an
     * ad; a line tapped meanwhile plays once the ad is over.
     */
    var adShowing = false
        private set

    private var adVideoId: String? = null
    private var seekAfterAd: Float? = null
    private var speedAfterAd: Float? = null

    /** The page's latest word on ads for [videoId]; what the learner asked for during one runs after it. */
    fun onAdShowing(
        videoId: String?,
        showing: Boolean,
    ) {
        if (videoId != adVideoId) {
            adVideoId = videoId
            seekAfterAd = null
            speedAfterAd = null
        }
        adShowing = showing
        if (showing) return
        speedAfterAd?.let { rate ->
            speedAfterAd = null
            setPlaybackSpeed(rate)
        }
        seekAfterAd?.let { second ->
            seekAfterAd = null
            replayFrom(second)
        }
    }

    /**
     * True while the tap bar shows a selected word or phrase: the play modes start no playback, so a
     * word looked up during a pause between repeats or a Shadowing turn keeps its card. Their wait
     * goes on once the card closes (25kiuo, #81, 2026-12-15).
     */
    @Volatile var playModesHeld = false

    /** True while a saved word's clip is about to play or plays; the play modes leave it alone. */
    val clipPlaying: Boolean get() = pendingClip != null || playingClipVideo != null

    /** Pauses the video with it at [second] (Read first). */
    fun seekPaused(second: Float) {
        if (adShowing) return
        scriptAction?.invoke(webSeekPausedScript(second))
    }

    /** Slow replay on a second tap: plays at [rate] for [safetyMs], or brings the user's speed back when null. */
    fun setSlowReplay(
        rate: Float?,
        safetyMs: Long,
    ) {
        if (adShowing && rate != null) return
        scriptAction?.invoke(webSlowReplayScript(rate, safetyMs))
    }

    /** Skip silence: plays at [rate] for at most [safetyMs], or brings the user's speed back when null. */
    fun setGapSpeed(
        rate: Float?,
        safetyMs: Long,
    ) {
        scriptAction?.invoke(webGapSpeedScript(rate, safetyMs))
    }
}

@Composable
internal fun rememberYouTubeWebController(): YouTubeWebController = remember { YouTubeWebController() }

/**
 * Hosts the complete YouTube experience in one persistent WebView. The same native page video
 * supplies playback, controls, comments, recommendations, subtitle timing, and replay seeking.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SingleYouTubePage(
    initialUrl: String,
    navigationRequestId: Long,
    controller: YouTubeWebController,
    onPageChanged: (String) -> Unit,
    onPlaybackSecond: (videoId: String, second: Float, liveCaption: LiveCaptionSample?, sessionId: String) -> Unit,
    onPlaybackPaused: (String, Boolean) -> Unit = { _, _ -> },
    liveCaptionCaptureEnabled: Boolean = false,
    pageCaptions: PageCaptions = PageCaptions.SHOWN,
    captionTrackTarget: CaptionTrackTarget? = null,
    fullscreenOverlay: (@Composable BoxScope.() -> Unit)? = null,
    fullscreenPanel: (@Composable RowScope.() -> Unit)? = null,
    fullscreenVideoFraction: Float = 1f,
    modifier: Modifier = Modifier,
    account: Int = MAIN_TAB_ACCOUNT,
    tabActions: BrowserTabActions? = null,
) {
    val context = LocalContext.current
    // The tab's Google account: its own cookies, so its own sign-in (YouTubeTabAccounts.kt).
    val cookies = remember { tabCookieManager(account) }
    var longPressedLink by remember { mutableStateOf<LongPressedVideoLink?>(null) }
    val resources = LocalResources.current
    val requestInterceptor = LocalYouTubeRequestInterceptor.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val currentOnPlaybackSecond by rememberUpdatedState(onPlaybackSecond)
    val currentOnPlaybackPaused by rememberUpdatedState(onPlaybackPaused)
    val currentLiveCaptionCaptureEnabled by rememberUpdatedState(liveCaptionCaptureEnabled)
    val currentPageCaptions by rememberUpdatedState(pageCaptions)
    val currentCaptionTrackTarget by rememberUpdatedState(captionTrackTarget)
    var canGoBack by remember { mutableStateOf(false) }
    var lifecycleStarted by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    // Flows, not Compose state, because Compose does not recompose while the app is stopped
    // (docs/specs/2026-11-30-battery-use.md): the page helpers must still stop when it leaves the screen.
    val onScreen = remember { MutableStateFlow(lifecycleStarted) }
    val pageActive = remember { MutableStateFlow(lifecycleStarted) }
    val openWatch = VideoOpenWatch.Shared
    LaunchedEffect(Unit) {
        combine(onScreen, WebVideoBridge.playback) { shown, playback ->
            pageWorkWanted(shown, playback.isPlaying(), playsOffScreen())
        }.distinctUntilChanged().collectLatest { wanted ->
            // An ad or a short pause off screen keeps them going a while: the ad resume needs them.
            if (!wanted && pageActive.value) delay(PAGE_WORK_STOP_DELAY_MS)
            pageActive.value = wanted
        }
    }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var rendererRecoveryUsed by remember { mutableStateOf(false) }
    var webViewUnavailable by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<PageProblem?>(null) }
    var retryingOfflinePage by remember { mutableStateOf(false) }

    // WebView keeps drawing the old document between reload() and the first new frame.
    fun startPageLoad() {
        retryingOfflinePage = nextRetryingOfflinePage(retryingOfflinePage, pageError, OfflineRetryEvent.START_LOAD)
        pageError = null
    }

    fun finishOfflineRetry() {
        retryingOfflinePage = nextRetryingOfflinePage(retryingOfflinePage, pageError, OfflineRetryEvent.STOPPED_OR_SETTLED)
    }

    var fullscreenSession by remember { mutableStateOf<WebFullscreenSession?>(null) }
    var pageLoads by remember { mutableIntStateOf(0) }
    var googleSignInInProgress by remember { mutableStateOf(false) }
    var signInStartedWithCookies by remember { mutableStateOf(false) }
    var signInEmbedUntilYouTubeLands by remember { mutableStateOf(false) }
    var signInReturnUrl by remember { mutableStateOf<String?>(null) }
    var lastKnownUrl by remember { mutableStateOf(trustedEmbeddedUrlOrHome(initialUrl)) }
    var handledNavigationRequestId by remember { mutableLongStateOf(navigationRequestId) }
    // Where each video was left, so it reopens there (VideoResume.kt).
    val resumeKeeper = remember { VideoResumeKeeper(VideoPositionStore.get(context)) }
    // Every tab shows in this one web view: after a switch, Back must not lead into the last tab's pages.
    val tabId = LocalBrowserTabId.current
    var shownTabId by remember { mutableStateOf(tabId) }
    var forgetHistoryOnLoad by remember { mutableStateOf(false) }

    fun reportNavigation(view: WebView, url: String?) {
        val currentUrl = url?.takeIf(String::isNotBlank) ?: return
        controller.pageChanged(currentUrl)
        canGoBack = view.canGoBack()
        if (!isVideoSiteUrl(currentUrl)) return
        lastKnownUrl = currentUrl
        currentOnPageChanged(currentUrl)
        if (googleSignInInProgress || signInEmbedUntilYouTubeLands) {
            googleSignInInProgress = false
            signInEmbedUntilYouTubeLands = false
            signInStartedWithCookies = false
            signInReturnUrl = null
            cookies.flush()
        }
    }

    val webView = remember(webViewGeneration) {
        if (BuildConfig.DEBUG) {
            val packageInfo = WebView.getCurrentWebViewPackage()
            Log.d(
                BROWSER_LOG_TAG,
                "WebView=${packageInfo?.packageName ?: "unknown"}/${packageInfo?.versionName ?: "unknown"}",
            )
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        OffScreenPlaybackWebView(context) { WebVideoBridge.playback.value.isPlaying() }.apply {
            useTabAccount(account)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.applyEmbeddedSecurityPolicy()
            settings.mediaPlaybackRequiresUserGesture = !lifecycleStarted
            settings.setSupportMultipleWindows(false)
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            settings.textZoom = 100
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(
                    view: View,
                    callback: CustomViewCallback,
                ) {
                    fullscreenSession?.callback?.onCustomViewHidden()
                    (view.parent as? ViewGroup)?.removeView(view)
                    fullscreenSession = WebFullscreenSession(view, callback)
                    youtubeFullscreenActive.value = true
                }

                override fun onReceivedTitle(
                    view: WebView,
                    title: String?,
                ) {
                    val url = view.url.orEmpty()
                    if (isVideoSiteUrl(url)) tabActions?.pageTitle?.invoke(url, title)
                }

                override fun onHideCustomView() {
                    youtubeFullscreenActive.value = false
                    val session = fullscreenSession ?: return
                    fullscreenSession = null
                    (session.view.parent as? ViewGroup)?.removeView(session.view)
                    runCatching { session.callback.onCustomViewHidden() }
                }
            }
            cookies.setAcceptCookie(true)
            cookies.setAcceptThirdPartyCookies(this, true)
            if (tabActions != null) listenForVideoLongPress { longPressedLink = it }
            if (movesStuckRows()) noteStuckRows()
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                if (playsOffScreen()) {
                    installKeepPlayingWhenHiddenScript(this, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                }
                // Before the page player loads, so its caption downloads are kept for the full transcript.
                WebViewCompat.addDocumentStartJavaScript(this, WEB_CAPTION_CAPTURE_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                if (hidesOpenAppButton()) {
                    WebViewCompat.addDocumentStartJavaScript(this, WEB_HIDE_OPEN_APP_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                    WebViewCompat.addDocumentStartJavaScript(this, WEB_CLOSE_APP_POPUP_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                }
                if (movesStuckRows()) {
                    WebViewCompat.addDocumentStartJavaScript(this, WEB_STUCK_ROW_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                }
                WebViewCompat.addDocumentStartJavaScript(this, WEB_SEARCH_ON_TOP_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                WebViewCompat.addDocumentStartJavaScript(this, WEB_FULLSCREEN_TAP_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                WebViewCompat.addDocumentStartJavaScript(this, WEB_AUTO_UNMUTE_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                WebViewCompat.addDocumentStartJavaScript(this, WEB_SHELL_IDLE_WAKE_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
                WebViewCompat.addDocumentStartJavaScript(this, WEB_PLAYBACK_SNAPSHOT_INSTALL_SCRIPT, VIDEO_SITE_DOCUMENT_START_ORIGINS)
            }

            webViewClient = object : WebViewClient() {
                private fun handleMainFrameUrl(view: WebView, url: String): Boolean {
                    val destination = classifyMainFrameUrl(url)
                    if (BuildConfig.DEBUG) {
                        val sanitized = runCatching { URI(url) }.getOrNull()
                            ?.let { "${it.scheme}://${it.host}${it.path}" }
                            ?: "unparsed"
                        Log.d(BROWSER_LOG_TAG, "Main frame $destination: $sanitized")
                    }
                    val signInEmbeddingActive = googleSignInInProgress || signInEmbedUntilYouTubeLands
                    if (shouldOpenInsideApp(url, destination, signInEmbeddingActive)) {
                        if (destination.isVideoSite()) {
                            reportNavigation(view, url)
                        } else if (!googleSignInInProgress && !isSignOutNavigation(url)) {
                            signInReturnUrl = lastKnownUrl
                            signInStartedWithCookies = cookies.hasStoredYouTubeSessionCookie()
                            googleSignInInProgress = true
                        }
                        return false
                    }
                    return when (destination) {
                        EmbeddedNavigationDecision.OPEN_EXTERNAL -> {
                            finishOfflineRetry()
                            view.stopLoading()
                            openExternalHttpsUrl(context, url)
                            true
                        }

                        EmbeddedNavigationDecision.BLOCK -> {
                            finishOfflineRetry()
                            view.stopLoading()
                            true
                        }
                        EmbeddedNavigationDecision.YOUTUBE_WEB,
                        EmbeddedNavigationDecision.BILIBILI_WEB,
                        EmbeddedNavigationDecision.GOOGLE_SIGN_IN -> false
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    if (!request.isForMainFrame) return false
                    val url = request.url.toString()
                    if (opensYouTubeApp(url, request.hasGesture())) {
                        openInYouTubeApp(context, view.url)
                        return true
                    }
                    if (blocksUntappedExit(view.url, classifyMainFrameUrl(url), request.hasGesture())) return true
                    return handleMainFrameUrl(view, url)
                }

                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                    handleMainFrameUrl(view, url)

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest,
                ): WebResourceResponse? = requestInterceptor?.invoke(view, request) ?: super.shouldInterceptRequest(view, request)

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    reportNavigation(view, url)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    youtubeNativeDialogVisible.value = false
                    pageLoads += 1
                    startPageLoad()
                    if (url != null && handleMainFrameUrl(view, url)) return
                    reportNavigation(view, url)
                }

                override fun onPageCommitVisible(
                    view: WebView,
                    url: String?,
                ) {
                    finishOfflineRetry()
                    // The first page has something on screen: the app-open logo can move (AppOpenMotion.kt).
                    AppOpenMotion.markPageReady()
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    finishOfflineRetry()
                    AppOpenMotion.markPageReady()
                    if (url != null && handleMainFrameUrl(view, url)) return
                    rendererRecoveryUsed = false
                    webViewUnavailable = false
                    if (forgetHistoryOnLoad) {
                        forgetHistoryOnLoad = false
                        view.clearHistory()
                    }
                    reportNavigation(view, url)
                    if (url != null && classifyMainFrameUrl(url) == EmbeddedNavigationDecision.BILIBILI_WEB) {
                        // Keeps a Bilibili sign-in, whose cookies the subtitle requests send.
                        cookies.flush()
                        hideBilibiliAppOverlay(view)
                        view.evaluateJavascript(webCaptionVisibilityScript(currentPageCaptions), null)
                    }
                    if (url?.let(::isVideoSiteUrl) == true && playsOffScreen()) {
                        evaluateKeepPlayingWhenHiddenScript(view)
                    }
                    if (url?.let(::isYouTubeWebUrl) == true) {
                        cookies.flush()
                        if (hidesOpenAppButton()) {
                            view.evaluateJavascript(WEB_HIDE_OPEN_APP_SCRIPT, null)
                            view.evaluateJavascript(WEB_CLOSE_APP_POPUP_SCRIPT, null)
                        }
                        if (movesStuckRows()) view.evaluateJavascript(WEB_STUCK_ROW_SCRIPT, null)
                        view.evaluateJavascript(WEB_SEARCH_ON_TOP_SCRIPT, null)
                        view.evaluateJavascript(WEB_FULLSCREEN_TAP_SCRIPT, null)
                        view.evaluateJavascript(WEB_AUTO_UNMUTE_SCRIPT, null)
                        view.evaluateJavascript(WEB_SHELL_IDLE_WAKE_SCRIPT, null)
                        view.evaluateJavascript(webCaptionTrackSyncScript(currentCaptionTrackTarget), null)
                        view.evaluateJavascript(
                            webLiveCaptionConfigurationScript(currentLiveCaptionCaptureEnabled),
                            null,
                        )
                        view.evaluateJavascript(
                            webCaptionVisibilityScript(currentPageCaptions),
                            null,
                        )
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError,
                ) {
                    super.onReceivedError(view, request, error)
                    if (request.isForMainFrame) {
                        finishOfflineRetry()
                        pageError =
                            if (pageFailedOffline(error.errorCode, context.hasInternetNow())) {
                                PageProblem(resources.getString(R.string.player_no_internet), offline = true)
                            } else {
                                PageProblem(resources.getString(R.string.player_youtube_could_not_load, error.description))
                            }
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: WebResourceResponse,
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                        finishOfflineRetry()
                        pageError = PageProblem(resources.getString(R.string.player_youtube_http_error, errorResponse.statusCode))
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    finishOfflineRetry()
                    val crashed = detail.didCrash()
                    val message = if (crashed) {
                        "The Android WebView renderer crashed."
                    } else {
                        "Android stopped the WebView renderer to reclaim memory."
                    }
                    Log.e(BROWSER_LOG_TAG, message)
                    val reloadMessage =
                        if (crashed) R.string.player_webview_renderer_crashed_reload else R.string.player_webview_renderer_reclaimed_reload
                    webViewUnavailable = true
                    view.post {
                        view.destroySafely()
                        if (!rendererRecoveryUsed) {
                            rendererRecoveryUsed = true
                            webViewUnavailable = false
                            webViewGeneration += 1
                        } else {
                            pageError = PageProblem(resources.getString(reloadMessage))
                        }
                    }
                    return true
                }
            }
            val firstUrl = trustedEmbeddedUrlOrHome(lastKnownUrl)
            resumeKeeper.expectLoad(firstUrl)
            loadUrl(firstUrl)
        }
    }

    LaunchedEffect(navigationRequestId, initialUrl, webView) {
        if (navigationRequestId == handledNavigationRequestId) return@LaunchedEffect
        handledNavigationRequestId = navigationRequestId
        if (!isVideoSiteUrl(initialUrl)) return@LaunchedEffect
        if (tabId != shownTabId) {
            shownTabId = tabId
            forgetHistoryOnLoad = true
        }
        resumeKeeper.expectLoad(initialUrl)
        webView.loadUrl(initialUrl)
    }

    LaunchedEffect(webView, pageCaptions) {
        if (webView.url.orEmpty().let(::isVideoSiteUrl)) {
            webView.evaluateJavascript(webCaptionVisibilityScript(pageCaptions), null)
        }
    }

    LaunchedEffect(webView, captionTrackTarget) {
        if (webView.url.orEmpty().let(::isYouTubeWebUrl)) {
            webView.evaluateJavascript(webCaptionTrackSyncScript(captionTrackTarget), null)
        }
    }

    LaunchedEffect(webView, liveCaptionCaptureEnabled) {
        onScreen.collect { shown ->
            if (webView.url.orEmpty().let(::isYouTubeWebUrl)) {
                if (liveCaptionCaptureEnabled && shown) {
                    openWatch.onStep(VideoOpenStep.CAPTIONS, android.os.SystemClock.elapsedRealtime())
                }
                webView.evaluateJavascript(webLiveCaptionConfigurationScript(liveCaptionCaptureEnabled && shown), null)
            }
        }
    }

    PageTranscriptReader(webView, active = pageActive)
    PageTranslationReader(webView, active = pageActive)
    StudyPageScripts(webView, enabled = rememberStudySettings().value.blurBox, active = pageActive)
    LineAudioPageScripts(webView, active = pageActive)
    ScreenTextReader(webView, onScreen = onScreen)
    LiveAudioCaptionReader(webView, onScreen = onScreen)
    AdSkipPageScripts(
        webView,
        active = pageActive,
        resting = { adSkipRests(onScreen = onScreen.value, WebVideoBridge.playback.value) },
        pageView = { fullscreenSession?.view ?: webView },
    )
    TvPageScripts(webView, tvLayout = LocalTvLayout.current, active = pageActive)
    BlankPageRepair(
        webView,
        loads = pageLoads,
        onScreen = onScreen,
        videoFullscreen = fullscreenSession != null,
        onReload = { wakeSurface ->
            resumeKeeper.expectReload()
            webView.wakeAndReload(wakeSurface)
        },
    )
    DisposableEffect(webView) {
        val focusPage: () -> Unit = { webView.requestFocus() }
        TvRemoteKeys.focusPage = focusPage
        onDispose { if (TvRemoteKeys.focusPage === focusPage) TvRemoteKeys.focusPage = null }
    }

    val pollNow = remember(webView) { Channel<Unit>(Channel.CONFLATED) }
    // Off screen (screen off, or the app in the background) it goes on while the play modes or the loop
    // steer a playing video, so they keep their line (25kiuo, #81, 2026-11-12); otherwise it rests.
    LaunchedEffect(webView, fullscreenSession, initialUrl) {
        val polling = { lifecycleStarted || (StudyOffScreen.steering && WebVideoBridge.playback.value.isPlaying()) }
        val gate = PlaybackSnapshotGate()
        val clock = CaptionPlaybackClock()
        val adHold = AdHold()
        var pending = false
        var lastRequest = 0L
        var lastUrl: String? = null
        var latest: WebPlaybackSnapshot? = null
        var woken = false
        val ticker =
            launch {
                while (isActive) {
                    if (!polling()) {
                        delay(OFF_SCREEN_IDLE_MS)
                        continue
                    }
                    val snapshot = clock.sample()
                    val now = android.os.SystemClock.elapsedRealtime()
                    val position = clock.position(now)
                    val selection = snapshot?.url?.takeIf { it == webView.url }?.let(::browseVideoSelection)
                    val inAd = selection != null && adHold.holds(selection.videoId, snapshot.adState(), now)
                    controller.onAdShowing(selection?.videoId, inAd)
                    if (selection != null && position != null) {
                        currentOnPlaybackPaused(selection.videoId, snapshot.paused)
                        currentOnPlaybackSecond(
                            selection.videoId,
                            position / 1000f,
                            captionOrScreenText(selection.videoId, snapshot.liveCaption),
                            snapshot.sessionId,
                        )
                    }
                    // Off screen nothing shows the karaoke word, and the play modes need only the poll's pace.
                    delay(if (lifecycleStarted) playbackTickIntervalMs(latest) else PLAYBACK_POLL_PLAYING_MS)
                }
            }
        try {
            while (isActive) {
                val now = android.os.SystemClock.elapsedRealtime()
                val url = webView.url.orEmpty()
                if (lifecycleStarted) openWatch.onPage(browseVideoSelection(url)?.videoId, now) else openWatch.stop()
                val due =
                    woken || url != lastUrl ||
                        now - lastRequest >= playbackPollIntervalMs(browseVideoSelection(url) != null, latest)
                if (due && polling() && isVideoSiteUrl(url) && (!pending || now - lastRequest > 500)) {
                    lastUrl = url
                    pending = true
                    val requestedUrl = webView.url
                    val ticket = gate.request()
                    val requestedAt = now
                    lastRequest = now
                    fun acceptSnapshot(rawValue: String?) {
                        if (lastRequest == requestedAt) pending = false
                        openWatch.onPageAnswer(requestedAt, android.os.SystemClock.elapsedRealtime())
                        val snapshot = parseWebPlaybackSnapshot(rawValue) ?: return
                        if (!gate.accept(ticket, requestedUrl, webView.url, snapshot.url)) return
                        latest = snapshot
                        controller.observePage(snapshot.url)
                        youtubePlayerControlsVisible.value = snapshot.controlsVisible
                        youtubeNativeDialogVisible.value = snapshot.nativeDialogVisible
                        if (fullscreenSession == null) snapshot.playerFrame?.let { youtubePlayerFrame.value = it }
                        reportNavigation(webView, snapshot.url)
                        val receivedAt = android.os.SystemClock.elapsedRealtime()
                        val accepted = clock.accept(snapshot, requestedAt, receivedAt, System.currentTimeMillis())
                        CaptionTimingDiagnostics.record {
                            "sample mediaMs=${snapshot.currentSecond?.times(1000)?.toLong()} bridgeMs=${receivedAt - requestedAt} " +
                                "sampleAgeMs=${System.currentTimeMillis() - snapshot.sampledAtEpochMs} " +
                                "captionMs=${snapshot.liveCaption?.mediaTimeMs} " +
                                "accepted=$accepted paused=${snapshot.paused} buffering=${snapshot.buffering} " +
                                "fullscreen=${fullscreenSession != null} orientation=${webView.resources.configuration.orientation}"
                        }
                    }
                    webView.evaluateJavascript(WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT) { rawValue ->
                        if (decodeScriptString(rawValue) == PLAYBACK_SNAPSHOT_REINSTALL) {
                            webView.evaluateJavascript(WEB_PLAYBACK_SNAPSHOT_SCRIPT, ::acceptSnapshot)
                        } else {
                            acceptSnapshot(rawValue)
                        }
                    }
                }
                // A play, pause or seek the app sent is read back at once, not after the slower wait.
                // Off screen with nothing to steer it only waits for that.
                val wait = if (polling()) PLAYBACK_POLL_INTERVAL_MS else OFF_SCREEN_IDLE_MS
                val dueAt = android.os.SystemClock.elapsedRealtime() + wait
                woken = withTimeoutOrNull(wait) { pollNow.receive() } != null
                openWatch.onAppBack(dueAt, android.os.SystemClock.elapsedRealtime())
            }
        } finally {
            ticker.cancel()
            gate.close()
        }
    }

    LaunchedEffect(webView, lifecycleStarted, googleSignInInProgress) {
        if (!lifecycleStarted || !googleSignInInProgress) return@LaunchedEffect
        while (isActive && googleSignInInProgress) {
            val signedIn = cookies.hasStoredYouTubeSessionCookie()
            if (!signedIn) {
                signInStartedWithCookies = false
            } else if (shouldAutoReturnAfterSignIn(signInStartedWithCookies, signedIn)) {
                val returnUrl = signInReturnUrl ?: lastKnownUrl
                googleSignInInProgress = false
                signInStartedWithCookies = false
                signInReturnUrl = null
                signInEmbedUntilYouTubeLands = true
                cookies.flush()
                webView.loadUrl(returnUrl)
                return@LaunchedEffect
            }
            delay(SIGN_IN_POLL_INTERVAL_MS)
        }
    }

    // WebView pauses a hidden page's video and resumes it once the page is shown again. Off
    // screen, tell WebView (and the full-screen view, which has its own window) it is visible.
    fun keepPageShownOffScreen() {
        if (!playsOffScreen()) return
        webView.onResume()
        webView.dispatchWindowVisibilityChanged(View.VISIBLE)
        fullscreenSession?.view?.dispatchWindowVisibilityChanged(View.VISIBLE)
    }

    DisposableEffect(controller, webView) {
        controller.bindScripts { script ->
            webView.evaluateJavascript(script, null)
            pollNow.trySend(Unit)
        }
        val token = controller.bind { second ->
            if (webView.url.orEmpty().let(::isVideoSiteUrl)) {
                // A play mode or the loop replays a line off screen: the hidden page may play again.
                if (!lifecycleStarted) keepPageShownOffScreen()
                webView.evaluateJavascript(webReplayScript(second), null)
                pollNow.trySend(Unit)
            }
        }
        onDispose { controller.unbind(token) }
    }

    val adResume = remember(webView) { OffScreenAdResume() }
    val playbackGap = remember(webView) { PlaybackGap() }

    fun refreshMediaState() {
        // Only a watch page's video is published, so other pages need no script run.
        val url = webView.url.orEmpty()
        if (!isPlayableVideoPage(url)) {
            playbackGap.leftVideoPage()
            WebVideoBridge.publish(null)
            resumeKeeper.onPlayback(null, System.currentTimeMillis())
            return
        }
        webView.evaluateJavascript(WEB_VIDEO_STATE_SCRIPT) { rawValue ->
            // A late answer from a WebView that is gone must not bring its video back.
            if (synchronized(destroyedWebViews) { webView in destroyedWebViews }) return@evaluateJavascript
            val currentVideoId = browseVideoSelection(webView.url.orEmpty())?.videoId
            val playback = parseWebVideoPlayback(rawValue)?.takeIf { it.videoId == currentVideoId }
            WebVideoBridge.publish(playback, playbackGap.shown(playback, android.os.SystemClock.elapsedRealtime()))
            resumeKeeper.onPlayback(playback, System.currentTimeMillis())?.let { positionMs ->
                webView.evaluateJavascript(webVideoCommandScript(WebVideoCommand.SeekTo(positionMs)), null)
            }
            if (playsOffScreen() && adResume.shouldPlay(playback, !lifecycleStarted, android.os.SystemClock.elapsedRealtime())) {
                keepPageShownOffScreen()
                webView.evaluateJavascript(webVideoCommandScript(WebVideoCommand.Play), null)
            }
            if (playback.isPlaying() && playsOffScreen()) startPlaybackServiceIfNeeded(context)
        }
    }

    LaunchedEffect(webView) {
        while (isActive) {
            refreshMediaState()
            delay(if (pageActive.value) MEDIA_STATE_POLL_INTERVAL_MS else OFF_SCREEN_MEDIA_STATE_POLL_MS)
        }
    }

    DisposableEffect(webView) {
        fun runCommand(command: WebVideoCommand) {
            adResume.learnerCommand(command)
            if (command == WebVideoCommand.Pause) controller.pause()
            val mayPlay = command == WebVideoCommand.Play || command == WebVideoCommand.Toggle
            if (mayPlay && !lifecycleStarted) keepPageShownOffScreen()
            if (webView.url.orEmpty().let(::isVideoSiteUrl)) {
                webView.evaluateJavascript(webVideoCommandScript(command)) { answer ->
                    webVideoAnswer(answer)?.let { done ->
                        WebVideoBridge.lastAnswer = done
                        if (command == WebVideoCommand.Toggle) {
                            adResume.learnerCommand(done.toggledTo)
                            if (done.toggledTo == WebVideoCommand.Pause) controller.pause()
                        }
                    }
                    refreshMediaState()
                }
            }
        }
        val token = WebVideoBridge.bindCommands(::runCommand)
        // Each tab pauses its own video, so no tab keeps playing out of the speaker.
        val stopEarphonesWatch = watchEarphonesUnplugged(context) { runCommand(WebVideoCommand.Pause) }
        onDispose {
            stopEarphonesWatch()
            WebVideoBridge.unbindCommands(token)
        }
    }

    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, _ ->
            lifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            onScreen.value = lifecycleStarted
            // On screen a video starts with sound, also one opened without a tap (a shared link, a
            // reopened tab), so YouTube does not start it muted behind "Tap to unmute". Off screen
            // a page that loads (a renderer restart) still needs a tap, so nothing starts out loud
            // behind another app. The rule counts when the page makes its video.
            webView.settings.mediaPlaybackRequiresUserGesture = !lifecycleStarted
            // Leaving the screen saves the video's time now, in case Android stops the app next.
            if (!lifecycleStarted) resumeKeeper.flush()
            when {
                lifecycleStarted -> webView.onResume()
                // A playing video keeps playing with the screen off. Android may hide the window
                // just after this, so say it again once that has happened.
                WebVideoBridge.playback.value.isPlaying() && playsOffScreen() -> {
                    keepPageShownOffScreen()
                    OFF_SCREEN_REPEAT_DELAYS_MS.forEach { delayMs ->
                        webView.postDelayed({ if (!lifecycleStarted) keepPageShownOffScreen() }, delayMs)
                    }
                }
                else -> { controller.pause(); webView.onPause() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        webView.settings.mediaPlaybackRequiresUserGesture = !lifecycleStarted
        if (lifecycleStarted) webView.onResume() else webView.onPause()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { webView.onPause() }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            resumeKeeper.flush()
            youtubePlayerControlsVisible.value = false
            youtubeNativeDialogVisible.value = false
            youtubeFullscreenActive.value = false
            youtubePlayerFrame.value = null
            webView.webChromeClient?.onHideCustomView()
            if (webView.url.orEmpty().let(::isYouTubeWebUrl)) {
                webView.evaluateJavascript(webLiveCaptionConfigurationScript(enabled = false), null)
            }
            webView.destroySafely()
        }
    }

    // The open menu closes first (AppNavigation's own Back).
    val menuOpen by navigationMenuOpen.collectAsStateWithLifecycle()
    BackHandler(enabled = !menuOpen) {
        if (canGoBack) webView.goBack() else (context as? Activity)?.leaveKeepingState()
    }

    Box(modifier) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
        )
        val reloadPage = {
            startPageLoad()
            rendererRecoveryUsed = false
            if (webViewUnavailable) {
                webViewUnavailable = false
                webViewGeneration += 1
            } else {
                webView.reload()
            }
        }
        val shownProblem = pageError
        // Offline: the page reloads by itself once the phone is back online (Reload still works meanwhile).
        LaunchedEffect(shownProblem) {
            if (shownProblem?.offline == true) context.internetOnline().whileOnline { reloadPage() }
        }
        val waiting = retryingOfflinePage && shownProblem == null
        if (shownProblem?.offline == true || waiting) {
            DisposableEffect(webView) {
                val previous = webView.importantForAccessibility
                webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                onDispose { webView.importantForAccessibility = previous }
            }
        }
        if (waiting) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
        shownProblem?.let { problem ->
            WebPageErrorCard(
                problem = problem,
                onReload = reloadPage,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        OpenInNewTabMenu(
            link = longPressedLink,
            onOpenInNewTab = { url -> tabActions?.openInNew?.invoke(url) },
            onOpenHere = { url -> if (isVideoSiteUrl(url)) webView.loadUrl(url) },
            onDismiss = { longPressedLink = null },
        )
    }

    FullscreenVideoRotation(fullscreen = fullscreenSession != null, webView = webView)

    fullscreenSession?.let { session ->
        Dialog(
            onDismissRequest = { webView.webChromeClient?.onHideCustomView() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            RemeasureFullscreenInsets(fullscreenView = session.view, webView = webView)
            // Fullscreen is a window of its own, so its keys never reach MainActivity: the game
            // controller did nothing here (lion737, Discussion #81, 2026-12-10).
            GameControllerInDialog()
            // Fullscreen is a window of its own, so the root's tap-elsewhere never sees a tap on the
            // video here: the word tap bar stayed open until its X (lion737, Discussion #81, 2026-12-04).
            val phraseSelection = rememberPhraseSelection()
            Box(Modifier.fillMaxSize().background(Color.Black).clearPhraseSelectionOnTapElsewhere(phraseSelection)) {
                // One call site for the video, so opening or closing the panel only resizes it.
                Row(Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { frameContext ->
                            (session.view.parent as? ViewGroup)?.removeView(session.view)
                            OffScreenPlaybackFrame(frameContext) { WebVideoBridge.playback.value.isPlaying() }.apply {
                                addView(
                                    session.view,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.weight(if (fullscreenPanel == null) 1f else fullscreenVideoFraction).fillMaxHeight(),
                    )
                    fullscreenPanel?.invoke(this)
                }
                fullscreenOverlay?.invoke(this)
            }
        }
    }
}

/**
 * Leaves the app the way Home does. Closing the activity would clear the ViewModel, so coming
 * back would reload the page and fetch and prepare the transcript again.
 */
internal fun Activity.leaveKeepingState() {
    if (!moveTaskToBack(true)) finish()
}

internal fun WebView.destroySafely() {
    val firstDestroy = synchronized(destroyedWebViews) { destroyedWebViews.add(this) }
    if (!firstDestroy) return
    runCatching { stopLoading() }
    (parent as? ViewGroup)?.removeView(this)
    runCatching { removeAllViews() }
    runCatching { destroy() }
}

@Composable
internal fun WebPageErrorCard(
    problem: PageProblem,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (problem.offline) {
        OfflinePage(problem.message, onReload, modifier)
        return
    }
    Surface(
        modifier = modifier.padding(24.dp).widthIn(max = 420.dp).testTag("page_error_card"),
        shape = MaterialTheme.shapes.large,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.player_youtube_unavailable), style = MaterialTheme.typography.titleMedium)
            Text(problem.message, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            Button(onClick = onReload, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.player_reload))
            }
        }
    }
}

/** Cover the entire native error document, including its technical text and touch targets. */
@Composable
private fun OfflinePage(
    message: String,
    onReload: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize().testTag("page_offline_card"),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Icon(
                Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(20.dp).size(36.dp),
            )
            Text(message, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Button(onClick = onReload, modifier = Modifier.widthIn(min = 144.dp)) {
                Text(stringResource(R.string.player_reload))
            }
        }
    }
}

/** Why the page could not show: [offline] when the phone had no internet, so it reloads once it is back. */
internal data class PageProblem(
    val message: String,
    val offline: Boolean = false,
)

internal enum class OfflineRetryEvent {
    START_LOAD,
    STOPPED_OR_SETTLED,
}

/**
 * Whether WebView is still replacing a failed offline document during a reload or navigation.
 *
 * `reloadPage()` clears [problem] before `onPageStarted` fires, so starting a load with no current
 * [problem] keeps an in-flight offline retry covered until the new page commits, finishes, fails,
 * or is stopped.
 */
internal fun nextRetryingOfflinePage(
    retryingOfflinePage: Boolean,
    problem: PageProblem?,
    event: OfflineRetryEvent,
): Boolean =
    when (event) {
        OfflineRetryEvent.START_LOAD -> problem?.offline ?: retryingOfflinePage
        OfflineRetryEvent.STOPPED_OR_SETTLED -> false
    }

/**
 * The text read from the picture, or the AI captions from the video's sound, stand in while the page
 * shows no captions; either replaces them when it was picked over them in the Original language list
 * (or the panel's "Start AI live captions").
 */
private fun captionOrScreenText(
    videoId: String,
    caption: LiveCaptionSample?,
): LiveCaptionSample? =
    if (ScreenTextBridge.replacesCaptions(videoId)) {
        ScreenTextBridge.liveSample(videoId)
    } else if (LiveAudioCaptionBridge.replacesCaptions(videoId)) {
        // "AI live real-time (Gemini)" picked: its lines, never the page's captions, until it is left.
        LiveAudioCaptionBridge.liveSample(videoId)
    } else {
        caption?.takeIf { it.present } ?: ScreenTextBridge.liveSample(videoId) ?: LiveAudioCaptionBridge.liveSample(videoId) ?: caption
    }
