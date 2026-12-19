package com.kienhoang.dualsubreplay.ui

import org.json.JSONObject

internal const val WEB_BROWSER_BRIDGE_NAME = "DualSubWebBridge"

/**
 * Tier 1 + Tier 2 HTML5 video subtitle hook for general websites:
 * - Intercepts `.vtt`, `.srt`, `.ttml`, `.dfxp` responses (and extensionless `WEBVTT`/`-->`
 *   payloads) from `fetch` and `XMLHttpRequest`.
 * - Reads `<video>` playback state (including same-origin iframes) and `video.textTracks` cues.
 * - Falls back to a lightweight throttled `MutationObserver` on common DOM caption containers.
 * - Exposes `window.__dsrSeekVideo(ms)` so tapping a subtitle overlay replays the active line.
 */
internal val WEB_BROWSER_VIDEO_HOOK_SCRIPT =
    """
    (function() {
      if (window.__dsrWebVideoHookInstalled) return;
      window.__dsrWebVideoHookInstalled = true;
      const bridge = window.$WEB_BROWSER_BRIDGE_NAME;
      if (!bridge) return;

      const SUB_RE = /\.(vtt|srt|ttml|dfxp)(\?|#|${'$'})/i;
      const SUB_CT_RE = /(text\/vtt|application\/ttml|subrip|text\/srt)/i;
      const TEXT_CT_RE = /^(text\/plain|application\/octet-stream|text\/xml|application\/xml|${'$'})/i;
      const SUB_URL_HINT_RE = /(sub|caption|vtt|srt|ttml|timedtext)/i;
      const isSubUrl = function(u, ct) {
        return (u && SUB_RE.test(String(u))) || (ct && SUB_CT_RE.test(String(ct)));
      };
      const maybeTextSub = function(u, ct) {
        const cleanCt = String(ct || '').split(';')[0].trim();
        return TEXT_CT_RE.test(cleanCt) && SUB_URL_HINT_RE.test(String(u || ''));
      };
      const looksLikeSubBody = function(body) {
        if (!body || body.length < 10) return false;
        const head = body.slice(0, 256).trimStart();
        return head.startsWith('WEBVTT') || /\d{1,2}:\d{2}[.,]\d{3}\s*-->\s*\d{1,2}:\d{2}/.test(head) || head.indexOf('<tt') !== -1;
      };

      const seenUrls = new Set();
      const sendPayload = function(url, text) {
        if (!text || text.length < 10) return;
        const key = String(url || '') + ':' + text.length;
        if (seenUrls.has(key)) return;
        seenUrls.add(key);
        const lang = document.documentElement.lang || '';
        try { bridge.onSubtitlePayload(String(url || ''), lang, String(text)); } catch (_) {}
      };

      // Hook fetch for Tier 1 subtitle files
      if (typeof window.fetch === 'function') {
        const origFetch = window.fetch;
        window.fetch = function(input, init) {
          const url = typeof input === 'string' ? input : (input && input.url) || '';
          return origFetch.apply(this, arguments).then(function(resp) {
            try {
              const ct = resp.headers && resp.headers.get ? resp.headers.get('content-type') : '';
              const targetUrl = url || resp.url;
              if (resp.ok && isSubUrl(targetUrl, ct)) {
                resp.clone().text().then(function(body) { sendPayload(targetUrl, body); }).catch(function() {});
              } else if (resp.ok && maybeTextSub(targetUrl, ct)) {
                resp.clone().text().then(function(body) {
                  if (looksLikeSubBody(body)) sendPayload(targetUrl, body);
                }).catch(function() {});
              }
            } catch (_) {}
            return resp;
          });
        };
      }

      // Hook XMLHttpRequest for Tier 1 subtitle files
      const origOpen = XMLHttpRequest.prototype.open;
      const origSend = XMLHttpRequest.prototype.send;
      XMLHttpRequest.prototype.open = function(method, url) {
        this.__dsrUrl = url ? String(url) : '';
        return origOpen.apply(this, arguments);
      };
      XMLHttpRequest.prototype.send = function() {
        this.addEventListener('load', function() {
          try {
            const ct = this.getResponseHeader ? this.getResponseHeader('content-type') : '';
            const targetUrl = this.__dsrUrl || this.responseURL;
            if (typeof this.responseText !== 'string') return;
            if (isSubUrl(targetUrl, ct)) {
              sendPayload(targetUrl, this.responseText);
            } else if (maybeTextSub(targetUrl, ct) && looksLikeSubBody(this.responseText)) {
              sendPayload(targetUrl, this.responseText);
            }
          } catch (_) {}
        });
        return origSend.apply(this, arguments);
      };

      let boundVideo = null;
      let hasTrackCues = false;
      let lastCueKey = '';
      const fetchedTrackSrcs = new Set();

      const fetchTrackElements = function(video) {
        if (!video || !video.querySelectorAll || typeof window.fetch !== 'function') return;
        const els = video.querySelectorAll('track[src]');
        for (let i = 0; i < els.length; i++) {
          const el = els[i];
          const kind = (el.getAttribute('kind') || 'subtitles').toLowerCase();
          if (kind !== 'subtitles' && kind !== 'captions') continue;
          const src = el.src || el.getAttribute('src') || '';
          if (!src || fetchedTrackSrcs.has(src)) continue;
          fetchedTrackSrcs.add(src);
          window.fetch(src).then(function(r) { return r.ok ? r.text() : ''; }).then(function(body) {
            if (body && body.length >= 10) sendPayload(src, body);
          }).catch(function() {});
        }
      };

      const readTrackCues = function(video) {
        if (!video || !video.textTracks) return;
        const tracks = video.textTracks;
        let foundTrack = false;
        for (let i = 0; i < tracks.length; i++) {
          const t = tracks[i];
          if (t.kind !== 'subtitles' && t.kind !== 'captions') continue;
          if (t.mode === 'disabled') { try { t.mode = 'hidden'; } catch (_) {} }
          const cues = t.cues;
          if (cues && cues.length > 0) {
            foundTrack = true;
            if (!t.__dsrSent) {
              t.__dsrSent = true;
              hasTrackCues = true;
              const out = [];
              for (let j = 0; j < cues.length && j < 4000; j++) {
                const c = cues[j];
                if (c && c.text) out.push({ s: Math.round(c.startTime * 1000), e: Math.round(c.endTime * 1000), t: String(c.text) });
              }
              if (out.length > 0) {
                try { bridge.onTextTrackCues(t.language || document.documentElement.lang || '', JSON.stringify(out)); } catch (_) {}
              }
            }
          }
          const active = t.activeCues;
          if (active && active.length > 0) {
            foundTrack = true;
            hasTrackCues = true;
            const parts = [];
            let sMs = 0, eMs = 0;
            for (let k = 0; k < active.length; k++) {
              const c = active[k];
              if (c && c.text) {
                parts.push(String(c.text));
                if (k === 0) { sMs = Math.round(c.startTime * 1000); eMs = Math.round(c.endTime * 1000); }
              }
            }
            const joined = parts.join(' ').replace(/\s+/g, ' ').trim();
            const key = sMs + ':' + joined;
            if (joined && key !== lastCueKey) {
              lastCueKey = key;
              try { bridge.onActiveCue(sMs, eMs, joined, t.language || document.documentElement.lang || ''); } catch (_) {}
            }
          }
        }
        if (!foundTrack) fetchTrackElements(video);
      };

      const collectVideos = function(doc, out) {
        if (!doc || !doc.querySelectorAll) return;
        const list = doc.querySelectorAll('video');
        for (let i = 0; i < list.length; i++) out.push(list[i]);
        const frames = doc.querySelectorAll('iframe');
        for (let i = 0; i < frames.length; i++) {
          try {
            const sub = frames[i].contentDocument;
            if (sub) {
              const subVideos = sub.querySelectorAll('video');
              for (let j = 0; j < subVideos.length; j++) out.push(subVideos[j]);
            }
          } catch (_) {}
        }
      };

      const pickVideo = function() {
        const list = [];
        collectVideos(document, list);
        let best = null;
        for (let i = 0; i < list.length; i++) {
          const v = list[i];
          if (!v.paused && v.readyState >= 2) return v;
          if (!best || (v.videoWidth * v.videoHeight > best.videoWidth * best.videoHeight)) best = v;
        }
        return best;
      };

      window.__dsrSeekVideo = function(positionMs) {
        const v = boundVideo || pickVideo();
        if (!v) return;
        try {
          v.currentTime = Math.max(0, Number(positionMs || 0) / 1000);
          if (v.paused) v.play().catch(function() {});
        } catch (_) {}
      };

      setInterval(function() {
        const v = pickVideo();
        if (!v) {
          if (boundVideo) {
            boundVideo = null;
            try { bridge.onVideoState(false, 0, 0, true); } catch (_) {}
          }
          return;
        }
        boundVideo = v;
        readTrackCues(v);
        const pos = Math.round((v.currentTime || 0) * 1000);
        const dur = Number.isFinite(v.duration) ? Math.round(v.duration * 1000) : 0;
        try { bridge.onVideoState(true, pos, dur, !!v.paused); } catch (_) {}
      }, 250);

      // Tier 2: lightweight MutationObserver fallback for DOM-rendered captions
      const CAPTION_SEL = [
        '.vjs-text-track-display',
        '.shaka-text-container',
        '.jw-captions',
        '.plyr__captions',
        '[class*="subtitle" i]',
        '[class*="caption" i]'
      ].join(',');
      let lastDomText = '';
      let domTimer = null;
      const scanDomCaptions = function() {
        if (hasTrackCues || !boundVideo) return;
        const nodes = document.querySelectorAll(CAPTION_SEL);
        let found = '';
        for (let i = 0; i < nodes.length; i++) {
          const el = nodes[i];
          if (el.closest('nav, header, footer, button, input, select')) continue;
          const rect = el.getBoundingClientRect();
          if (rect.width < 20 || rect.height < 8) continue;
          const txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
          if (txt.length >= 2 && txt.length <= 280) { found = txt; break; }
        }
        if (found !== lastDomText) {
          lastDomText = found;
          try { bridge.onDomCaption(found); } catch (_) {}
        }
      };
      const obs = new MutationObserver(function() {
        if (hasTrackCues || !boundVideo || domTimer) return;
        domTimer = setTimeout(function() { domTimer = null; scanDomCaptions(); }, 120);
      });
      if (document.body) {
        obs.observe(document.body, { childList: true, subtree: true, characterData: true });
      }
    })();
    """.trimIndent()

/** Seeks the active web `<video>` to [positionMs] so tapping a subtitle overlay replays the line. */
internal fun webSeekVideoScript(positionMs: Long): String {
    val safeMs = positionMs.coerceAtLeast(0L)
    return "(function(){ if (window.__dsrSeekVideo) window.__dsrSeekVideo($safeMs); })();"
}

/**
 * Enables Bilingual Article Reader mode:
 * - Targets `<p>`, `<h1>`–`<h6>`, `<li>` inside main content (ignoring nav/footer/header/aside).
 * - Lazily batches visible blocks via `IntersectionObserver` to `DualSubWebBridge.onBilingualBlocks`.
 * - Hooks tapped words in article paragraphs into `DualSubWebBridge.onArticleWordTap`.
 */
internal val WEB_BILINGUAL_READER_ENABLE_SCRIPT =
    """
    (function() {
      const bridge = window.$WEB_BROWSER_BRIDGE_NAME;
      if (!bridge) return;
      if (window.__dsrBilingual && window.__dsrBilingual.active) return;

      if (!document.getElementById('dsr-bilingual-style')) {
        const style = document.createElement('style');
        style.id = 'dsr-bilingual-style';
        style.textContent = '.dsr-bilingual-tr{display:block;opacity:0.76;font-size:0.92em;line-height:1.45;margin:4px 0 10px 0;padding-left:8px;border-left:2px solid rgba(128,128,128,0.45);font-weight:400;font-style:normal;}';
        (document.head || document.documentElement).appendChild(style);
      }

      const IGNORED = 'nav, footer, header, aside, script, style, noscript, form, button, [role="navigation"], [role="banner"], [role="contentinfo"], .dsr-bilingual-tr';
      const root = document.querySelector('article, main, [role="main"]') || document.body;
      if (!root) return;

      let seq = 0;
      const pending = [];
      let flushTimer = null;
      const flush = function() {
        flushTimer = null;
        if (pending.length === 0) return;
        const batch = pending.splice(0, 8);
        const lang = document.documentElement.lang || '';
        try { bridge.onBilingualBlocks(lang, JSON.stringify(batch)); } catch (_) {}
        if (pending.length > 0) flushTimer = setTimeout(flush, 120);
      };

      const observer = new IntersectionObserver(function(entries) {
        for (let i = 0; i < entries.length; i++) {
          const entry = entries[i];
          if (!entry.isIntersecting) continue;
          const el = entry.target;
          observer.unobserve(el);
          if (el.getAttribute('data-dsr-done') === '1') continue;
          el.setAttribute('data-dsr-done', '1');
          const text = (el.innerText || '').replace(/\s+/g, ' ').trim();
          if (text.length < 12) continue;
          pending.push({ id: el.getAttribute('data-dsr-id'), text: text.slice(0, 1200) });
        }
        if (pending.length > 0 && !flushTimer) flushTimer = setTimeout(flush, 120);
      }, { rootMargin: '200px 0px' });

      const blocks = root.querySelectorAll('p, h1, h2, h3, h4, h5, h6, li');
      for (let i = 0; i < blocks.length; i++) {
        const el = blocks[i];
        if (el.closest(IGNORED)) continue;
        if (el.querySelector('p, h1, h2, h3, h4, h5, h6')) continue;
        const text = (el.innerText || '').replace(/\s+/g, ' ').trim();
        if (text.length < 12 || /^[\d\s.,:%/+-]+${'$'}/.test(text)) continue;
        const id = 'dsr_' + (++seq);
        el.setAttribute('data-dsr-id', id);
        observer.observe(el);
      }

      const wordClickHandler = function(ev) {
        if (!ev || ev.defaultPrevented) return;
        const target = ev.target;
        if (!target || target.closest('a, button, input, textarea, select, video, .dsr-bilingual-tr')) return;
        const block = target.closest('[data-dsr-id]');
        if (!block) return;
        let range = null;
        if (document.caretRangeFromPoint) {
          range = document.caretRangeFromPoint(ev.clientX, ev.clientY);
        } else if (document.caretPositionFromPoint) {
          const pos = document.caretPositionFromPoint(ev.clientX, ev.clientY);
          if (pos) {
            range = document.createRange();
            range.setStart(pos.offsetNode, pos.offset);
          }
        }
        if (!range || !range.startContainer || range.startContainer.nodeType !== 3) return;
        const txt = range.startContainer.textContent || '';
        const off = range.startOffset;
        let s = off, e = off;
        const wordChar = /[\p{L}\p{N}'’-]/u;
        while (s > 0 && wordChar.test(txt.charAt(s - 1))) s--;
        while (e < txt.length && wordChar.test(txt.charAt(e))) e++;
        const word = txt.slice(s, e).trim();
        if (!word || word.length > 48) return;
        const sentence = (block.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 400);
        try { bridge.onArticleWordTap(word, sentence, document.documentElement.lang || ''); } catch (_) {}
      };
      root.addEventListener('click', wordClickHandler, false);

      window.__dsrBilingual = {
        active: true,
        stop: function() {
          this.active = false;
          try { observer.disconnect(); } catch (_) {}
          try { root.removeEventListener('click', wordClickHandler, false); } catch (_) {}
          document.querySelectorAll('.dsr-bilingual-tr').forEach(function(n) { n.remove(); });
          document.querySelectorAll('[data-dsr-id]').forEach(function(n) {
            n.removeAttribute('data-dsr-id');
            n.removeAttribute('data-dsr-done');
          });
        }
      };
    })();
    """.trimIndent()

/** Disables Bilingual Article Reader mode and removes injected translation blocks. */
internal const val WEB_BILINGUAL_READER_DISABLE_SCRIPT =
    "(function(){ if (window.__dsrBilingual) window.__dsrBilingual.stop(); })();"

/** Renders translated text beneath each matched `data-dsr-id` block in the DOM. */
internal fun applyBilingualTranslationsScript(translations: Map<String, String>): String {
    val payload = JSONObject()
    translations.forEach { (id, text) -> payload.put(id, text) }
    val json = JSONObject.quote(payload.toString())
    return """
        (function() {
          const map = JSON.parse($json);
          Object.keys(map).forEach(function(id) {
            const el = document.querySelector('[data-dsr-id="' + id + '"]');
            if (!el) return;
            const next = el.nextElementSibling;
            if (next && next.classList && next.classList.contains('dsr-bilingual-tr') && next.getAttribute('data-dsr-for') === id) {
              next.textContent = map[id];
              return;
            }
            const div = document.createElement('div');
            div.className = 'dsr-bilingual-tr';
            div.setAttribute('data-dsr-for', id);
            div.textContent = map[id];
            el.insertAdjacentElement('afterend', div);
          });
        })();
        """.trimIndent()
}
