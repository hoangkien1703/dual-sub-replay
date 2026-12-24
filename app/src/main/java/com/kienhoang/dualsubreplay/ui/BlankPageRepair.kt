package com.kienhoang.dualsubreplay.ui

import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val CHECK_INTERVAL_MS = 1_000L

/** A loaded page that is still empty after this long on screen will not fill itself in. */
private const val EMPTY_AFTER_LOAD_MS = 4_000L

/**
 * A page still loading gets much longer: on a slow connection its scripts are on their way (25 s at
 * 400 kbit/s on the live page, 2026-12-24), and loading it again would start that wait over.
 */
private const val EMPTY_WHILE_LOADING_MS = 60_000L

/** A page that never says it is ready (an error page, no YouTube page) is not watched for ever. */
private const val WATCHED_MS = 60_000L

/**
 * Looks at whether YouTube filled its page in. m.youtube.com sends an empty shell (a `ghost-header`
 * where its top bar goes) that its own script replaces on the first drawn frame; the player starts
 * without waiting, so a page that got no frame plays its video with nothing around it (seen on the live
 * page 2026-12-24, docs/specs/2026-12-24-blank-youtube-page.md). `frames` counts from the first look.
 */
internal val WEB_PAGE_SHELL_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
      const state = window.__dualSubPageShell || (window.__dualSubPageShell = { frames: 0, waiting: false });
      if (!state.waiting) {
        state.waiting = true;
        window.requestAnimationFrame(function() { state.waiting = false; state.frames += 1; });
      }
      return {
        empty: !!document.querySelector('ytm-header .ghost-header') &&
          !document.querySelector('ytm-mobile-topbar-renderer'),
        loaded: document.readyState === 'complete',
        frames: state.frames
      };
    })();
    """.trimIndent()

internal data class PageShell(
    val empty: Boolean,
    val loaded: Boolean,
    val frames: Int,
)

internal fun parsePageShell(raw: String?): PageShell? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val json = JSONObject(raw)
        PageShell(json.getBoolean("empty"), json.getBoolean("loaded"), json.getInt("frames"))
    }.getOrNull()
}

internal enum class BlankPageStep { LOOK_AGAIN, RELOAD, DONE }

/**
 * Decides when an empty YouTube page is loaded again, and notes it in the problem log (never which
 * page). One reload that does not help ends it until a page fills in again, so the app never reloads
 * in circles, not even if YouTube changes its page. Main thread only.
 */
internal class BlankPageWatch(
    private val report: (String) -> Unit = { ProblemLog.record(ProblemArea.BLANK_PAGE, it) },
) {
    private var openedAt = 0L
    private var emptySince: Long? = null
    private var loadedSince: Long? = null
    private var reloaded = false
    private var gaveUp = false

    fun onPageStarted(now: Long) {
        openedAt = now
        restartWait()
    }

    /** The page was off screen or behind the full-screen video: its time there does not count. */
    fun restartWait() {
        emptySince = null
        loadedSince = null
    }

    fun onLook(
        page: PageShell?,
        now: Long,
        viewShown: Boolean,
    ): BlankPageStep {
        if (page == null || (!page.empty && !page.loaded)) {
            return if (now - openedAt > WATCHED_MS) BlankPageStep.DONE else BlankPageStep.LOOK_AGAIN
        }
        if (!page.empty) {
            if (reloaded) report("page filled in after the reload")
            reloaded = false
            gaveUp = false
            return BlankPageStep.DONE
        }
        if (gaveUp) return BlankPageStep.DONE
        val since = emptySince ?: now.also { emptySince = it }
        val loaded = if (page.loaded) loadedSince ?: now.also { loadedSince = it } else null
        val stuck = (loaded != null && now - loaded >= EMPTY_AFTER_LOAD_MS) || now - since >= EMPTY_WHILE_LOADING_MS
        if (!stuck) return BlankPageStep.LOOK_AGAIN
        val facts =
            "frames ${page.frames}, loaded ${yesNo(page.loaded)}, view shown ${yesNo(viewShown)}, " +
                "${(now - openedAt + 500) / 1_000} s after opening"
        if (reloaded) {
            report("still empty after a reload; $facts")
            reloaded = false
            gaveUp = true
            return BlankPageStep.DONE
        }
        report("empty page reloaded; $facts")
        reloaded = true
        return BlankPageStep.RELOAD
    }

    private fun yesNo(value: Boolean): String = if (value) "yes" else "no"
}

/**
 * Loads the YouTube page once more when only its video shows (owner report 2026-12-24). Looks once a
 * second after each load ([loads] counts them), only on screen, and stops as soon as the page is filled in.
 */
@Composable
internal fun BlankPageRepair(
    webView: WebView,
    loads: Int,
    onScreen: StateFlow<Boolean>,
    videoFullscreen: Boolean,
    onReload: () -> Unit,
) {
    val watch = remember { BlankPageWatch() }
    val fullscreen by rememberUpdatedState(videoFullscreen)
    val reload by rememberUpdatedState(onReload)
    LaunchedEffect(webView, loads) {
        watch.onPageStarted(SystemClock.elapsedRealtime())
        onScreen.whileOn {
            watch.restartWait()
            var step = BlankPageStep.LOOK_AGAIN
            while (isActive && step == BlankPageStep.LOOK_AGAIN) {
                delay(CHECK_INTERVAL_MS)
                if (fullscreen) {
                    watch.restartWait()
                    continue
                }
                val page = if (isYouTubeWebUrl(webView.url.orEmpty())) webView.pageShell() else null
                step = watch.onLook(page, SystemClock.elapsedRealtime(), webView.isOnScreen())
            }
            if (step == BlankPageStep.RELOAD) reload()
        }
    }
}

/**
 * Tells WebView anew that its page is on screen, so it draws frames again, then loads the page again.
 * Called only while the app is on screen.
 */
internal fun WebView.wakeAndReload() {
    onPause()
    onResume()
    dispatchWindowVisibilityChanged(View.VISIBLE)
    reload()
}

private suspend fun WebView.pageShell(): PageShell? {
    val answer = CompletableDeferred<String?>()
    evaluateJavascript(WEB_PAGE_SHELL_SCRIPT) { answer.complete(it) }
    return parsePageShell(withTimeoutOrNull(EMPTY_AFTER_LOAD_MS) { answer.await() })
}

private fun WebView.isOnScreen(): Boolean = isAttachedToWindow && isShown && windowVisibility == View.VISIBLE && width > 0 && height > 0
