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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cookies = remember(account) { tabCookieManager(account) }
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val currentOnPageTitle by rememberUpdatedState(onPageTitle)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var fullscreenSession by remember { mutableStateOf<GeneralWebFullscreen?>(null) }
    var handledNavId by remember { mutableLongStateOf(navigationRequestId) }

    val onScreen = remember { MutableStateFlow(true) }
    val session =
        remember(exploreActions) {
            WebBrowserSession(
                actions = exploreActions,
                scope = scope,
                initialSource = state.sourcePreference,
                initialTarget = state.targetLanguage,
                onApplyBilingualDom = { map ->
                    webViewRef?.post { webViewRef?.evaluateJavascript(applyBilingualTranslationsScript(map), null) }
                },
            )
        }

    val webView =
        remember(account) {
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
                        currentOnPageChanged(url)
                    }
                },
                onTitle = { url, title -> currentOnPageTitle(url, title) },
                onProgress = { loadProgress = it },
                onFullscreenChange = { fullscreenSession = it },
            )
        }
    webViewRef = webView

    LaunchedEffect(navigationRequestId, initialUrl, webView) {
        if (navigationRequestId == handledNavId) return@LaunchedEffect
        handledNavId = navigationRequestId
        val target = initialUrl.takeIf(::isWebBrowserUrl) ?: WEB_BROWSER_HOME_URL
        addressText = target
        session.onPageNavigated()
        webView.loadUrl(target)
    }

    WebBrowserLifecycle(
        webView = webView,
        state = state,
        session = session,
        onScreen = onScreen,
        fullscreenSession = fullscreenSession,
        canGoBack = canGoBack,
    )

    WebBrowserContent(
        webView = webView,
        state = state,
        session = session,
        addressText = addressText,
        onAddressChange = { addressText = it },
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        loadProgress = loadProgress,
        fullscreenSession = fullscreenSession,
        modifier = modifier,
    )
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
            session.stopLiveAi()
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
    webView: WebView,
    state: DualSubUiState,
    session: WebBrowserSession,
    addressText: String,
    onAddressChange: (String) -> Unit,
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
    val replayLine: (SubtitleSegment) -> Unit = { line ->
        val seekTarget = (line.startMs - session.subtitleOffsetMs).coerceAtLeast(0L)
        webView.evaluateJavascript(webSeekVideoScript(seekTarget), null)
    }
    val overlaySegment = session.currentOverlaySegment()

    Column(modifier.fillMaxSize().testTag("web_browser_screen")) {
        WebBrowserToolbar(
            address = addressText,
            onAddressChange = onAddressChange,
            onSubmit = { input ->
                val resolved = resolveWebBrowserInput(input)
                onAddressChange(resolved)
                session.onPageNavigated()
                webView.loadUrl(resolved)
            },
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            loading = loadProgress < 100,
            onBack = { if (webView.canGoBack()) webView.goBack() },
            onForward = { if (webView.canGoForward()) webView.goForward() },
            onReloadOrStop = { if (loadProgress < 100) webView.stopLoading() else webView.reload() },
            translateAction = { WebTranslateAction(session = session, webView = webView) },
        )
        if (loadProgress in 1..99) {
            LinearProgressIndicator(progress = { loadProgress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            WebVideoSubtitleOverlay(
                segment = overlaySegment,
                state = state,
                sourceLanguage = session.resolvedSourceCode(),
                targetLanguage = session.targetLanguage,
                onReplay = { overlaySegment?.let(replayLine) },
                onWordClick = session::onSubtitleWordTap,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
        if (session.hasVideo) {
            WebVideoControlBar(
                tier = session.tier,
                subtitleOffsetMs = session.subtitleOffsetMs,
                fileProblem = session.fileProblem,
                liveAiEnabled = session.liveAiEnabled,
                onAddSubtitleFile = { pickSubtitleFile.launch(SUBTITLE_MIME_TYPES) },
                onRemoveFileSubtitles = session::clearFileSubtitles,
                onShiftOffset = session::shiftSubtitleOffset,
                onResetOffset = session::resetSubtitleOffset,
                onToggleLiveAi = session::toggleLiveAi,
            )
        }
    }

    fullscreenSession?.let { activeFullscreen ->
        WebBrowserFullscreenDialog(
            sessionView = activeFullscreen.view,
            overlaySegment = overlaySegment,
            state = state,
            sourceLanguage = session.resolvedSourceCode(),
            targetLanguage = session.targetLanguage,
            onReplay = { overlaySegment?.let(replayLine) },
            onWordClick = session::onSubtitleWordTap,
            onDismiss = { webView.webChromeClient?.onHideCustomView() },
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
                    session.onPageNavigated()
                    onNavState(url.orEmpty(), view.canGoBack(), view.canGoForward())
                }

                override fun onPageFinished(
                    view: WebView,
                    url: String?,
                ) {
                    cookies.flush()
                    onNavState(url.orEmpty(), view.canGoBack(), view.canGoForward())
                    view.evaluateJavascript(WEB_BROWSER_VIDEO_HOOK_SCRIPT, null)
                    if (session.bilingualReadEnabled) {
                        view.evaluateJavascript(WEB_BILINGUAL_READER_ENABLE_SCRIPT, null)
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
        mainHandler.post { session.onSubtitlePayload(lang, content) }
    }

    @JavascriptInterface
    fun onTextTrackCues(
        lang: String,
        cuesJson: String,
    ) {
        mainHandler.post { session.onTextTrackCues(lang, cuesJson) }
    }

    @JavascriptInterface
    fun onActiveCue(
        startMs: Long,
        endMs: Long,
        text: String,
        lang: String,
    ) {
        if (endMs < startMs) return
        mainHandler.post { session.onActiveCue(text, lang) }
    }

    @JavascriptInterface
    fun onDomCaption(text: String) {
        mainHandler.post { session.onDomCaption(text) }
    }

    @JavascriptInterface
    fun onBilingualBlocks(
        lang: String,
        blocksJson: String,
    ) {
        mainHandler.post { session.onBilingualBlocks(lang, blocksJson) }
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
private fun WebBrowserToolbar(
    address: String,
    onAddressChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    loading: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    translateAction: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(36.dp).testTag("web_browser_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.web_browser_back), Modifier.size(20.dp))
            }
            IconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.size(36.dp).testTag("web_browser_forward")) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.web_browser_forward), Modifier.size(20.dp))
            }
            IconButton(onClick = onReloadOrStop, modifier = Modifier.size(36.dp).testTag("web_browser_reload")) {
                Icon(
                    if (loading) Icons.Default.Close else Icons.Default.Refresh,
                    stringResource(R.string.web_browser_reload),
                    Modifier.size(20.dp),
                )
            }
            Surface(
                modifier = Modifier.weight(1f).height(36.dp).padding(horizontal = 4.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    BasicTextField(
                        value = address,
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
                        modifier = Modifier.fillMaxWidth().testTag("web_browser_address_bar"),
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
            translateAction()
        }
    }
}

private const val WEB_LANG_SOURCE = "source"
private const val WEB_LANG_TARGET = "target"

@Composable
private fun WebTranslateAction(
    session: WebBrowserSession,
    webView: WebView,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pickingLanguage by remember { mutableStateOf<String?>(null) }
    Box {
        IconButton(
            onClick = { menuOpen = !menuOpen },
            modifier = Modifier.size(36.dp).testTag("web_browser_bilingual_toggle"),
        ) {
            Icon(
                Icons.Default.Translate,
                stringResource(R.string.web_browser_bilingual_read),
                tint =
                    if (session.bilingualReadEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(20.dp),
            )
        }
        WebTranslatePopup(
            expanded = menuOpen,
            sourceLanguage = session.resolvedSourceCode(),
            targetLanguage = session.targetLanguage,
            bilingualEnabled = session.bilingualReadEnabled,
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
                val script = if (enabled) WEB_BILINGUAL_READER_ENABLE_SCRIPT else WEB_BILINGUAL_READER_DISABLE_SCRIPT
                webView.evaluateJavascript(script, null)
                menuOpen = false
            },
            onDismiss = { menuOpen = false },
        )
    }
    pickingLanguage?.let { which ->
        WebTranslateLanguageDialog(
            pickingSource = which == WEB_LANG_SOURCE,
            selectedCode = if (which == WEB_LANG_SOURCE) session.resolvedSourceCode() else session.targetLanguage,
            onSelect = { code ->
                if (which == WEB_LANG_SOURCE) session.chooseSourceLanguage(code) else session.chooseTargetLanguage(code)
                pickingLanguage = null
                if (session.bilingualReadEnabled) {
                    webView.evaluateJavascript(WEB_BILINGUAL_READER_DISABLE_SCRIPT, null)
                    webView.evaluateJavascript(WEB_BILINGUAL_READER_ENABLE_SCRIPT, null)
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
    segment: SubtitleSegment?,
    state: DualSubUiState,
    sourceLanguage: String,
    targetLanguage: String,
    onReplay: () -> Unit,
    onWordClick: (WordTap) -> Unit,
    modifier: Modifier = Modifier,
) {
    val line = segment ?: return
    Surface(
        modifier = modifier.fillMaxWidth().testTag("web_browser_subtitle_overlay"),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.78f),
    ) {
        CompactSubtitleCard(
            segment = line,
            active = true,
            fontScale = state.fontScale,
            onReplay = onReplay,
            wordLearningEnabled = state.wordLearningEnabled,
            wordLearningTarget = state.wordLearningTarget,
            tapToLearnEnabled = state.tapToLearnEnabled,
            resolvedSourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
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
    val statusText =
        when (tier) {
            WebSubtitleTier.TRACK -> stringResource(R.string.web_browser_subs_track)
            WebSubtitleTier.FILE -> stringResource(R.string.web_browser_subs_file)
            WebSubtitleTier.DOM -> stringResource(R.string.web_browser_subs_dom)
            WebSubtitleTier.LIVE_AI -> stringResource(R.string.web_browser_subs_live_ai)
            WebSubtitleTier.NONE -> stringResource(R.string.web_browser_subs_none)
        }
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
                    Text(statusText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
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
private fun WebBrowserFullscreenDialog(
    sessionView: View,
    overlaySegment: SubtitleSegment?,
    state: DualSubUiState,
    sourceLanguage: String,
    targetLanguage: String,
    onReplay: () -> Unit,
    onWordClick: (WordTap) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        (sessionView.parent as? ViewGroup)?.removeView(sessionView)
                        addView(sessionView, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            WebVideoSubtitleOverlay(
                segment = overlaySegment,
                state = state,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                onReplay = onReplay,
                onWordClick = onWordClick,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
    }
}
