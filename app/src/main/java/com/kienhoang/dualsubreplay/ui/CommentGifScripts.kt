package com.kienhoang.dualsubreplay.ui

internal const val COMMENT_GIFS_STATE_KEY = "__dualSubCommentGifs"
internal const val COMMENT_GIF_ATTRIBUTE = "data-dualsub-gif"
internal const val COMMENT_GIF_MESSAGE_ATTRIBUTE = "data-dualsub-gif-message"

/** Comment GIFs the page remembers (newest kept), across the comment sheets of a few videos. */
internal const val MAX_COMMENT_GIFS = 200

/**
 * Shows GIF comments on m.youtube.com, which only YouTube's own apps draw: the mobile site writes
 * the reply's "GIFs are not supported on this device" text instead ([spec](docs/specs/2026-12-08-comment-gifs.md)).
 *
 * The comment replies (`/youtubei/v1/next`) already carry each GIF as an animated picture on
 * YouTube's image server (`commentSurfaceEntityPayload.imageAttachmentViewModel`). The script reads
 * a clone of those replies (never changes a request or a reply; a reply without the word
 * `commentImageAttachmentViewModel` is not even parsed), then finds the element that shows the
 * attachment's own `unavailableText`, checks it sits in the comment of the same author and text,
 * hides it and puts the picture after it. Pictures come only from YouTube's image hosts over
 * https. Once the page has read a GIF, it watches for comments drawn later (a sheet opened again)
 * and only looks closer when an added element carries one of those texts. Added at document start (and
 * again when a page finishes loading, where that is unsupported).
 */
internal val WEB_COMMENT_GIFS_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const key = '$COMMENT_GIFS_STATE_KEY';
      if (window[key]) return true;
      const state = window[key] = { gifs: [], ids: {}, texts: {}, next: 0, observer: null, timer: 0 };
      const words = function(value) {
        return String(value || '').replace(/\s+/g, ' ').trim();
      };
      const textOf = function(value) {
        if (!value) return '';
        if (typeof value === 'string') return words(value);
        if (typeof value.content === 'string') return words(value.content);
        if (typeof value.simpleText === 'string') return words(value.simpleText);
        if (Array.isArray(value.runs)) return words(value.runs.map(function(run) { return run && run.text || ''; }).join(''));
        return '';
      };
      const imageUrl = function(value) {
        try {
          const url = new URL(String(value));
          const urlHost = url.hostname.toLowerCase().replace(/\.$/, '');
          if (url.protocol !== 'https:') return null;
          return urlHost === 'ytimg.com' || urlHost.endsWith('.ytimg.com') || urlHost.endsWith('.ggpht.com') ||
            urlHost.endsWith('.googleusercontent.com') ? url.href : null;
        } catch (_) {
          return null;
        }
      };
      // The smallest picture at least 320 px wide, else the widest one.
      state.pickSource = function(view) {
        const sources = view && view.image && Array.isArray(view.image.sources) ? view.image.sources : [];
        const usable = sources.map(function(source) {
          const url = source && imageUrl(source.url);
          return url ? { url: url, width: Number(source.width) || 0, height: Number(source.height) || 0 } : null;
        }).filter(Boolean);
        if (!usable.length) return null;
        const bigEnough = usable.filter(function(source) { return source.width >= 320; })
          .sort(function(a, b) { return a.width - b.width; });
        return bigEnough[0] || usable.sort(function(a, b) { return b.width - a.width; })[0];
      };
      state.read = function(reply) {
        const updates = reply && reply.frameworkUpdates && reply.frameworkUpdates.entityBatchUpdate;
        const mutations = updates && Array.isArray(updates.mutations) ? updates.mutations : [];
        const comments = {};
        const surfaces = {};
        let found = 0;
        mutations.forEach(function(mutation) {
          const payload = mutation && mutation.payload;
          if (!payload) return;
          const comment = payload.commentEntityPayload;
          if (comment) comments[mutation.entityKey || comment.key] = comment;
          const surface = payload.commentSurfaceEntityPayload;
          const view = surface && surface.imageAttachmentViewModel &&
            surface.imageAttachmentViewModel.commentImageAttachmentViewModel;
          if (view) {
            surfaces[mutation.entityKey || surface.key] = view;
            found++;
          }
        });
        if (!found) return 0;
        // A comment's view model names its comment and its surface (where the attachment is).
        const links = {};
        const walk = function(value, depth) {
          if (!value || typeof value !== 'object' || depth > 60) return;
          if (Array.isArray(value)) {
            for (let i = 0; i < value.length; i++) walk(value[i], depth + 1);
            return;
          }
          if (typeof value.commentSurfaceKey === 'string' && typeof value.commentKey === 'string') {
            links[value.commentSurfaceKey] = value.commentKey;
          }
          Object.keys(value).forEach(function(name) {
            if (name !== 'frameworkUpdates') walk(value[name], depth + 1);
          });
        };
        walk(reply, 0);
        let added = 0;
        Object.keys(surfaces).forEach(function(surfaceKey) {
          const view = surfaces[surfaceKey];
          const source = state.pickSource(view);
          const unavailable = textOf(view.unavailableText);
          if (!source || !unavailable) return;
          const comment = comments[links[surfaceKey]] || null;
          const author = comment && comment.author ? words(comment.author.displayName) : '';
          const content = comment && comment.properties ? textOf(comment.properties.content).slice(0, 30) : '';
          const id = source.url + '|' + author;
          if (state.ids[id]) return;
          const label = view.rendererContext && view.rendererContext.accessibilityContext &&
            typeof view.rendererContext.accessibilityContext.label === 'string' ? view.rendererContext.accessibilityContext.label : '';
          const gif = { id: String(state.next++), url: source.url, width: source.width, height: source.height,
            unavailable: unavailable, author: author, content: content, label: label };
          state.ids[id] = gif.id;
          state.texts[unavailable] = true;
          state.gifs.push(gif);
          added++;
        });
        while (state.gifs.length > $MAX_COMMENT_GIFS) {
          const old = state.gifs.shift();
          delete state.ids[old.url + '|' + old.author];
        }
        if (added) {
          state.watch();
          state.soon();
        }
        return added;
      };
      state.readText = function(text) {
        if (typeof text !== 'string' || text.indexOf('commentImageAttachmentViewModel') < 0) return;
        try {
          state.read(JSON.parse(text));
        } catch (_) {}
      };
      state.shown = function() {
        const shown = {};
        document.querySelectorAll('img[$COMMENT_GIF_ATTRIBUTE]').forEach(function(image) {
          shown[image.getAttribute('$COMMENT_GIF_ATTRIBUTE')] = true;
        });
        return shown;
      };
      state.waiting = function() {
        const shown = state.shown();
        return state.gifs.filter(function(gif) { return !shown[gif.id]; });
      };
      state.show = function(element, gif) {
        const image = document.createElement('img');
        image.setAttribute('$COMMENT_GIF_ATTRIBUTE', gif.id);
        image.alt = gif.label;
        image.decoding = 'async';
        image.style.cssText = 'display:block;width:auto;height:auto;max-width:min(100%,240px);max-height:240px;' +
          'margin:6px 0;border-radius:8px;';
        if (gif.width > 0 && gif.height > 0) image.style.aspectRatio = gif.width + ' / ' + gif.height;
        image.addEventListener('error', function() {
          // The picture did not load: YouTube's own text comes back.
          image.remove();
          element.style.display = element.getAttribute('$COMMENT_GIF_MESSAGE_ATTRIBUTE') || '';
          element.removeAttribute('$COMMENT_GIF_MESSAGE_ATTRIBUTE');
        });
        element.setAttribute('$COMMENT_GIF_MESSAGE_ATTRIBUTE', element.style.display || '');
        element.style.display = 'none';
        element.parentNode.insertBefore(image, element.nextSibling);
        image.src = gif.url;
      };
      state.place = function() {
        state.timer = 0;
        const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
        if (window.location.protocol !== 'https:' ||
            !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return 0;
        const waiting = state.waiting();
        if (!waiting.length || !document.body) return 0;
        const texts = {};
        waiting.forEach(function(gif) { texts[gif.unavailable] = true; });
        const messages = [];
        const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
        let node;
        while ((node = walker.nextNode())) {
          const element = node.parentElement;
          if (!element || !texts[words(node.nodeValue)] || element.hasAttribute('$COMMENT_GIF_MESSAGE_ATTRIBUTE')) continue;
          if (messages.indexOf(element) < 0) messages.push(element);
        }
        let placed = 0;
        messages.forEach(function(element) {
          const message = words(element.textContent);
          const fits = function(gif, shown) {
            return !gif.taken && gif.unavailable === message && gif.author && shown.indexOf(gif.author) >= 0 &&
              (!gif.content || shown.indexOf(gif.content) >= 0);
          };
          let gif = null;
          let container = element;
          for (let level = 0; level < 12 && !gif; level++) {
            container = container.parentElement;
            if (!container || container === document.body) break;
            // Never look past this comment: stop once the box holds another GIF message.
            const others = messages.filter(function(other) { return other !== element && container.contains(other); });
            if (others.length || container.querySelector('[$COMMENT_GIF_MESSAGE_ATTRIBUTE]')) break;
            const shown = words(container.textContent);
            gif = waiting.find(function(item) { return fits(item, shown); }) || null;
          }
          // A GIF whose comment the reply did not name goes to the first message with its text.
          if (!gif) gif = waiting.find(function(item) { return !item.taken && !item.author && item.unavailable === message; }) || null;
          if (!gif) return;
          gif.taken = true;
          state.show(element, gif);
          placed++;
        });
        waiting.forEach(function(gif) { delete gif.taken; });
        return placed;
      };
      state.soon = function() {
        if (!state.timer) state.timer = setTimeout(state.place, 250);
      };
      state.watch = function() {
        if (state.observer || typeof MutationObserver !== 'function') return;
        // Comment sheets are drawn again each time they open, so this keeps watching; it only
        // looks closer when an added element carries the text of a GIF it read.
        state.observer = new MutationObserver(function(changes) {
          if (state.timer) return;
          const texts = Object.keys(state.texts);
          for (let i = 0; i < changes.length; i++) {
            const added = changes[i].addedNodes;
            for (let j = 0; j < added.length; j++) {
              const text = added[j].textContent || '';
              if (text && texts.some(function(item) { return text.indexOf(item) >= 0; })) {
                state.soon();
                return;
              }
            }
          }
        });
        state.observer.observe(document.documentElement || document, { childList: true, subtree: true });
      };
      state.comments = function(value) {
        try {
          const url = new URL(String(value), window.location.href);
          const urlHost = url.hostname.toLowerCase().replace(/\.$/, '');
          return url.protocol === 'https:' && (urlHost === 'youtube.com' || urlHost.endsWith('.youtube.com')) &&
            url.pathname === '/youtubei/v1/next';
        } catch (_) {
          return false;
        }
      };
      try {
        const open = XMLHttpRequest.prototype.open;
        const send = XMLHttpRequest.prototype.send;
        XMLHttpRequest.prototype.open = function(method, address) {
          this.__dualSubComments = state.comments(address);
          return open.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function() {
          const request = this;
          if (request.__dualSubComments) {
            request.addEventListener('load', function() {
              try {
                if (request.status < 200 || request.status >= 300) return;
                const type = request.responseType;
                if (type === '' || type === 'text') state.readText(request.responseText);
                else if (type === 'json' && request.response) state.read(request.response);
              } catch (_) {}
            });
          }
          return send.apply(this, arguments);
        };
      } catch (_) {}
      try {
        const pageFetch = window.fetch;
        if (typeof pageFetch === 'function') {
          window.fetch = function(input) {
            const reply = pageFetch.apply(window, arguments);
            try {
              if (state.comments(input && typeof input === 'object' && 'url' in input ? input.url : input)) {
                reply.then(function(response) {
                  if (response && response.ok) response.clone().text().then(state.readText, function() {});
                }, function() {});
              }
            } catch (_) {}
            return reply;
          };
        }
      } catch (_) {}
      try {
        if (window.ytInitialData) state.read(window.ytInitialData);
      } catch (_) {}
      return true;
    })();
    """.trimIndent()
