package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.mods.InstalledMod
import com.kienhoang.dualsubreplay.mods.MOD_PAGE_BRIDGE_NAME
import com.kienhoang.dualsubreplay.mods.MOD_PAGE_HELPER_SCRIPT
import com.kienhoang.dualsubreplay.mods.ModPageEvent
import com.kienhoang.dualsubreplay.mods.ModPageRateLimit
import com.kienhoang.dualsubreplay.mods.isAllowedModPage
import com.kienhoang.dualsubreplay.mods.modPageLine
import com.kienhoang.dualsubreplay.mods.modPageOrigins
import com.kienhoang.dualsubreplay.mods.modSiteAdapterScript
import com.kienhoang.dualsubreplay.mods.parseModPageMessage
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** The mod browser's own WebView profile: its own cookies, storage and sign-ins, never the YouTube or web tabs' ones. */
internal const val MOD_PAGE_PROFILE = "dsr-mod-pages"
private const val BLOCKED_NOTE_MS = 4_000L

/** One script for the page, and the origins it may run in. */
private data class ModPageScript(
    val code: String,
    val origins: Set<String>,
)

/**
 * True when this phone's WebView can keep the mod browser apart: a separate profile, scripts limited to the allowed
 * origins, and a message object limited to them too. Without all three the mod browser never opens, so page
 * scripts can never fall back to the shared cookies.
 */
internal fun modBrowserSupported(): Boolean =
    WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

/** Signs out of every site in the mod browser by deleting its profile. False when it is open or this WebView can't. */
internal fun clearModBrowser(): Boolean =
    WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
        runCatching { ProfileStore.getInstance().deleteProfile(MOD_PAGE_PROFILE) }.getOrDefault(false)

/**
 * The mod browser (docs/specs/2026-12-20-explore-mods-beta.md, section 9): a page-script mod's allowed sites in a
 * WebView with its own profile, the mod's adapter and page script injected only into those sites' frames, and a
 * caption bar fed by the one-way `dsrMod` object. Other sites don't open here at all.
 */
@Composable
internal fun ModPageBrowser(
    mod: InstalledMod,
    modDir: File,
    onDismiss: () -> Unit,
) {
    val hosts = remember(mod) { mod.allowedHosts.filter { it in mod.manifest.hosts }.sorted() }
    var scripts by remember(mod) { mutableStateOf<List<ModPageScript>?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf(hosts.firstOrNull().orEmpty()) }
    var caption by remember { mutableStateOf("") }
    var cues by remember { mutableStateOf<List<RawCaptionCue>>(emptyList()) }
    var timeMs by remember { mutableLongStateOf(0L) }
    var blockedAt by remember { mutableLongStateOf(0L) }
    var stopped by remember { mutableStateOf(false) }
    LaunchedEffect(mod) {
        scripts =
            withContext(Dispatchers.IO) { runCatching { modPageScripts(mod, modDir, hosts) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(blockedAt) { if (blockedAt != 0L) delay(BLOCKED_NOTE_MS).also { blockedAt = 0L } }
    FullScreenPage(onDismiss, backClosesPage = !canGoBack, onBackStep = { webView?.goBack() }) { close ->
        Surface(Modifier.fillMaxSize().testTag("mod_page_browser")) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CloseIconButton(close)
                    Column(Modifier.weight(1f)) {
                        Text(
                            mod.manifest.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            host,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { webView?.goBack() }, enabled = canGoBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.web_browser_back))
                    }
                    IconButton(onClick = { webView?.reload() }) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.web_browser_reload))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val ready = scripts
                    when {
                        !modBrowserSupported() || hosts.isEmpty() ->
                            Text(stringResource(R.string.mods_browser_unsupported), Modifier.padding(24.dp))
                        stopped -> Text(stringResource(R.string.mods_widget_stopped), Modifier.padding(24.dp))
                        ready == null -> CircularProgressIndicator()
                        else ->
                            AndroidView(
                                factory = { context ->
                                    modPageWebView(
                                        context = context,
                                        hosts = hosts,
                                        scripts = ready,
                                        onEvent = { event ->
                                            when (event) {
                                                is ModPageEvent.Caption -> caption = event.text
                                                is ModPageEvent.Subtitles -> cues = event.cues
                                                is ModPageEvent.Time -> timeMs = event.ms
                                            }
                                        },
                                        onPage = { url, back ->
                                            host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty()
                                            canGoBack = back
                                            caption = ""
                                            cues = emptyList()
                                        },
                                        onBlocked = { blockedAt = System.currentTimeMillis() },
                                        onStopped = { stopped = true },
                                    ).also { webView = it }
                                },
                                onRelease = { view ->
                                    if (webView === view) webView = null
                                    view.destroy()
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                    }
                }
                ModPageCaptionBar(
                    if (blockedAt !=
                        0L
                    ) {
                        stringResource(R.string.mods_browser_blocked)
                    } else {
                        modPageLine(caption, cues, timeMs)
                    },
                )
            }
        }
    }
}

@Composable
private fun ModPageCaptionBar(line: String) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("mod_page_caption")) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (line.isBlank()) {
                Text(stringResource(R.string.mods_browser_no_caption), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(line, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The helper, then the adapter and the page script, each limited to the allowed sites it names. */
private fun modPageScripts(
    mod: InstalledMod,
    modDir: File,
    hosts: List<String>,
): List<ModPageScript> {
    val allowed = modPageOrigins(hosts)
    val list = mutableListOf(ModPageScript(MOD_PAGE_HELPER_SCRIPT, allowed))
    mod.siteAdapter?.let { adapter ->
        list += ModPageScript(modSiteAdapterScript(adapter), modPageOrigins(adapter.hosts) intersect allowed)
    }
    mod.manifest.userscript?.let { path ->
        val code = File(modDir, path).readText()
        list += ModPageScript(userscriptWrapper(code), allowed)
    }
    return list.filter { it.origins.isNotEmpty() }
}

/** The mod's own script, run once the page has its content, so an error in it stays inside it. */
private fun userscriptWrapper(code: String): String =
    "(function(){var run=function(){try{\n" + code +
        "\n}catch(_){}};if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',run);else run();})();"

/**
 * The mod browser's WebView: the separate profile set before anything else, no files, no pop-ups, no permissions,
 * no third-party cookies, main-frame navigation only to the allowed sites, and scripts plus the message object
 * registered for exactly those origins before the first page loads.
 */
@SuppressLint("SetJavaScriptEnabled")
private fun modPageWebView(
    context: Context,
    hosts: List<String>,
    scripts: List<ModPageScript>,
    onEvent: (ModPageEvent) -> Unit,
    onPage: (url: String, canGoBack: Boolean) -> Unit,
    onBlocked: () -> Unit,
    onStopped: () -> Unit,
): WebView {
    val webView = WebView(context)
    val profile = ProfileStore.getInstance().getOrCreateProfile(MOD_PAGE_PROFILE)
    WebViewCompat.setProfile(webView, MOD_PAGE_PROFILE)
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        setSupportMultipleWindows(false)
        setGeolocationEnabled(false)
    }
    profile.cookieManager.setAcceptThirdPartyCookies(webView, false)
    val origins = modPageOrigins(hosts)
    val main = Handler(Looper.getMainLooper())
    val limit = ModPageRateLimit()
    WebViewCompat.addWebMessageListener(webView, MOD_PAGE_BRIDGE_NAME, origins) { _, message, origin, _, _ ->
        if (origin.toString() !in origins || !limit.allow()) return@addWebMessageListener
        val event = runCatching { message.data?.let(::parseModPageMessage) }.getOrNull() ?: return@addWebMessageListener
        main.post { onEvent(event) }
    }
    scripts.forEach { script -> WebViewCompat.addDocumentStartJavaScript(webView, script.code, script.origins) }
    webView.webChromeClient =
        object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?,
            ) {
                callback?.invoke(origin, false, false)
            }
        }
    webView.webViewClient =
        object : WebViewClientCompat() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                if (!request.isForMainFrame || isAllowedModPage(request.url.toString(), hosts)) return false
                onBlocked()
                return true
            }

            override fun onPageStarted(
                view: WebView,
                url: String?,
                favicon: Bitmap?,
            ) {
                // A page that got here some other way, such as a form post, is stopped before it shows.
                if (url != null && !isAllowedModPage(url, hosts)) {
                    view.stopLoading()
                    onBlocked()
                    if (view.canGoBack()) view.goBack()
                    return
                }
                onPage(url.orEmpty(), view.canGoBack())
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                onStopped()
                return true
            }
        }
    webView.loadUrl("https://${hosts.first()}/")
    return webView
}
