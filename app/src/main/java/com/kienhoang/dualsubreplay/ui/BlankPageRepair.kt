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
 * Maximum wait before a priority-0 idle callback runs while m.youtube.com is still showing its empty
 * shell. Watch-page startup schedules two sequential priority-0 stages via `requestIdleCallback(..., {
 * timeout: 3000 })`, and higher-priority jobs cancel and restart that wait; capping the rolling wait
 * prevents a busy page from sitting black past [EMPTY_AFTER_LOAD_MS] (issue #649, 2027-01-01).
 */
private const val SHELL_IDLE_TIMEOUT_MS = 250

/** Stops capping idle timeouts this long after the first capped wait, even if YouTube renames its shell. */
private const val SHELL_IDLE_WAKE_WINDOW_MS = 15_000

private val SHELL_DATA_STATES = setOf("waiting", "used", "none")

/**
 * Caps `requestIdleCallback` timeouts while m.youtube.com still shows its empty `.ghost-header` shell
 * without `ytm-mobile-topbar-renderer` (docs/specs/2027-01-01-blank-youtube-tab-recovery.md).
 * Tracks cumulative wait across cancellations with a positive floor (`1 ms`, since `0` disables timeouts
 * per spec), resets after each fired callback, and turns into a direct pass-through once the top bar
 * renders or [SHELL_IDLE_WAKE_WINDOW_MS] elapses. Installed at document start on YouTube pages.
 */
internal val WEB_SHELL_IDLE_WAKE_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubShellWake) return true;
      const state = { wakes: 0, errors: 0 };
      window.__dualSubShellWake = state;
      window.addEventListener('error', function() { state.errors += 1; });
      window.addEventListener('unhandledrejection', function() { state.errors += 1; });
      const origRic = window.requestIdleCallback;
      if (typeof origRic !== 'function') return true;
      let done = false;
      let firstWakeAt = 0;
      let waitingSince = 0;
      const isEmptyShell = function() {
        if (done) return false;
        if (firstWakeAt && Date.now() - firstWakeAt > $SHELL_IDLE_WAKE_WINDOW_MS) {
          done = true;
          return false;
        }
        if (document.hidden) return false;
        if (document.querySelector('ytm-mobile-topbar-renderer')) {
          done = true;
          return false;
        }
        return !!document.querySelector('ytm-header .ghost-header');
      };
      window.requestIdleCallback = function(callback, options) {
        if (typeof callback === 'function' && isEmptyShell()) {
          const now = Date.now();
          const remaining = waitingSince ? Math.max(1, $SHELL_IDLE_TIMEOUT_MS - (now - waitingSince)) : $SHELL_IDLE_TIMEOUT_MS;
          const requested = options && typeof options.timeout === 'number' && options.timeout > 0
            ? options.timeout : Infinity;
          if (requested > remaining) {
            if (!firstWakeAt) firstWakeAt = now;
            if (!waitingSince) waitingSince = now;
            const capped = options && typeof options === 'object'
              ? Object.assign({}, options, { timeout: remaining })
              : { timeout: remaining };
            return origRic.call(window, function(deadline) {
              waitingSince = 0;
              state.wakes += 1;
              return callback.call(this, deadline);
            }, capped);
          }
        }
        return origRic.apply(window, arguments);
      };
      return true;
    })();
    """.trimIndent()

/**
 * Looks at whether YouTube filled its page in. m.youtube.com sends an empty shell (a `ghost-header`
 * where its top bar goes) that its own script replaces once frames and idle work run; the player starts
 * without waiting, so a stalled page plays its video with nothing around it (2026-12-24 and issue #649).
 * `frames` counts from the first look; `data`, `idle` and `errors` are fixed words/counts only.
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
      const wake = window.__dualSubShellWake;
      const data = typeof window.getInitialData === 'function' || typeof window.getDataPromise === 'function'
        ? 'waiting'
        : (window.ytInitialData ? 'used' : 'none');
      return {
        empty: !!document.querySelector('ytm-header .ghost-header') &&
          !document.querySelector('ytm-mobile-topbar-renderer'),
        loaded: document.readyState === 'complete',
        frames: state.frames,
        data: data,
        idle: wake && typeof wake.wakes === 'number' ? wake.wakes : 0,
        errors: wake && typeof wake.errors === 'number' ? wake.errors : 0
      };
    })();
    """.trimIndent()

internal data class PageShell(
    val empty: Boolean,
    val loaded: Boolean,
    val frames: Int,
    val data: String = "none",
    val idleWakes: Int = 0,
    val errors: Int = 0,
)

internal fun parsePageShell(raw: String?): PageShell? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val json = JSONObject(raw)
        val data = json.optString("data", "none").takeIf { it in SHELL_DATA_STATES } ?: "none"
        PageShell(
            empty = json.getBoolean("empty"),
            loaded = json.getBoolean("loaded"),
            frames = json.getInt("frames"),
            data = data,
            idleWakes = json.optInt("idle", 0).coerceAtLeast(0),
            errors = json.optInt("errors", 0).coerceAtLeast(0),
        )
    }.getOrNull()
}

internal enum class BlankPageStep { LOOK_AGAIN, RELOAD, WAKE_AND_RELOAD, DONE }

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
    private var lastFrames = 0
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
        lastFrames = 0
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
        // Frames can also stop after the first few, so only a new one since the last look counts.
        val drawing = page.frames > lastFrames
        lastFrames = page.frames
        val since = emptySince ?: now.also { emptySince = it }
        val loaded = if (page.loaded) loadedSince ?: now.also { loadedSince = it } else null
        val stuck = (loaded != null && now - loaded >= EMPTY_AFTER_LOAD_MS) || now - since >= EMPTY_WHILE_LOADING_MS
        if (!stuck) return BlankPageStep.LOOK_AGAIN
        val facts = formatFacts(page, now, viewShown)
        if (reloaded) {
            report("still empty after a reload; $facts")
            reloaded = false
            gaveUp = true
            return BlankPageStep.DONE
        }
        report("empty page reloaded; $facts")
        reloaded = true
        return if (drawing && viewShown) BlankPageStep.RELOAD else BlankPageStep.WAKE_AND_RELOAD
    }

    private fun formatFacts(
        page: PageShell,
        now: Long,
        viewShown: Boolean,
    ): String =
        "frames ${page.frames}, loaded ${yesNo(page.loaded)}, view shown ${yesNo(viewShown)}, " +
            "data ${page.data}, idle ${page.idleWakes}, errors ${page.errors}, " +
            "${(now - openedAt + 500) / 1_000} s after opening"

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
    onReload: (wakeSurface: Boolean) -> Unit,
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
            if (step == BlankPageStep.RELOAD) reload(false)
            if (step == BlankPageStep.WAKE_AND_RELOAD) reload(true)
        }
    }
}

/**
 * Loads the page again; when [wakeSurface] is true (no new frames or a hidden view), tells WebView anew
 * that its page is on screen first so it draws frames again. Called only while the app is on screen.
 */
internal fun WebView.wakeAndReload(wakeSurface: Boolean = true) {
    if (wakeSurface) {
        onPause()
        onResume()
        dispatchWindowVisibilityChanged(View.VISIBLE)
    }
    reload()
}

private suspend fun WebView.pageShell(): PageShell? {
    val answer = CompletableDeferred<String?>()
    evaluateJavascript(WEB_PAGE_SHELL_SCRIPT) { answer.complete(it) }
    return parsePageShell(withTimeoutOrNull(EMPTY_AFTER_LOAD_MS) { answer.await() })
}

private fun WebView.isOnScreen(): Boolean = isAttachedToWindow && isShown && windowVisibility == View.VISIBLE && width > 0 && height > 0
