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
 * [AUTO_UNMUTE_WINDOW_MS] a video is on screen; a volume the person set is never touched. A page that
 * loaded off screen (the app opened behind a lock screen, or left during startup) could not start its
 * video then, so it stays "unstarted"; once it has been on screen for 1.5 s it is started, once per video.
 * A video the person paused is "paused", not "unstarted", so it is left alone. Installed once per page
 * at document start (and again when a page finishes, for WebViews without document start).
 */
internal val WEB_AUTO_UNMUTE_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubAutoUnmute) return true;
      const state = { id: null, since: 0, started: null, timer: 0 };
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
      const stop = function() {
        if (state.timer) {
          window.clearInterval(state.timer);
          state.timer = 0;
        }
      };
      const check = function() {
        const id = videoId();
        if (id !== state.id) { state.id = id; state.since = 0; }
        if (!id || document.visibilityState !== 'visible') stop();
        if (!id || document.visibilityState !== 'visible') return;
        if (!state.since) state.since = Date.now();
        if (Date.now() - state.since > $AUTO_UNMUTE_WINDOW_MS) stop();
        if (Date.now() - state.since > $AUTO_UNMUTE_WINDOW_MS) return;
        const root = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
        if (root && (root.classList.contains('ad-showing') || root.classList.contains('ad-interrupting'))) return;
        const button = Array.prototype.find.call(document.querySelectorAll('.ytp-unmute, .ytm-unmute-button'), shown);
        if (button) button.click();
        if (state.started !== id && Date.now() - state.since > 1500 && root &&
            typeof root.getPlayerState === 'function' && root.getPlayerState() === -1) {
          state.started = id;
          root.playVideo();
        }
      };
      const start = function() {
        const id = videoId();
        if (id !== state.id) { state.id = id; state.since = 0; }
        if (!id || document.visibilityState !== 'visible') { stop(); return; }
        if (state.since && Date.now() - state.since > $AUTO_UNMUTE_WINDOW_MS) { stop(); return; }
        if (state.timer) return;
        state.timer = window.setInterval(check, 500);
        check();
      };
      state.kick = start;
      window.addEventListener('yt-navigate-finish', start);
      window.addEventListener('state-navigateend', start);
      window.addEventListener('popstate', start);
      document.addEventListener('visibilitychange', start);
      start();
      return true;
    })();
    """.trimIndent()
