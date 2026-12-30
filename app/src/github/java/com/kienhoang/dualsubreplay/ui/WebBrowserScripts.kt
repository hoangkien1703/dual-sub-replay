package com.kienhoang.dualsubreplay.ui

import org.json.JSONObject

internal const val WEB_BROWSER_BRIDGE_NAME = "DualSubWebBridge"

/**
 * Tier 1 + Tier 2 HTML5 video subtitle hook for general websites:
 * - Intercepts `.vtt`, `.srt`, `.ttml`, `.dfxp`, `.ass`, `.ssa` responses (and extensionless `WEBVTT`/`-->`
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

      const SUB_RE = /\.(vtt|srt|ttml|dfxp|ass|ssa)(\?|#|${'$'})/i;
      const SUB_CT_RE = /(text\/vtt|application\/ttml|subrip|text\/srt|(?:text\/(?:x-)?|application\/x-)(?:ssa|ass)\b)/i;
      const PREVIEW_CUE = /^\S+#xywh=(?:pixel:)?\d+,\d+,\d+,\d+$/i;
      const isDialogue = c => c && c.text && !PREVIEW_CUE.test(String(c.text).trim());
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
        return /^\[(?:Script Info|Events)\]/i.test(head) || head.startsWith('WEBVTT') ||
          /\d{1,2}:\d{2}[.,]\d{3}\s*-->\s*\d{1,2}:\d{2}/.test(head) || head.indexOf('<tt') !== -1;
      };

      const seenUrls = new Set();
      const sendPayload = function(url, text) {
        if (!text || text.length < 10) return;
        const key = String(url || '') + ':' + text.length;
        if (seenUrls.has(key)) return;
        seenUrls.add(key);
        const track = Array.from(document.querySelectorAll('track[src]')).find(el => el.src === url);
        const lang = track ? (track.srclang || track.label || '') : '';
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
      const lastCueKeys = new WeakMap();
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
            // Streaming players add and drop cues while playing, so read the track again only when its list changed.
            const span = cues.length + ':' + cues[0].startTime + ':' + cues[cues.length - 1].startTime;
            if (t.__dsrScanned !== span) {
              t.__dsrScanned = span;
              const out = [];
              for (let j = 0; j < cues.length && j < 4000; j++) {
                const c = cues[j];
                if (isDialogue(c)) out.push({ s: Math.round(c.startTime * 1000), e: Math.round(c.endTime * 1000), t: String(c.text) });
              }
              if (out.length > 0) {
                t.__dsrSent = true;
                hasTrackCues = true;
                const name = [t.kind, t.label, t.id].join(':');
                try { bridge.onTextTrackCues(t.language || t.label || '', JSON.stringify(out), name); } catch (_) {}
              }
            }
            if (t.__dsrSent) foundTrack = true;
          }
          const active = t.activeCues;
          if (active && active.length > 0) {
            const parts = [];
            let sMs = 0, eMs = 0;
            for (let k = 0; k < active.length; k++) {
              const c = active[k];
              if (isDialogue(c)) {
                parts.push(String(c.text));
                if (parts.length === 1) { sMs = Math.round(c.startTime * 1000); eMs = Math.round(c.endTime * 1000); }
              }
            }
            if (!parts.length) continue;
            foundTrack = true;
            hasTrackCues = true;
            const joined = parts.join(' ').replace(/\s+/g, ' ').trim();
            const key = (t.language || t.label || '') + ':' + sMs + ':' + joined;
            if (joined && key !== lastCueKeys.get(t)) {
              lastCueKeys.set(t, key);
              try { bridge.onActiveCue(sMs, eMs, joined, t.language || t.label || ''); } catch (_) {}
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

      window.__dsrResumePoint = function(ms) {
        const v = boundVideo || pickVideo();
        if (!v || !v.paused || v.currentTime > 1 || !Number.isFinite(v.duration)) return;
        if (ms > 0 && ms < v.duration * 1000 - 1500) v.currentTime = ms / 1000;
      };
      // evaluateJavascript runs in the main frame. Route only playback commands to
      // a direct HTTPS player frame when its video is inaccessible from this document.
      let embeddedPlayer = null;
      window.addEventListener('message', function(event) {
        if (event.data === 'dsr-video-ready' && event.origin.startsWith('https://')) {
          const frame = Array.from(document.querySelectorAll('iframe')).find(f => f.contentWindow === event.source);
          if (frame) embeddedPlayer = { frame: frame, origin: event.origin };
          return;
        }
        if (window === window.parent || event.source !== window.parent || !boundVideo) return;
        const msg = event.data;
        if (!msg || msg.type !== 'dsr-playback') return;
        if (typeof msg.pause === 'boolean') window.__dsrStudyPause(msg.pause);
        else if (Number.isFinite(msg.seek) && msg.seek >= 0) window.__dsrSeekVideo(msg.seek);
      });
      const forwardPlayback = function(command) {
        if (!embeddedPlayer || !embeddedPlayer.frame.isConnected) return;
        embeddedPlayer.frame.contentWindow.postMessage({ type: 'dsr-playback', ...command }, embeddedPlayer.origin);
      };
      window.__dsrStudyPause = function(paused) {
        const v = boundVideo || pickVideo();
        if (!v) return forwardPlayback({ pause: paused });
        if (v) { if (paused) v.pause(); else v.play().catch(function() {}); }
      };
      window.__dsrSeekVideo = function(positionMs) {
        const v = boundVideo || pickVideo();
        if (!v) return forwardPlayback({ seek: positionMs });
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
        if (v !== boundVideo && window !== window.parent) {
          // No URL, subtitle, or user data crosses the frame boundary.
          window.parent.postMessage('dsr-video-ready', '*');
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

/** Pauses the page's video, or plays it on. */
internal fun webStudyPauseScript(paused: Boolean): String = "window.__dsrStudyPause?.($paused)"

/** Seeks the active web `<video>` to [positionMs] so tapping a subtitle overlay replays the line. */
internal fun webSeekVideoScript(positionMs: Long): String {
    val safeMs = positionMs.coerceAtLeast(0L)
    return "(function(){ if (window.__dsrSeekVideo) window.__dsrSeekVideo($safeMs); })();"
}

internal fun readerScript(
    run: Int,
    mode: Int,
    scale: Int,
    dark: Boolean,
): String {
    val ink = if (dark) "#e6f2fa" else "#162936"
    val paper = if (dark) "#0d1c28" else "#f7fbff"
    return READER_TEMPLATE
        .replace("__RUN__", run.toString())
        .replace("__MODE__", mode.toString())
        .replace("__SCALE__", scale.toString())
        .replace("__INK__", ink)
        .replace("__PAPER__", paper)
}

private val READER_TEMPLATE =
    """
    (function() {
      const bridge = window.$WEB_BROWSER_BRIDGE_NAME;
      if (!bridge || !document.body) return false;
      if (window.__dsrBilingual?.stop) window.__dsrBilingual.stop();
      const run = __RUN__;
      const mode = __MODE__;
      const records = new Map(), roots = new Set(), dirty = new Set();
      const ignored = 'nav,footer,header,aside,script,style,noscript,form,button,input,textarea,select,pre,code,[contenteditable],[role="textbox"],[role="navigation"],[role="banner"],[aria-hidden="true"],[hidden],[translate="no"],.dsr-bilingual-tr';
      const semantic = 'p,h1,h2,h3,h4,h5,h6,li,blockquote,figcaption,[role="heading"]';
      const candidates = semantic + ',div,span';
      let seq = 0, timer, flushTimer, pending = [];
      const clean = el => (el.innerText || '').replace(/\s+/g,' ').trim();
      function skip(el) {
        for (let node = el; node; node = node.getRootNode().host) {
          if (node.closest(ignored) || node.isContentEditable) return true;
        }
        return el.querySelector(ignored + ',video,iframe,' + semantic) ||
          (!el.matches(semantic) && (el.parentElement?.closest(semantic) ||
            el.querySelector('div') || (el.matches('span') && el.parentElement?.matches('div,span') &&
            !el.parentElement.querySelector('div,' + semantic + ',' + ignored))));
      }
      function send() {
        flushTimer = null;
        const batch = pending.splice(0,8);
        if (batch.length) {
          try { bridge.onBilingualBlocks(run, document.documentElement.lang || '', JSON.stringify(batch)); }
          catch (_) { /* The native timeout offers retry if this WebView has detached. */ }
        }
        if (pending.length) flushTimer = setTimeout(send,120);
      }
      const observer = new IntersectionObserver(entries => {
        for (const entry of entries) {
          const el = entry.target;
          if (!entry.isIntersecting || !el.isConnected || skip(el)) continue;
          observer.unobserve(el);
          const text = clean(el);
          if (!/\p{L}/u.test(text) || text.length < 2 || text.length > 48000) continue;
          const id = run + '_' + (++seq);
          el.setAttribute('data-dsr-id',id);
          const parts = [];
          for (let rest = text; rest;) {
            let end = Math.min(rest.length,1000);
            if (end < rest.length) {
              const stop = rest.slice(0,end).search(/[.!?。！？]\s*[^.!?。！？]*$/u);
              if (stop >= 400) end = stop + 1;
              else if (rest.lastIndexOf(' ',end) > 400) end = rest.lastIndexOf(' ',end);
              if (/[\uD800-\uDBFF]/.test(rest[end-1])) end--;
            }
            pending.push({id:id+'_'+parts.length,text:rest.slice(0,end)});
            parts.push('');
            rest = rest.slice(end).trimStart();
          }
          records.set(id,{el,text,parts});
        }
        if (pending.length && !flushTimer) flushTimer = setTimeout(send,90);
      },{rootMargin:'240px 0px'});
      function clear(record) {
        const el = record.el;
        record.tr?.remove();
        el.removeAttribute('data-dsr-id');
        el.classList.remove('dsr-original');
        observer.unobserve(el);
      }
      function watch(el) {
        if (el.shadowRoot) attach(el.shadowRoot);
        if (!el.matches(candidates) || el.hasAttribute('data-dsr-id') || skip(el)) return;
        observer.observe(el);
      }
      function update() {
        timer = null;
        for (const [id,r] of records) {
          if (!r.el.isConnected || (r.tr && !r.tr.isConnected) || (dirty.has(r.el) && (skip(r.el) || clean(r.el) !== r.text))) {
            clear(r);
            records.delete(id);
          }
        }
        for (const node of dirty) {
          if (!node.isConnected) continue;
          if (node.nodeType === 1) watch(node);
          if (node.nodeType === 11 || node === document.body || !node.hasAttribute('data-dsr-id'))
            node.querySelectorAll('*').forEach(watch);
        }
        dirty.clear();
      }
      const changes = new MutationObserver(list => {
        for (const m of list) {
          const parent = m.target.nodeType === 1 ? m.target : m.target.parentElement;
          if (parent?.closest('.dsr-bilingual-tr')) continue;
          const nodes = [...m.addedNodes,...m.removedNodes];
          if (nodes.length && nodes.every(n=>n.classList?.contains('dsr-bilingual-tr'))) {
              // A framework may reconcile the DOM and remove the translation only.
              // Reveal the source immediately without fighting it in a reinsertion loop.
              for (const n of m.removedNodes) {
                const id = n.getAttribute('data-dsr-for');
                const record = records.get(id);
                if (record && record.tr === n && !n.isConnected) {
                  clear(record);
                  records.delete(id);
                }
              }
              continue;
            }
          const block = parent?.closest('[data-dsr-id]');
          if (block) dirty.add(block);
          for (const node of m.addedNodes) if (node.nodeType === 1) dirty.add(node);
          if (!block && parent && parent !== document.body && (m.type === 'characterData' || nodes.some(n=>n.nodeType===3))) dirty.add(parent);
        }
        if (!timer) timer = setTimeout(update,180);
      });
      function attach(root) {
        if (roots.has(root)) return;
        roots.add(root);
        const style = document.createElement('style');
        style.className = 'dsr-reader-style';
        style.textContent = '.dsr-bilingual-tr{display:block;opacity:.9;font-size:.95em;line-height:1.55;margin:.3em 0 .8em;padding-inline-start:.65em;border-inline-start:2px solid #8099a8;font-weight:400;font-style:normal;overflow-wrap:anywhere}' +
          (mode === 1 ? '.dsr-original{display:none!important}' : '') +
          (mode === 2 ? '.dsr-original,.dsr-bilingual-tr{font:normal __SCALE__%/1.65 sans-serif!important;max-width:65ch!important;text-align:start!important;padding:.45em!important;color:__INK__!important;background:__PAPER__!important}' : '') +
          '@media(prefers-reduced-motion:no-preference){.dsr-bilingual-tr{animation:dsrShow .15s ease-out}@keyframes dsrShow{from{opacity:0}}}';
        (root === document.body ? document.head : root).appendChild(style);
        root.addEventListener('click',wordClickHandler,false);
        changes.observe(root,{subtree:true,childList:true,characterData:true});
        dirty.add(root);
      }
      const wordClickHandler = function(ev) {
            if (!ev || ev.defaultPrevented || !window.getSelection().isCollapsed) return;
            const target = ev.composedPath()[0];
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
      attach(document.body);
      update();
      window.__dsrBilingual = {
        apply: function(map) {
          let rendered = 0;
          for (const [key,value] of Object.entries(map)) {
            const index = key.lastIndexOf('_'), id = key.slice(0,index);
            const r = records.get(id);
            if (!r || !r.el.isConnected || r.tr || clean(r.el)!==r.text || skip(r.el)) continue;
            r.parts[Number(key.slice(index+1))] = value;
            if (!r.parts.every(Boolean)) continue;
            const tr = document.createElement('div');
            tr.className = 'dsr-bilingual-tr';
            tr.setAttribute('data-dsr-for',id);
            tr.dir = 'auto';
            tr.textContent = r.parts.join(' ');
            const before = r.el.getBoundingClientRect().bottom;
            r.el.insertAdjacentElement('afterend',tr);
            r.el.classList.add('dsr-original');
            if (before < 0) window.scrollBy(0,tr.getBoundingClientRect().bottom-before);
            r.tr = tr;
            rendered++;
          }
          return rendered;
        },
        stop: function() {
          clearTimeout(timer);
          clearTimeout(flushTimer);
          observer.disconnect();
          changes.disconnect();
          records.forEach(clear);
          roots.forEach(root=>{
            root.removeEventListener('click',wordClickHandler,false);
            (root === document.body ? document.head : root).querySelectorAll('.dsr-reader-style').forEach(s=>s.remove());
          });
          delete window.__dsrBilingual;
        }
      };
      return true;
    })();
    """.trimIndent()

internal const val WEB_BILINGUAL_READER_DISABLE_SCRIPT =
    "(function(){ if (window.__dsrBilingual?.stop) window.__dsrBilingual.stop(); })();"

internal fun applyBilingualTranslationsScript(translations: Map<String, String>): String {
    val payload = JSONObject()
    translations.forEach { (id, text) -> payload.put(id, text) }
    val json = JSONObject.quote(payload.toString())
    return "window.__dsrBilingual?.apply(JSON.parse($json))"
}
