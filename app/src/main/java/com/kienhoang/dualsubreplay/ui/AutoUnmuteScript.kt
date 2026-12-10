package com.kienhoang.dualsubreplay.ui

/** How long after a video opens on screen YouTube's "Tap to unmute" button is still pressed for the person. */
internal const val AUTO_UNMUTE_WINDOW_MS = 30_000L

/**
 * Presses YouTube's own "Tap to unmute" button for the person, so a video opened without a tap (the
 * tab reopened at app start, a shared link) plays with sound. m.youtube.com starts such a video muted
 * whatever the WebView allows (navigator.userActivation is empty), and only its own button also clears
 * its muted state; setting video.muted alone leaves the banner up (checked on the emulator 2026-12-10).
 *
 * Only that banner is pressed, only while the page is on screen and no ad shows, and only in the first
 * [AUTO_UNMUTE_WINDOW_MS] a video is on screen; a volume the person set is never touched. Installed once
 * per page at document start (and again when a page finishes, for WebViews without document start).
 */
internal val WEB_AUTO_UNMUTE_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubAutoUnmute) return true;
      const state = { id: null, since: 0 };
      window.__dualSubAutoUnmute = state;
      const videoId = function() {
        try {
          const url = new URL(window.location.href);
          if (url.pathname === '/watch') return url.searchParams.get('v');
          const parts = url.pathname.split('/');
          return ['shorts', 'live'].indexOf(parts[1]) >= 0 ? (parts[2] || null) : null;
        } catch (_) { return null; }
      };
      const shown = function(element) {
        const box = element.getBoundingClientRect();
        if (box.width < 1 || box.height < 1) return false;
        const look = window.getComputedStyle(element);
        return look.visibility !== 'hidden' && look.display !== 'none';
      };
      const check = function() {
        const id = videoId();
        if (id !== state.id) { state.id = id; state.since = 0; }
        if (!id || document.visibilityState !== 'visible') return;
        if (!state.since) state.since = Date.now();
        if (Date.now() - state.since > $AUTO_UNMUTE_WINDOW_MS) return;
        const root = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
        if (root && (root.classList.contains('ad-showing') || root.classList.contains('ad-interrupting'))) return;
        const button = Array.prototype.find.call(document.querySelectorAll('.ytp-unmute, .ytm-unmute-button'), shown);
        if (button) button.click();
      };
      window.setInterval(check, 500);
      return true;
    })();
    """.trimIndent()
