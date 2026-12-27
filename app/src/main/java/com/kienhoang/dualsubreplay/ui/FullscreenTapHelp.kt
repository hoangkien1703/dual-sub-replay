package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

/** How far, in the page's px, a finger may slide on the full-screen player and still count as a tap. */
internal const val FULLSCREEN_TAP_SLIDE_PX = 10

/** The Play build leaves YouTube's touches alone. */
internal fun steadiesFullscreenTaps(playStore: Boolean = IS_PLAY_BUILD): Boolean = !playStore

/**
 * In full screen YouTube hides its buttons on the smallest finger movement, because it may be the start of its own
 * pull gesture. When that finger lifts, the tap finds the buttons hidden and brings them back (owner report
 * 2026-12-26, docs/specs/2026-12-26-fullscreen-taps-and-box.md). So a movement under [FULLSCREEN_TAP_SLIDE_PX] on the
 * player's own empty areas does not reach YouTube. A longer one does, whole; buttons, the seek bar, two fingers and
 * everything outside full screen are left alone, and no tap is ever stopped or made up.
 *
 * GitHub build only: see [steadiesFullscreenTaps].
 */
internal val WEB_FULLSCREEN_TAP_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubFullscreenTap) return true;
      window.__dualSubFullscreenTap = true;
      const areas = ['player-control-overlay', 'player-controls-middle', 'player-controls-bottom',
        'fullscreen-controls', 'player-controls-background', 'top-full-screen-controls'];
      const isArea = function(target) {
        return !!target && !!target.classList && areas.some(function(name) {
          return target.id === name || target.classList.contains(name);
        });
      };
      const watch = { capture: true, passive: true };
      let start = null;
      window.addEventListener('touchstart', function(event) {
        const finger = event.touches[0];
        start = document.fullscreenElement && event.touches.length === 1 && isArea(event.target) ?
          { x: finger.clientX, y: finger.clientY } : null;
      }, watch);
      window.addEventListener('touchmove', function(event) {
        if (!start) return;
        const finger = event.touches[0];
        if (event.touches.length !== 1 ||
            Math.hypot(finger.clientX - start.x, finger.clientY - start.y) >= $FULLSCREEN_TAP_SLIDE_PX) {
          start = null;
          return;
        }
        event.stopPropagation();
      }, watch);
      return true;
    })();
    """.trimIndent()
