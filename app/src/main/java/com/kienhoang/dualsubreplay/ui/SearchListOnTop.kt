package com.kienhoang.dualsubreplay.ui

import org.json.JSONObject

internal const val YOUTUBE_SEARCH_ON_TOP_STYLE_ID = "dual-sub-youtube-search-on-top"

/**
 * YouTube's video page draws its "All / Related / For you" bar (layer 20) above its own header (layer 4), and the
 * search list lives in that header, so the bar covers the list, in Chrome too (owner report 2026-12-26,
 * docs/specs/2026-12-26-search-list-on-top.md). While search is open the header gets layer 21, the number YouTube's
 * own styles give an open search. Nothing is hidden, and other pages and a closed search keep YouTube's layers.
 */
internal const val YOUTUBE_SEARCH_ON_TOP_CSS =
    "ytm-mobile-topbar-renderer:has(.mobile-topbar-header[data-mode='searching']) { z-index: 21 !important; }"

/** Adds [YOUTUBE_SEARCH_ON_TOP_CSS] to a YouTube page once. A WebView without `:has()` ignores the rule. */
internal val WEB_SEARCH_ON_TOP_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const add = function() {
        if (document.getElementById('$YOUTUBE_SEARCH_ON_TOP_STYLE_ID')) return true;
        const root = document.head || document.documentElement;
        if (!root) return false;
        const style = document.createElement('style');
        style.id = '$YOUTUBE_SEARCH_ON_TOP_STYLE_ID';
        style.textContent = ${JSONObject.quote(YOUTUBE_SEARCH_ON_TOP_CSS)};
        root.appendChild(style);
        return true;
      };
      if (add()) return true;
      const observer = new MutationObserver(function() { if (add()) observer.disconnect(); });
      observer.observe(document, { childList: true });
      return true;
    })();
    """.trimIndent()
