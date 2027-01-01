package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONTokener

/** The website browser is in this build; `src/play` says false (docs/specs/2026-12-31-explore-shelves-in-play-build.md). */
internal const val WEB_BROWSER_BUILT = true

private val ALL_HTTPS_ORIGINS = setOf("*")
private val SUBTITLE_MIME_TYPES = arrayOf("text/*", "application/x-subrip", "application/octet-stream", "*/*")

private data class GeneralWebFullscreen(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback,
)

/**
 * General-purpose in-app WebView tab opened from Explore (beta) → "Browse any website".
 * Shares the app's existing [android.webkit.CookieManager], grants Widevine L3 protected media
 * permissions, runs multi-tier HTML5 video dual subtitles (track, local file, DOM, or optional
 * Live AI), and provides Bilingual Article Reader mode.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebBrowserScreen(
    initialUrl: String,
    navigationRequestId: Long,
    state: DualSubUiState,
    exploreActions: ExploreActions,
    account: Int,
    onPageChanged: (String) -> Unit,
    onPageTitle: (String, String?) -> Unit,
    settings: WebVideoSettings,
    onOpenInMainYouTube: (url: String, positionMs: Long, closeCurrentWebTab: Boolean) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cookies = remember(account) { tabCookieManager(account) }
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val currentOnPageTitle by rememberUpdatedState(onPageTitle)
    val currentOnOpenInMainYouTube by rememberUpdatedState(onOpenInMainYouTube)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var loadedUrl by remember { mutableStateOf(initialUrl) }
    var dismissedYouTubePrompt by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var fullscreenSession by remember { mutableStateOf<GeneralWebFullscreen?>(null) }

    val onMainYouTube = isMainYouTubePromptUrl(loadedUrl)
    val onScreen = remember { MutableStateFlow(true) }
    val session = rememberWebBrowserSession(account, exploreActions, state, scope) { webViewRef }
    val webView =
        remember(account, session) {
            createGeneralWebView(
                context = context,
                account = account,
                cookies = cookies,
                initialUrl = initialUrl,
                session = session,
                onNavState = { url, back, forward ->
                    canGoBack = back
                    canGoForward = forward
                    if (isWebBrowserUrl(url)) {
                        addressText = url
                        loadedUrl = url
                        currentOnPageChanged(url)
                    }
                },
                onTitle = { url, title -> currentOnPageTitle(url, title) },
                onProgress = { loadProgress = it },
                onFullscreenChange = { fullscreenSession = it },
            )
        }
    webViewRef = webView
    WebBrowserEffects(
        webView = webView,
        session = session,
        initialUrl = initialUrl,
        navigationRequestId = navigationRequestId,
        onMainYouTube = onMainYouTube,
        onResetDismissed = { dismissedYouTubePrompt = false },
        onTargetLoaded = {
            addressText = it
            loadedUrl = it
        },
    )
    WebBrowserLifecycle(webView, state, session, onScreen, fullscreenSession, canGoBack)
    WebPhraseSelection(webView, session, state.autoPronounce) { transport ->
        WebBrowserContent(
            settings = settings,
            webView = webView,
            state = state,
            session = session,
            transport = transport,
            addressText = addressText,
            onAddressChange = { addressText = it },
            onAddressSubmitted = { loadedUrl = it },
            showYouTubePrompt = onMainYouTube && !dismissedYouTubePrompt,
            onOpenInMainYouTube = {
                val target = mainYouTubeRedirectUrl(loadedUrl, session.videoPositionMs)
                if (target != null) {
                    transport.pause()
                    currentOnOpenInMainYouTube(target, session.videoPositionMs, !canGoBack)
                }
            },
            onDismissYouTubePrompt = { dismissedYouTubePrompt = true },
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            loadProgress = loadProgress,
            fullscreenSession = fullscreenSession,
            modifier = modifier,
        )
    }
}

@Composable
private fun WebBrowserEffects(
    webView: WebView,
    session: WebBrowserSession,
    initialUrl: String,
    navigationRequestId: Long,
    onMainYouTube: Boolean,
    onResetDismissed: () -> Unit,
    onTargetLoaded: (String) -> Unit,
) {
    var handledNavId by remember { mutableLongStateOf(navigationRequestId) }
    val dark = !appThemeIsLight()
    LaunchedEffect(onMainYouTube) {
        if (!onMainYouTube) onResetDismissed()
    }
    LaunchedEffect(webView, session.readerRun) {
        if (session.bilingualReadEnabled) {
            webView.evaluateJavascript(readerScript(session.readerRun, session.readerMode, session.readerScale, dark), null)
        } else {
            webView.evaluateJavascript(WEB_BILINGUAL_READER_DISABLE_SCRIPT, null)
        }
    }
    LaunchedEffect(navigationRequestId, initialUrl, webView) {
        if (navigationRequestId == handledNavId) return@LaunchedEffect
        handledNavId = navigationRequestId
        val target = initialUrl.takeIf(::isWebBrowserUrl) ?: WEB_BROWSER_HOME_URL
        onTargetLoaded(target)
        session.onPageNavigated()
        webView.loadUrl(target)
    }
}

@Composable
private fun rememberWebBrowserSession(
    account: Int,
    exploreActions: ExploreActions,
    state: DualSubUiState,
    scope: kotlinx.coroutines.CoroutineScope,
    webViewProvider: () -> WebView?,
): WebBrowserSession =
    remember(account, exploreActions) {
        lateinit var reader: WebBrowserSession
        reader =
            WebBrowserSession(
                actions = exploreActions,
                scope = scope,
                initialSource = state.sourcePreference,
                initialTarget = state.targetLanguage,
                onApplyBilingualDom = { map ->
                    val run =
                        map.keys
                            .first()
                            .substringBefore('_')
                            .toIntOrNull()
                    webViewProvider()?.evaluateJavascript(applyBilingualTranslationsScript(map)) { count ->
                        if (run != null) reader.onRendered(run, count.toIntOrNull() ?: 0)
                    }
                },
            )
        reader
    }

/**
 * The tap bar for a web page's subtitles, with the page's own video, languages and lines: the app's
 * shared one belongs to the YouTube player, so it translated with that video's languages and never
 * paused the web video.
 */
@Composable
private fun WebPhraseSelection(
    webView: WebView,
    session: WebBrowserSession,
    autoPronounce: Boolean,
    content: @Composable (StudyTransport) -> Unit,
) {
    val controller = remember(session) { PhraseSelectionController() }
    val transport =
        remember(webView, session) {
            StudyTransport(
                pause = { webView.evaluateJavascript(webStudyPauseScript(true), null) },
                play = { webView.evaluateJavascript(webStudyPauseScript(false), null) },
                isPlaying = { session.hasVideo && !session.videoPaused },
            )
        }
    val lines by remember(session) { derivedStateOf(session::trackSegments) }
    BindLocalPhraseActions(
        controller,
        transport,
        transport.isPlaying(),
        session.resolvedSourceCode(),
        session.targetLanguage,
        lines,
        autoPronounce,
        session.actions,
        rememberWordPronouncer(),
        onHoldPlayModes = {},
    )
    CompositionLocalProvider(LocalPhraseSelection provides controller) { content(transport) }
}

@Composable
private fun WebBrowserLifecycle(
    webView: WebView,
    state: DualSubUiState,
    session: WebBrowserSession,
    onScreen: MutableStateFlow<Boolean>,
    fullscreenSession: GeneralWebFullscreen?,
    canGoBack: Boolean,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(state.sourcePreference, state.targetLanguage) {
        session.updateLanguages(state.sourcePreference, state.targetLanguage)
    }
    LaunchedEffect(session) {
        LiveAudioCaptionBridge.line.collect { line ->
            if (line?.videoId == WEB_BROWSER_LIVE_VIDEO_ID) {
                session.onLiveAiLine(line.text, line.language)
            }
        }
    }
    if (LIVE_AUDIO_CAPTIONS_BUILT) LiveAudioCaptionReader(webView, onScreen = onScreen)
    DisposableEffect(lifecycleOwner, webView) {
        val observer =
            LifecycleEventObserver { _, _ ->
                val started = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                onScreen.value = started
                if (started) webView.onResume() else webView.onPause()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.setBilingualRead(false)
            session.stopLiveAi()
            ExplorePlaces.rememberPosition(webView, session.videoPositionMs)
            webView.onPause()
            webView.destroy()
        }
    }
    BackHandler(enabled = fullscreenSession != null || canGoBack) {
        if (fullscreenSession != null) {
            webView.webChromeClient?.onHideCustomView()
        } else if (webView.canGoBack()) {
            webView.goBack()
        }
    }
}

@Composable
private fun WebBrowserContent(
    settings: WebVideoSettings,
    webView: WebView,
    state: DualSubUiState,
    session: WebBrowserSession,
    transport: StudyTransport,
    addressText: String,
    onAddressChange: (String) -> Unit,
    onAddressSubmitted: (String) -> Unit,
    showYouTubePrompt: Boolean,
    onOpenInMainYouTube: () -> Unit,
    onDismissYouTubePrompt: () -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    loadProgress: Int,
    fullscreenSession: GeneralWebFullscreen?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pickSubtitleFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) session.useSubtitleFile(context, uri, displayName(context, uri))
        }
    val look = remember(session) { WebPanelLook() }
    val panel = remember(session, session.pageId) { WebPanel(look) }
    val replayLine: (SubtitleSegment) -> Unit = { line ->
        panel.study.learnerSeek(line.startMs)
        webView.evaluateJavascript(webSeekVideoScript(session.videoMsOf(line.startMs)), null)
    }
    // The video waits while the word's card is read, as YouTube's and a local video's do.
    val onWord: (WordTap) -> Unit = { tap ->
        transport.pause()
        session.onSubtitleWordTap(tap)
    }
    RememberBookmark(webView, session)
    val compact = compactToolbar(webView, session.pageId)
    val selectionArea = Modifier.clearPhraseSelectionOnTapElsewhere(rememberPhraseSelection())
    Column(modifier.fillMaxSize().then(selectionArea).testTag("web_browser_screen")) {
        WebBrowserToolbar(
            address = addressText,
            onAddressChange = onAddressChange,
            onSubmit = { input ->
                val resolved = resolveWebBrowserInput(input)
                onAddressChange(resolved)
                onAddressSubmitted(resolved)
                session.onPageNavigated()
                webView.loadUrl(resolved)
            },
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            compact = compact,
            loading = loadProgress < 100,
            onBack = { if (webView.canGoBack()) webView.goBack() },
            onForward = { if (webView.canGoForward()) webView.goForward() },
            onReloadOrStop = { if (loadProgress < 100) webView.stopLoading() else webView.reload() },
            menu = { WebToolbarMenu(session, webView, onSubtitles = { panel.tools = true }) },
        )
        AnimatedVisibility(visible = showYouTubePrompt && fullscreenSession == null) {
            WebYouTubePromptBar(
                onOpen = onOpenInMainYouTube,
                onDismiss = onDismissYouTubePrompt,
            )
        }
        ReaderStatus(session)
        if (loadProgress in 1..99) {
            LinearProgressIndicator(progress = { loadProgress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        val seek: (Long) -> Unit = { ms -> webView.evaluateJavascript(webSeekVideoScript(ms), null) }
        WebVideoArea(
            panel,
            session,
            state,
            transport,
            replayLine,
            onWord,
            seek,
            active = fullscreenSession == null,
        ) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        }
        if (fullscreenSession != null) {
            Dialog(
                onDismissRequest = { webView.webChromeClient?.onHideCustomView() },
                properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
            ) {
                Column(Modifier.fillMaxSize().background(Color.Black).then(selectionArea)) {
                    WebVideoArea(panel, session, state, transport, replayLine, onWord, seek) {
                        AndroidView(
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    val view = fullscreenSession.view
                                    (view.parent as? ViewGroup)?.removeView(view)
                                    addView(view, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
    if (panel.tools) {
        WebQuickSettings(
            panel,
            session,
            state,
            settings,
            addFile = { pickSubtitleFile.launch(SUBTITLE_MIME_TYPES) },
            openAll = {
                if (fullscreenSession != null) webView.webChromeClient?.onHideCustomView()
                settings.onOpenAll()
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createGeneralWebView(
    context: android.content.Context,
    account: Int,
    cookies: android.webkit.CookieManager,
    initialUrl: String,
    session: WebBrowserSession,
    onNavState: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    onTitle: (url: String, title: String?) -> Unit,
    onProgress: (Int) -> Unit,
    onFullscreenChange: (GeneralWebFullscreen?) -> Unit,
): WebView {
    WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    val mainHandler = Handler(Looper.getMainLooper())
    var currentFullscreen: GeneralWebFullscreen? = null
    // The page that finished loading last. WebView asks for a page's logo only then, so a logo belongs to it, not to
    // view.url or the page that started last: both can already be the next site.
    var loadedUrl: String? = null
    return WebView(context).apply {
        useTabAccount(account)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        configureGeneralWebSettings(settings)
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(WebBrowserJsBridge(mainHandler, session), WEB_BROWSER_BRIDGE_NAME)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, WEB_BROWSER_VIDEO_HOOK_SCRIPT, ALL_HTTPS_ORIGINS)
        }
        webChromeClient =
            object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }.toTypedArray()
                    if (allowed.isNotEmpty()) request.grant(allowed) else request.deny()
                }

                override fun onProgressChanged(
                    view: WebView,
                    newProgress: Int,
                ) = onProgress(newProgress)

                override fun onReceivedTitle(
                    view: WebView,
                    title: String?,
                ) = onTitle(view.url.orEmpty(), title)

                override fun onReceivedIcon(
                    view: WebView,
                    icon: Bitmap,
                ) {
                    // A logo can overtake onPageStarted and onPageFinished, so a loaded page is read from WebView itself.
                    if (view.progress == PAGE_LOADED_PROGRESS) loadedUrl = view.copyBackForwardList().currentItem?.url
                    WebTabIcons.remember(context, loadedUrl, icon)
                }

                override fun onShowCustomView(
                    view: View,
                    callback: CustomViewCallback,
                ) {
                    currentFullscreen?.callback?.onCustomViewHidden()
                    (view.parent as? ViewGroup)?.removeView(view)
                    currentFullscreen = GeneralWebFullscreen(view, callback)
                    onFullscreenChange(currentFullscreen)
                }

                override fun onHideCustomView() {
                    val active = currentFullscreen ?: return
                    currentFullscreen = null
                    onFullscreenChange(null)
                    (active.view.parent as? ViewGroup)?.removeView(active.view)
                    runCatching { active.callback.onCustomViewHidden() }
                }
            }
        webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val url = request.url.toString()
                    return !isWebBrowserUrl(url)
                }

                override fun onPageStarted(
                    view: WebView,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    // favicon is WebView's last logo, often the site before this one's, so it is never saved.
                    session.onPageNavigated()
                    onNavState(url.orEmpty(), view.canGoBack(), view.canGoForward())
                }

                /** YouTube and other one-page sites change the address without loading a page, so this is the only sign of it. */
                override fun doUpdateVisitedHistory(
                    view: WebView,
                    url: String?,
                    isReload: Boolean,
                ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    onNavState(url.orEmpty(), view.canGoBack(), view.canGoForward())
                }

                override fun onPageFinished(
                    view: WebView,
                    url: String?,
                ) {
                    loadedUrl = url
                    cookies.flush()
                    onNavState(url.orEmpty(), view.canGoBack(), view.canGoForward())
                    view.evaluateJavascript(WEB_BROWSER_VIDEO_HOOK_SCRIPT, null)
                    if (url == view.url && url != null) {
                        session.pageReady(url, view)
                    }
                }
            }
        loadUrl(initialUrl.takeIf(::isWebBrowserUrl) ?: WEB_BROWSER_HOME_URL)
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureGeneralWebSettings(settings: WebSettings) {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.safeBrowsingEnabled = true
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    settings.mediaPlaybackRequiresUserGesture = false
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.setSupportZoom(true)
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.userAgentString = webBrowserUserAgent(settings.userAgentString.orEmpty(), desktopMode = false)
}

private class WebBrowserJsBridge(
    private val mainHandler: Handler,
    private val session: WebBrowserSession,
) {
    @JavascriptInterface
    fun onVideoState(
        present: Boolean,
        positionMs: Long,
        durationMs: Long,
        paused: Boolean,
    ) {
        mainHandler.post { session.onVideoState(present, positionMs, durationMs, paused) }
    }

    @JavascriptInterface
    fun onSubtitlePayload(
        url: String,
        lang: String,
        content: String,
    ) {
        if (url.isBlank() && content.isBlank()) return
        mainHandler.post { session.onSubtitlePayload(lang, content, url) }
    }

    @JavascriptInterface
    fun onTextTrackCues(
        lang: String,
        cuesJson: String,
        track: String,
    ) {
        mainHandler.post { session.onTextTrackCues(lang, cuesJson, track) }
    }

    @JavascriptInterface
    fun onActiveCue(
        startMs: Long,
        endMs: Long,
        text: String,
        lang: String,
    ) {
        if (endMs < startMs) return
        mainHandler.post { session.onActiveCue(text, lang, startMs, endMs) }
    }

    @JavascriptInterface
    fun onDomCaption(text: String) {
        mainHandler.post { session.onDomCaption(text) }
    }

    @JavascriptInterface
    fun onBilingualBlocks(
        run: Int,
        lang: String,
        blocksJson: String,
    ) {
        mainHandler.post { session.onBilingualBlocks(run, lang, blocksJson) }
    }

    @JavascriptInterface
    fun onArticleWordTap(
        word: String,
        sentence: String,
        lang: String,
    ) {
        mainHandler.post { session.onArticleWordTap(word, sentence, lang) }
    }
}

@Composable
internal fun WebBrowserToolbar(
    address: String,
    onAddressChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    compact: Boolean,
    loading: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    menu: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(36.dp).testTag("web_browser_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.web_browser_back), Modifier.size(20.dp))
            }
            AnimatedVisibility(visible = !compact) {
                Row {
                    IconButton(
                        onClick = onForward,
                        enabled = canGoForward,
                        modifier = Modifier.size(36.dp).testTag("web_browser_forward"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.web_browser_forward), Modifier.size(20.dp))
                    }
                    IconButton(onClick = onReloadOrStop, modifier = Modifier.size(36.dp).testTag("web_browser_reload")) {
                        Icon(
                            if (loading) Icons.Default.Close else Icons.Default.Refresh,
                            stringResource(R.string.web_browser_reload),
                            Modifier.size(20.dp),
                        )
                    }
                }
            }
            Surface(
                modifier = Modifier.weight(1f).height(36.dp).padding(horizontal = 4.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    BasicTextField(
                        value =
                            if (editing) {
                                address
                            } else {
                                address.substringBefore("://").let { scheme ->
                                    android.net.Uri.parse(address).host?.let {
                                        if (scheme ==
                                            "http"
                                        ) {
                                            "http://$it"
                                        } else {
                                            it
                                        }
                                    }
                                        ?: address
                                }
                            },
                        onValueChange = onAddressChange,
                        singleLine = true,
                        textStyle =
                            TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions =
                            KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    onSubmit(address)
                                },
                            ),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { editing = it.isFocused }.testTag("web_browser_address_bar"),
                        decorationBox = { inner ->
                            if (address.isEmpty()) {
                                Text(
                                    stringResource(R.string.web_browser_address_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        },
                    )
                }
            }
            menu()
        }
    }
}

private const val PAGE_LOADED_PROGRESS = 100
private const val WEB_LANG_SOURCE = "source"
private const val WEB_LANG_TARGET = "target"

/** The three-dot menu, with the Translate page popup opening from the same corner. */
@Composable
private fun WebToolbarMenu(
    session: WebBrowserSession,
    webView: WebView,
    onSubtitles: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pickingLanguage by remember { mutableStateOf<String?>(null) }
    Box {
        WebPageMenu(
            session = session,
            bookmarked = { ExplorePlaces.saved(webView.context, webView.url.orEmpty()) },
            onSubtitles = onSubtitles,
            onTranslate = { menuOpen = true },
            onBookmark = { ExplorePlaces.toggle(webView, session.videoPositionMs) },
        )
        WebTranslatePopup(
            expanded = menuOpen,
            sourceLanguage = session.readerSource,
            targetLanguage = session.readerTarget,
            bilingualEnabled = session.bilingualReadEnabled,
            options = { ReaderOptions(session, webView) { menuOpen = false } },
            onPickSource = {
                menuOpen = false
                pickingLanguage = WEB_LANG_SOURCE
            },
            onPickTarget = {
                menuOpen = false
                pickingLanguage = WEB_LANG_TARGET
            },
            onSetBilingual = { enabled ->
                session.setBilingualRead(enabled)
                if (!enabled) session.autoHost = null
                menuOpen = false
            },
            onDismiss = { menuOpen = false },
        )
    }
    pickingLanguage?.let { which ->
        WebTranslateLanguageDialog(
            pickingSource = which == WEB_LANG_SOURCE,
            selectedCode = if (which == WEB_LANG_SOURCE) session.readerSource else session.readerTarget,
            onSelect = { code ->
                if (which == WEB_LANG_SOURCE) session.chooseSourceLanguage(code) else session.chooseTargetLanguage(code)
                pickingLanguage = null
                if (session.bilingualReadEnabled) {
                    session.setBilingualRead(true)
                } else {
                    menuOpen = true
                }
            },
            onDismiss = { pickingLanguage = null },
        )
    }
}

@Composable
private fun WebTranslatePopup(
    expanded: Boolean,
    sourceLanguage: String,
    targetLanguage: String,
    bilingualEnabled: Boolean,
    options: @Composable () -> Unit,
    onPickSource: () -> Unit,
    onPickTarget: () -> Unit,
    onSetBilingual: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = currentInterfaceLocale()
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 248.dp).testTag("web_browser_translate_popup"),
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.practice_translate),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp).testTag("web_browser_translate_close"),
                ) {
                    Icon(Icons.Default.Close, stringResource(R.string.dialog_close), modifier = Modifier.size(18.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onPickSource,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).height(34.dp).testTag("web_browser_translate_source"),
                ) {
                    Text(
                        languageDisplayName(sourceLanguage, locale),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                OutlinedButton(
                    onClick = onPickTarget,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).height(34.dp).testTag("web_browser_translate_target"),
                ) {
                    Text(
                        languageDisplayName(targetLanguage, locale),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            options()
            if (bilingualEnabled) {
                OutlinedButton(
                    onClick = { onSetBilingual(false) },
                    modifier = Modifier.fillMaxWidth().height(36.dp).testTag("web_browser_translate_off"),
                ) { Text(stringResource(R.string.ai_action_off)) }
            } else {
                Button(
                    onClick = { onSetBilingual(true) },
                    modifier = Modifier.fillMaxWidth().height(36.dp).testTag("web_browser_translate_on"),
                ) { Text(stringResource(R.string.practice_translate)) }
            }
        }
    }
}

@Composable
private fun WebTranslateLanguageDialog(
    pickingSource: Boolean,
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember(pickingSource) { mutableStateOf("") }
    val choices = remember(pickingSource) { TranslationLanguages.choices().map { LanguageChoice(it.code, it.name) } }
    val title = stringResource(if (pickingSource) R.string.explore_spoken_unknown else R.string.settings_translate_to)
    LanguagePickerDialog(
        title = title,
        choices = choices,
        selectedCode = selectedCode,
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onChoice = { onSelect(it.code) },
        onDismiss = onDismiss,
        testTagPrefix = if (pickingSource) "web_lang_source" else "web_lang_target",
    )
}

@Composable
private fun WebVideoSubtitleOverlay(
    line: SubtitleSegment,
    state: DualSubUiState,
    session: WebBrowserSession,
    onReplay: () -> Unit,
    onWordClick: (WordTap) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("web_browser_subtitle_overlay"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        CompactSubtitleCard(
            segment = line,
            active = true,
            fontScale = state.fontScale,
            onReplay = onReplay,
            wordLearningEnabled = state.wordLearningEnabled,
            wordLearningTarget = state.wordLearningTarget,
            tapToLearnEnabled = state.tapToLearnEnabled,
            resolvedSourceLanguage = session.resolvedSourceCode(),
            targetLanguage = session.targetLanguage,
            showOriginal = state.originalVisibility.visible(session.videoPaused),
            showTranslation = state.translatedVisibility.visible(session.videoPaused),
            onPanelTap = onSettings,
            focusModifier = Modifier.testTag("web_video_panel"),
            originalColor = subtitleColor(state.originalColorKey, appThemeIsLight()),
            translatedColor = subtitleColor(state.translatedColorKey, appThemeIsLight()),
            highlightColor = subtitleColor(state.highlightColorKey, appThemeIsLight()),
            onWordClick = onWordClick,
            translationPosition = state.translationPosition,
        )
    }
}

@Composable
private fun WebVideoControlBar(
    tier: WebSubtitleTier,
    subtitleOffsetMs: Long,
    fileProblem: Int?,
    liveAiEnabled: Boolean,
    onAddSubtitleFile: () -> Unit,
    onRemoveFileSubtitles: () -> Unit,
    onShiftOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onToggleLiveAi: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("web_browser_video_bar")) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Subtitles, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(tier.label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                FilterChip(
                    selected = tier == WebSubtitleTier.FILE,
                    onClick = if (tier == WebSubtitleTier.FILE) onRemoveFileSubtitles else onAddSubtitleFile,
                    label = {
                        Text(
                            stringResource(
                                if (tier == WebSubtitleTier.FILE) {
                                    R.string.explore_remove_subtitles
                                } else {
                                    R.string.web_browser_add_subtitles
                                },
                            ),
                        )
                    },
                    modifier = Modifier.testTag("web_browser_file_subtitles"),
                )
                if (LIVE_AUDIO_CAPTIONS_BUILT && (tier == WebSubtitleTier.NONE || liveAiEnabled)) {
                    FilterChip(
                        selected = liveAiEnabled,
                        onClick = onToggleLiveAi,
                        label = { Text(stringResource(R.string.web_browser_live_ai_subs)) },
                        leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("web_browser_live_ai_toggle"),
                    )
                }
            }
            if (tier == WebSubtitleTier.FILE || tier == WebSubtitleTier.TRACK) {
                SubtitleSyncRow(
                    offsetMs = subtitleOffsetMs,
                    onShift = onShiftOffset,
                    onReset = onResetOffset,
                    testTagPrefix = "web_browser_sync",
                )
            }
            fileProblem?.let { problemRes ->
                Text(
                    stringResource(problemRes),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Compact `-0.5s` / offset / `+0.5s` row shared by web and local video subtitle tools. */
@Composable
internal fun SubtitleSyncRow(
    offsetMs: Long,
    onShift: (Long) -> Unit,
    onReset: () -> Unit,
    testTagPrefix: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
            onClick = { onShift(-SUBTITLE_SYNC_STEP_MS) },
            modifier = Modifier.testTag("${testTagPrefix}_earlier"),
        ) { Text(stringResource(R.string.explore_sync_earlier)) }
        TextButton(
            onClick = onReset,
            enabled = offsetMs != 0L,
            modifier = Modifier.testTag("${testTagPrefix}_reset"),
        ) { Text(stringResource(R.string.explore_sync_reset, formatSubtitleOffset(offsetMs))) }
        TextButton(
            onClick = { onShift(SUBTITLE_SYNC_STEP_MS) },
            modifier = Modifier.testTag("${testTagPrefix}_later"),
        ) { Text(stringResource(R.string.explore_sync_later)) }
    }
}

@Composable
private fun ReaderOptions(
    session: WebBrowserSession,
    view: WebView,
    dismiss: () -> Unit,
) {
    val url = view.url.orEmpty()
    val host =
        android.net.Uri
            .parse(url)
            .takeIf { it.scheme == "https" }
            ?.host
    if (session.readerStatus != 0) Text(stringResource(session.readerStatus), style = MaterialTheme.typography.bodySmall)
    listOf(R.string.web_browser_bilingual_read, R.string.reader_only, R.string.reader_clean).forEachIndexed { index, label ->
        TextButton(onClick = {
            session.readerMode = index
            session.setBilingualRead(true)
            dismiss()
        }) {
            if (index == session.readerMode) Icon(Icons.Default.Check, null)
            Text(stringResource(label))
        }
    }
    if (session.readerMode == 2) {
        androidx.compose.material3.Slider(
            value = session.readerScale.toFloat(),
            onValueChange = { session.readerScale = it.toInt() },
            valueRange = 85f..160f,
            onValueChangeFinished = { if (session.bilingualReadEnabled) session.setBilingualRead(true) },
        )
    }
    if (host != null) {
        FilterChip(selected = session.autoHost == host, onClick = {
            session.autoHost = if (session.autoHost == host) null else host
            if (session.autoHost != null) session.setBilingualRead(true)
        }, label = { Text(stringResource(R.string.reader_auto, host)) })
    }
    TextButton(onClick = {
        view.evaluateJavascript("window.getSelection().toString().trim().slice(0,400)") { result ->
            val phrase = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull().orEmpty()
            if (phrase.isNotBlank()) {
                session.onArticleWordTap(phrase, phrase, "")
            } else {
                android.widget.Toast
                    .makeText(view.context, R.string.reader_select, android.widget.Toast.LENGTH_SHORT)
                    .show()
            }
        }
        dismiss()
    }) { Text(stringResource(R.string.reader_selection)) }
}

internal enum class WebLayout(
    val label: Int,
) {
    FLOATING(R.string.explore_float),
    DOCKED(R.string.explore_dock),
    LIST(R.string.explore_list),
}

/** Where the subtitles sit, kept while the tab goes from page to page. */
internal class WebPanelLook {
    var layout by mutableStateOf(WebLayout.FLOATING)

    /** The list's part of the height under the browser bar. */
    var listShare by mutableFloatStateOf(0.5f)
}

internal class WebPanel(
    look: WebPanelLook = WebPanelLook(),
) {
    var layout by look::layout
    var listShare by look::listShare
    var tools by mutableStateOf(false)
    var drag by mutableFloatStateOf(0f)
    val study = ExploreStudy()
}

@Composable
internal fun WebQuickSettings(
    panel: WebPanel,
    session: WebBrowserSession,
    state: DualSubUiState,
    settings: WebVideoSettings,
    addFile: () -> Unit,
    openAll: () -> Unit = settings.onOpenAll,
) {
    QuickLanguageSettingsDialog(
        webVideo = true,
        sourcePreference = state.sourcePreference,
        targetLanguage = state.targetLanguage,
        recentTargetLanguages = state.recentTargetLanguages,
        availableSourceLanguages = emptyList(),
        onSourceChange = settings.source,
        onTargetChange = settings.target,
        originalVisibility = state.originalVisibility,
        translatedVisibility = state.translatedVisibility,
        onCaptionVisibilityChange = settings.visibility,
        webControls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WebLayout.entries.forEach { layout ->
                    FilterChip(
                        selected = panel.layout == layout,
                        onClick = {
                            panel.layout = layout
                            panel.tools = false
                        },
                        modifier = Modifier.testTag("web_layout_" + layout.name),
                        label = { Text(stringResource(layout.label)) },
                    )
                }
            }
            WebVideoControlBar(
                tier = session.tier,
                subtitleOffsetMs = session.subtitleOffsetMs,
                fileProblem = session.fileProblem,
                liveAiEnabled = session.liveAiEnabled,
                onAddSubtitleFile = addFile,
                onRemoveFileSubtitles = session::clearFileSubtitles,
                onShiftOffset = session::shiftSubtitleOffset,
                onResetOffset = session::resetSubtitleOffset,
                onToggleLiveAi = session::toggleLiveAi,
            )
            if (session.translationFailed) RetrySubtitles(session::retrySubtitles)
        },
        onOpenAllSettings = {
            panel.tools = false
            openAll()
        },
        onDismiss = { panel.tools = false },
    )
}

@Composable
internal fun ColumnScope.WebVideoArea(
    panel: WebPanel,
    session: WebBrowserSession,
    state: DualSubUiState,
    transport: StudyTransport,
    replay: (SubtitleSegment) -> Unit,
    onWord: (WordTap) -> Unit,
    onSeek: (Long) -> Unit,
    active: Boolean = true,
    player: @Composable () -> Unit,
) {
    val original = state.originalVisibility.visible(session.videoPaused)
    val translation = state.translatedVisibility.visible(session.videoPaused)
    val line = if (original || translation) session.currentOverlaySegment() else null
    val list = panel.layout == WebLayout.LIST && active && session.hasVideo && (original || translation)
    var areaHeight by remember { mutableIntStateOf(0) }
    var panelHeight by remember { mutableIntStateOf(0) }
    val travel = (areaHeight - panelHeight).coerceAtLeast(0).toFloat()
    val open = { panel.tools = true }
    Box(Modifier.weight(if (list) 1f - panel.listShare else 1f).fillMaxWidth().onSizeChanged { areaHeight = it.height }) {
        player()
        if (!active) return@Box
        if (line != null && panel.layout == WebLayout.FLOATING) {
            WebVideoSubtitleOverlay(
                line,
                state,
                session,
                { replay(line) },
                onWord,
                open,
                Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { panelHeight = it.height }
                    .offset { IntOffset(0, panel.drag.coerceIn(-travel, 0f).toInt()) }
                    .pointerInput(panel, travel) {
                        detectVerticalDragGestures { change, dy ->
                            change.consume()
                            panel.drag = (panel.drag + dy).coerceIn(-travel, 0f)
                        }
                    }.padding(12.dp),
            )
        }
    }
    if (!active || !session.hasVideo) return
    if (line != null && panel.layout == WebLayout.DOCKED) {
        WebVideoSubtitleOverlay(line, state, session, { replay(line) }, onWord, open, Modifier.heightIn(max = 180.dp))
    }
    if (list) {
        // A Surface, so the list's icons take the theme's color too.
        Surface(Modifier.weight(panel.listShare).fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
            Column { WebLineList(panel, session, state, onSeek, transport, onWord, areaHeight) }
        }
    }
}

@Composable
internal fun WebYouTubePromptBar(
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().testTag("web_youtube_prompt_bar"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.OndemandVideo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.web_browser_use_main_youtube),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpen, modifier = Modifier.testTag("web_youtube_prompt_open")) {
                Text(stringResource(R.string.web_browser_open_in_youtube))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("web_youtube_prompt_dismiss")) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.web_browser_dismiss_youtube_prompt),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderStatus(session: WebBrowserSession) {
    if (session.readerStatus != 0 && session.readerStatus != R.string.reader_done) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(session.readerStatus), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (session.readerStatus != R.string.player_translating) {
                TextButton(onClick = { session.setBilingualRead(true) }) { Text(stringResource(R.string.language_downloads_retry)) }
            }
        }
    }
}

@Composable
private fun compactToolbar(
    webView: WebView,
    id: Int,
): Boolean {
    var compact by remember(id) { mutableStateOf(false) }
    DisposableEffect(webView, id) {
        webView.setOnScrollChangeListener { _, _, y, _, previous ->
            if (y < 30 || y < previous - 10) {
                compact = false
            } else if (y > previous + 15) {
                compact = true
            }
        }
        onDispose { webView.setOnScrollChangeListener(null) }
    }

    return compact
}

/** Restore saved, paused video positions without starting playback. */
@Composable
private fun RememberBookmark(
    view: WebView,
    session: WebBrowserSession,
) {
    val available = session.hasVideo && session.videoDurationMs > 0
    LaunchedEffect(view, session.pageId, available) {
        if (available) {
            val ms = ExplorePlaces.videoPosition(view)
            if (ms > 0) view.evaluateJavascript("window.__dsrResumePoint?.($ms)", null)
        }
        while (true) {
            kotlinx.coroutines.delay(5000)
            ExplorePlaces.rememberPosition(view, session.videoPositionMs)
        }
    }
}
