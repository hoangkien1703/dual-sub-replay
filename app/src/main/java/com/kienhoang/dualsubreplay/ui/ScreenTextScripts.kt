package com.kienhoang.dualsubreplay.ui

private val SCREEN_TEXT_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** The band's widest side in pixels: enough for ML Kit to read subtitle text, small enough to pass quickly. */
internal const val SCREEN_TEXT_MAX_WIDTH = 960

/** The band starts this far down the picture: subtitles sit in the bottom 40 %. */
internal const val SCREEN_TEXT_BAND_TOP = 0.6

/**
 * Draws the bottom of the page video for [videoId] into a canvas of its own and answers with that band
 * as a JPEG, or `{same:true}` when it looks like the last band (a 48 × 12 grey signature), so ML Kit
 * reads only frames that changed (owner OK 2026-12-08, docs/specs/2026-12-08-read-text-on-the-video.md).
 * `{unreadable:true}` means the page can't read the picture. Like `webLinePictureScript`, it checks the
 * origin, the page's video id and ads, and never changes the video or the page.
 */
internal fun webScreenTextFrameScript(videoId: String): String {
    val safeId = videoId.takeIf { it.matches(SCREEN_TEXT_VIDEO_ID) }.orEmpty()
    return """
        (function() {
          const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
          if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
          const path = window.location.pathname.match(/^\/(?:shorts|live|embed)\/([A-Za-z0-9_-]{11})/);
          const pageId = new URLSearchParams(window.location.search).get('v') || (path ? path[1] : '');
          if ('$safeId' === '' || pageId !== '$safeId') return null;
          if (document.querySelector('.ad-showing, .ad-interrupting')) return null;
          const video = document.querySelector('#movie_player video.html5-main-video') || document.querySelector('video.html5-main-video') || document.querySelector('video');
          if (!video || video.readyState < 2 || !video.videoWidth || !video.videoHeight) return null;
          const state = window.__dualSubScreenText || (window.__dualSubScreenText = {});
          const top = Math.floor(video.videoHeight * $SCREEN_TEXT_BAND_TOP);
          const bandHeight = video.videoHeight - top;
          const width = Math.min($SCREEN_TEXT_MAX_WIDTH, video.videoWidth);
          const height = Math.max(1, Math.round(bandHeight * width / video.videoWidth));
          try {
            const canvas = state.canvas || (state.canvas = document.createElement('canvas'));
            canvas.width = width;
            canvas.height = height;
            const context = canvas.getContext('2d', { willReadFrequently: true });
            context.drawImage(video, 0, top, video.videoWidth, bandHeight, 0, 0, width, height);
            const small = state.small || (state.small = document.createElement('canvas'));
            small.width = 48;
            small.height = 12;
            const smallContext = small.getContext('2d', { willReadFrequently: true });
            smallContext.drawImage(canvas, 0, 0, 48, 12);
            const pixels = smallContext.getImageData(0, 0, 48, 12).data;
            const grey = new Array(576);
            let changed = 0;
            const last = state.videoId === '$safeId' ? state.last : null;
            for (let i = 0; i < 576; i++) {
              grey[i] = (pixels[i * 4] * 3 + pixels[i * 4 + 1] * 6 + pixels[i * 4 + 2]) / 10;
              if (!last || Math.abs(grey[i] - last[i]) > 12) changed++;
            }
            state.last = grey;
            state.videoId = '$safeId';
            if (changed < 3) return JSON.stringify({ same: true });
            return JSON.stringify({ w: width, h: height, t: video.currentTime, image: canvas.toDataURL('image/jpeg', 0.85) });
          } catch (error) {
            return JSON.stringify({ unreadable: true });
          }
        })();
        """.trimIndent()
}

/** Forgets the last band, so the next call answers with a picture even when nothing moved (after a seek or a restart). */
internal const val WEB_SCREEN_TEXT_RESET_SCRIPT =
    "(function(){ if (window.__dualSubScreenText) window.__dualSubScreenText.last = null; return null; })();"
