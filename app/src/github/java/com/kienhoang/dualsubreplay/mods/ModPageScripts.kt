package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.parseWebSubtitleDocument
import org.json.JSONArray
import org.json.JSONObject

/** The one-way message object the mod browser gives pages on the allowed sites. */
internal const val MOD_PAGE_BRIDGE_NAME = "dsrModPage"
internal const val MAX_PAGE_CAPTION = 500
internal const val MAX_PAGE_SUBTITLES = 512 * 1024
internal const val PAGE_MESSAGES_PER_SECOND = 20

/** The allowed sites as WebView origin rules: `https://` and the exact host, so no other site or scheme matches. */
internal fun modPageOrigins(hosts: Collection<String>): Set<String> =
    hosts.filter { isModHost(it) && !isBlockedModHost(it) }.map { "https://$it" }.toSet()

/** The main frame may load this page: https on one of the allowed hosts, with no port or user name. */
internal fun isAllowedModPage(
    url: String,
    hosts: Collection<String>,
): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" && uri.port == -1 && uri.rawUserInfo == null && host in hosts && !isBlockedModHost(host)
}

/**
 * Runs first on every allowed page: `window.dsrMod`, which is all a page script gets. It can only hand the app a
 * caption line or a subtitle file to show; it cannot read anything back, and the object cannot be replaced.
 */
internal val MOD_PAGE_HELPER_SCRIPT =
    """
    (function() {
      if (window.dsrMod) return;
      const port = window.$MOD_PAGE_BRIDGE_NAME;
      if (!port) return;
      const send = function(message) { try { port.postMessage(JSON.stringify(message)); } catch (_) {} };
      let last = null, clock = null;
      const followVideo = function() {
        if (clock) return;
        clock = setInterval(function() {
          const video = document.querySelector('video');
          if (video) send({ type: 'time', ms: Math.round(video.currentTime * 1000) });
        }, 300);
      };
      Object.defineProperty(window, 'dsrMod', {
        configurable: false,
        writable: false,
        value: Object.freeze({
          postCaption: function(text) {
            const line = String(text == null ? '' : text).replace(/\s+/g, ' ').trim().slice(0, $MAX_PAGE_CAPTION);
            if (line === last) return;
            last = line;
            send({ type: 'caption', text: line });
          },
          postSubtitles: function(text) {
            const file = String(text == null ? '' : text);
            if (file.length < 10 || file.length > $MAX_PAGE_SUBTITLES) return;
            send({ type: 'subtitles', text: file });
            followVideo();
          }
        })
      });
    })();
    """.trimIndent()

/**
 * The app's own site-adapter script with [adapter]'s checked values as JSON data, never as code: it adds the CSS,
 * watches the caption selector, and reads subtitle files whose address fits a pattern.
 */
internal fun modSiteAdapterScript(adapter: ModSiteAdapter): String {
    val config =
        JSONObject()
            .put("caption", adapter.captionSelector ?: "")
            .put("patterns", JSONArray(adapter.subtitleUrlPatterns))
            .put("css", adapter.customCss)
    return SITE_ADAPTER_TEMPLATE.replace("__CONFIG__", config.toString())
}

private val SITE_ADAPTER_TEMPLATE =
    """
    (function() {
      if (window.__dsrModAdapter) return;
      window.__dsrModAdapter = true;
      const cfg = __CONFIG__;
      const mod = function() { return window.dsrMod; };
      const whenReady = function(run) {
        if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
      };
      if (cfg.css) {
        whenReady(function() {
          const style = document.createElement('style');
          style.textContent = cfg.css;
          (document.head || document.documentElement).appendChild(style);
        });
      }
      if (cfg.caption) {
        let timer = null;
        const scan = function() {
          timer = null;
          let nodes;
          try { nodes = document.querySelectorAll(cfg.caption); } catch (_) { return; }
          let line = '';
          for (let i = 0; i < nodes.length && !line; i++) {
            line = (nodes[i].innerText || nodes[i].textContent || '').replace(/\s+/g, ' ').trim();
          }
          if (mod()) mod().postCaption(line);
        };
        whenReady(function() {
          new MutationObserver(function() { if (!timer) timer = setTimeout(scan, 150); })
            .observe(document.documentElement, { childList: true, subtree: true, characterData: true });
          scan();
        });
      }
      if (cfg.patterns.length) {
        const escape = function(part) { return part.replace(/[.*+?^${'$'}{}()|[\]\\]/g, '\\${'$'}&'); };
        const rules = cfg.patterns.map(function(p) { return new RegExp(p.split('*').map(escape).join('.*'), 'i'); });
        const fits = function(url) { url = String(url || ''); return rules.some(function(r) { return r.test(url); }); };
        const take = function(body) { if (typeof body === 'string' && mod()) mod().postSubtitles(body); };
        if (typeof window.fetch === 'function') {
          const original = window.fetch;
          window.fetch = function(input) {
            const url = typeof input === 'string' ? input : (input && input.url) || '';
            const answer = original.apply(this, arguments);
            if (fits(url)) answer.then(function(r) { return r.clone().text(); }).then(take).catch(function() {});
            return answer;
          };
        }
        const open = XMLHttpRequest.prototype.open, sendRequest = XMLHttpRequest.prototype.send;
        XMLHttpRequest.prototype.open = function(method, url) {
          this.__dsrModUrl = String(url || '');
          return open.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function() {
          const request = this;
          if (fits(request.__dsrModUrl)) {
            request.addEventListener('load', function() { try { take(request.responseText); } catch (_) {} });
          }
          return sendRequest.apply(this, arguments);
        };
      }
    })();
    """.trimIndent()

/** What one message from an allowed page asks the mod browser to show. */
internal sealed interface ModPageEvent {
    data class Caption(
        val text: String,
    ) : ModPageEvent

    data class Subtitles(
        val cues: List<RawCaptionCue>,
    ) : ModPageEvent

    data class Time(
        val ms: Long,
    ) : ModPageEvent
}

/** A page's message as an event, or null when it is not one of the three kinds, too big, or makes no sense. */
internal fun parseModPageMessage(text: String): ModPageEvent? {
    if (text.length > MAX_PAGE_SUBTITLES + 200) return null
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
    return when (json.optString("type")) {
        "caption" -> (json.opt("text") as? String)?.take(MAX_PAGE_CAPTION)?.let { ModPageEvent.Caption(it.trim()) }
        "subtitles" ->
            (json.opt("text") as? String)
                ?.let { runCatching { parseWebSubtitleDocument(it) }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
                ?.let { ModPageEvent.Subtitles(it) }
        "time" -> (json.opt("ms") as? Number)?.toLong()?.takeIf { it >= 0 }?.let { ModPageEvent.Time(it) }
        else -> null
    }
}

/** The line to show: from the subtitle file at the video's place when the page sent one, else the latest caption. */
internal fun modPageLine(
    caption: String,
    cues: List<RawCaptionCue>,
    timeMs: Long,
): String =
    if (cues.isEmpty()) {
        caption
    } else {
        cues.lastOrNull { timeMs >= it.startMs && timeMs < it.endMs }?.text.orEmpty()
    }

/** Drops messages past [PAGE_MESSAGES_PER_SECOND] in any one second, so a busy page cannot flood the app. */
internal class ModPageRateLimit(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var windowStart = 0L
    private var count = 0

    fun allow(): Boolean {
        val now = clock()
        if (now - windowStart >= 1_000) {
            windowStart = now
            count = 0
        }
        return ++count <= PAGE_MESSAGES_PER_SECOND
    }
}
