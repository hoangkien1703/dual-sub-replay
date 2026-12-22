package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.kienhoang.dualsubreplay.playback.AD_PLAYS_FUNCTION
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive

/** The page's blur box is put back this often, as YouTube may rebuild its player. */
private const val BLUR_BOX_CHECK_MS = 3_000L

/** The highest speed Skip silence asks for. */
private const val MAX_GAP_SPEED = 4f

internal const val BLUR_BOX_ELEMENT_ID = "dualsub-blur-box"

/**
 * Pauses the page video with it at [second] (Read first stops at the next line this way, and Pause between
 * repeats waits so). Runs on Bilibili too: 25kiuo (Discussion #81, 2026-11-30) found Repeat each line did
 * nothing there with a pause between repeats, as this pause never reached Bilibili's video.
 */
internal fun webSeekPausedScript(second: Float): String {
    val safeSecond = second.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    return """
        (function() {
          const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
          if (window.location.protocol !== 'https:' || !$VIDEO_SITE_HOST_CHECK) return false;
          const videos = Array.from(document.querySelectorAll('video'));
          const video = videos.find(function(item) { return !item.paused && !item.ended; })
            || videos.find(function(item) { return item.readyState > 0; })
            || videos[0];
          if (!video) return false;
          ${AD_PLAYS_FUNCTION.prependIndent("          ").trimStart()}
          if (adPlays(video)) return false;
          clearInterval(window.__dualSubClipTimer);
          if (window.__dualSubClipUnmute) window.__dualSubClipUnmute();
          video.pause();
          video.__dualSubSeekTarget = $safeSecond;
          video.currentTime = $safeSecond;
          return true;
        })();
        """.trimIndent()
}

/**
 * Skip silence: plays the page video at [rate] (keeping the speed it had), or, with a null [rate],
 * brings that speed back unless the user changed it meanwhile. The page brings it back by itself
 * after [safetyMs], in case the app stops asking (it went to the background, or the page changed).
 */
internal fun webGapSpeedScript(
    rate: Float?,
    safetyMs: Long,
): String {
    val safeRate = rate?.takeIf { it.isFinite() }?.coerceIn(1f, MAX_GAP_SPEED)
    val safeDelay = safetyMs.coerceIn(0L, 600_000L)
    return """
        (function() {
          const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
          if (window.location.protocol !== 'https:' || !$VIDEO_SITE_HOST_CHECK) return false;
          const restore = function() {
            clearTimeout(window.__dualSubGapTimer);
            window.__dualSubGapTimer = null;
            document.querySelectorAll('video').forEach(function(video) {
              if (typeof video.__dualSubGapRate !== 'number') return;
              if (video.playbackRate === video.__dualSubGapFast) video.playbackRate = video.__dualSubGapRate;
              delete video.__dualSubGapRate;
              delete video.__dualSubGapFast;
            });
            return true;
          };
          const rate = ${safeRate ?: "null"};
          if (rate === null) return restore();
          const videos = Array.from(document.querySelectorAll('video'));
          const video = videos.find(function(item) { return !item.paused && !item.ended; }) || videos[0];
          if (!video) return false;
          if (typeof video.__dualSubGapRate !== 'number') video.__dualSubGapRate = video.playbackRate;
          video.__dualSubGapFast = rate;
          video.playbackRate = rate;
          clearTimeout(window.__dualSubGapTimer);
          window.__dualSubGapTimer = setTimeout(restore, $safeDelay);
          return true;
        })();
        """.trimIndent()
}

/**
 * The blur box's drag, installed once per page (see [webBlurBoxScript]): a touch that starts in the box
 * moves it (or resizes it from its corner) before YouTube's controls layer above the player sees it.
 */
private val BLUR_BOX_DRAG_LISTENERS =
    """
    if (window.__dualSubBlurBoxDragV1) return true;
    window.__dualSubBlurBoxDragV1 = true;
    // Installed once per page; it finds the current box by its id, as YouTube may rebuild the player.
    let drag = null;
    const pointOf = function(event) {
      const touch = event.touches ? (event.touches[0] || event.changedTouches[0]) : event;
      return touch && typeof touch.clientX === 'number' ? { x: touch.clientX, y: touch.clientY } : null;
    };
    const boxAt = function(event) {
      const current = document.getElementById('$BLUR_BOX_ELEMENT_ID');
      const at = pointOf(event);
      if (!current || !current.__dualSubPlace || !at) return null;
      const rect = current.getBoundingClientRect();
      const inside = at.x >= rect.left && at.x <= rect.right && at.y >= rect.top && at.y <= rect.bottom;
      return inside ? { box: current, rect: rect, at: at } : null;
    };
    const start = function(event) {
      if (event.touches && event.touches.length > 1) { drag = null; return; }
      const hit = boxAt(event);
      if (!hit) return;
      event.stopImmediatePropagation();
      const area = (hit.box.parentElement || hit.box).getBoundingClientRect();
      drag = {
        box: hit.box, x: hit.at.x, y: hit.at.y, from: hit.box.__dualSubPlace(),
        width: area.width || 1, height: area.height || 1,
        resize: hit.at.x >= hit.rect.right - 32 && hit.at.y >= hit.rect.bottom - 32
      };
    };
    const move = function(event) {
      if (!drag) return;
      const at = pointOf(event);
      if (!at) return;
      event.stopImmediatePropagation();
      if (event.cancelable) event.preventDefault();
      const dx = (at.x - drag.x) / drag.width;
      const dy = (at.y - drag.y) / drag.height;
      const from = drag.from;
      drag.box.__dualSubMove(drag.resize
        ? { x: from.x, y: from.y, w: from.w + dx, h: from.h + dy }
        : { x: from.x + dx, y: from.y + dy, w: from.w, h: from.h });
    };
    const finish = function(event) {
      if (!drag) return;
      event.stopImmediatePropagation();
      drag.box.__dualSubSave();
      drag = null;
    };
    // A tap on the box (and the mouse and click events a touch makes) never reaches YouTube's controls.
    const swallow = function(event) { if (drag || boxAt(event)) event.stopImmediatePropagation(); };
    const options = { capture: true, passive: false };
    window.addEventListener('touchstart', start, options);
    window.addEventListener('touchmove', move, options);
    window.addEventListener('touchend', finish, options);
    window.addEventListener('touchcancel', finish, options);
    window.addEventListener('mousedown', start, options);
    window.addEventListener('mousemove', move, options);
    window.addEventListener('mouseup', finish, options);
    ['pointerdown', 'pointermove', 'pointerup', 'click', 'dblclick'].forEach(function(type) {
      window.addEventListener(type, swallow, options);
    });
    """.trimIndent()

/**
 * Settings → Study tools → Blur box: a blurred, dimmed box on the page's player that hides
 * subtitles burned into the picture. Dragging moves it and dragging its corner resizes it; its place
 * (as fractions of the player) is kept in the page's storage. With [enabled] false the box is removed.
 *
 * The box sits inside `#movie_player`, so it shows in fullscreen too, but m.youtube.com draws its
 * player controls in a layer above the whole player, which took every touch: the box could not be
 * moved or resized (jhonecard, Discussion #81, 2026-12-10). So the page listens before anything else
 * does (window, capture phase): a touch that starts in the box drags it, and none of its events reach
 * YouTube's controls. Only a drag of the box holds back the page's own scrolling.
 */
internal fun webBlurBoxScript(enabled: Boolean): String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      let box = document.getElementById('$BLUR_BOX_ELEMENT_ID');
      if (!$enabled) {
        if (box) box.remove();
        return true;
      }
      const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
      if (!player) return false;
      if (box && box.parentElement === player) return true;
      if (box) box.remove();
      const key = 'dualSubBlurBoxV1';
      let place = { x: 0.1, y: 0.7, w: 0.8, h: 0.18 };
      try {
        const saved = JSON.parse(window.localStorage.getItem(key) || 'null');
        if (saved && [saved.x, saved.y, saved.w, saved.h].every(function(value) {
          return typeof value === 'number' && Number.isFinite(value);
        })) place = saved;
      } catch (_) {}
      const clamp = function(value, low, high) { return Math.min(high, Math.max(low, value)); };
      box = document.createElement('div');
      box.id = '$BLUR_BOX_ELEMENT_ID';
      box.style.cssText = 'position:absolute;z-index:40;box-sizing:border-box;border-radius:8px;' +
        'border:1px dashed rgba(255,255,255,0.5);background:rgba(0,0,0,0.3);' +
        'backdrop-filter:blur(14px);-webkit-backdrop-filter:blur(14px);touch-action:none;';
      const handle = document.createElement('div');
      handle.style.cssText = 'position:absolute;right:0;bottom:0;width:28px;height:28px;box-sizing:border-box;' +
        'border-right:3px solid rgba(255,255,255,0.85);border-bottom:3px solid rgba(255,255,255,0.85);' +
        'border-radius:0 0 8px 0;touch-action:none;';
      box.appendChild(handle);
      const show = function() {
        place.w = clamp(place.w, 0.08, 1);
        place.h = clamp(place.h, 0.05, 1);
        place.x = clamp(place.x, 0, 1 - place.w);
        place.y = clamp(place.y, 0, 1 - place.h);
        box.style.left = (place.x * 100) + '%';
        box.style.top = (place.y * 100) + '%';
        box.style.width = (place.w * 100) + '%';
        box.style.height = (place.h * 100) + '%';
      };
      show();
      box.__dualSubPlace = function() { return { x: place.x, y: place.y, w: place.w, h: place.h }; };
      box.__dualSubMove = function(next) { place = next; show(); };
      box.__dualSubSave = function() {
        try { window.localStorage.setItem(key, JSON.stringify(place)); } catch (_) {}
      };
      const keep = function(event) { event.stopPropagation(); };
      ['touchstart', 'touchmove', 'touchend', 'click', 'dblclick', 'mousedown', 'mouseup'].forEach(function(type) {
        box.addEventListener(type, keep);
      });
      player.appendChild(box);
      ${BLUR_BOX_DRAG_LISTENERS.prependIndent("      ").trimStart()}
      return true;
    })();
    """.trimIndent()

/** Keeps the blur box on the page while [enabled], and removes it when it is turned off. */
@Composable
internal fun StudyPageScripts(
    webView: WebView,
    enabled: Boolean,
    active: StateFlow<Boolean>,
) {
    LaunchedEffect(webView, enabled, active) {
        active.whileOn {
            val script = webBlurBoxScript(enabled)
            do {
                if (isYouTubeWebUrl(webView.url.orEmpty())) webView.evaluateJavascript(script, null)
                if (!enabled) break
                delay(BLUR_BOX_CHECK_MS)
            } while (isActive)
        }
    }
}
