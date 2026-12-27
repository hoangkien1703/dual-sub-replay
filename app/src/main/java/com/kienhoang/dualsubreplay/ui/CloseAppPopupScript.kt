package com.kienhoang.dualsubreplay.ui

/** A pop-up whose close button does not work is pressed this many times, then left for the person. */
internal const val APP_POPUP_MAX_PRESSES = 3

/**
 * Closes the "Watch in YouTube app" pop-up that m.youtube.com puts over some videos, by pressing the
 * pop-up's own X for the person. YouTube pauses the video, dims the page and locks scrolling for it, and
 * only its X takes all of that back (its own code then plays the video on), so hiding it with a style
 * would leave a paused, frozen page (checked on the live page 2026-12-25).
 *
 * YouTube draws other messages in the same box, such as the one about ad blockers. So this one is known by
 * where its buttons go, in every language: apart from the X, every button must open the YouTube app. A box
 * with any other choice, and every other dialog (sign in, share, settings, errors), stays. The check runs
 * when YouTube adds the box, before it is drawn. GitHub build only: see [hidesOpenAppButton].
 *
 * Test build of main, 2026-12-27: this line only makes CI build a preview. Do not merge it.
 */
internal val WEB_CLOSE_APP_POPUP_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubAppPopup) return true;
      const state = { dialog: null, presses: 0, waiting: false };
      window.__dualSubAppPopup = state;
      const appLinks = "${YOUTUBE_APP_LINKS.joinToString(", ")}";
      const check = function() {
        const dialog = document.getElementById('dialog-container');
        if (!dialog) return;
        if (dialog !== state.dialog) {
          state.dialog = dialog;
          state.presses = 0;
          state.waiting = false;
          observer.observe(dialog, { childList: true, subtree: true });
        }
        if (state.waiting || state.presses >= $APP_POPUP_MAX_PRESSES) return;
        const box = dialog.querySelector('yt-enforcement-message-view-model');
        const close = box && box.querySelector('.enforcementMessageViewModelDismissButton button');
        if (!close) return;
        const choices = Array.from(box.querySelectorAll('a, button')).filter(function(item) { return item !== close; });
        if (!choices.length || !choices.every(function(item) { return item.matches(appLinks); })) return;
        state.presses += 1;
        state.waiting = true;
        window.setTimeout(function() { state.waiting = false; check(); }, 400);
        close.click();
      };
      const observer = new MutationObserver(check);
      // YouTube adds its dialogs right under the body, or under the element shown full screen.
      const watch = function(element) {
        if (element) observer.observe(element, { childList: true });
        check();
      };
      document.addEventListener('fullscreenchange', function() { watch(document.fullscreenElement); });
      if (document.body) {
        watch(document.body);
        return true;
      }
      const start = new MutationObserver(function() {
        if (!document.body) return;
        start.disconnect();
        watch(document.body);
      });
      start.observe(document, { childList: true, subtree: true });
      return true;
    })();
    """.trimIndent()
