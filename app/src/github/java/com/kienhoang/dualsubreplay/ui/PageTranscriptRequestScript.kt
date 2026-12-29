package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.MAX_PAGE_TRANSCRIPT_LENGTH

// GitHub builds only: the Google Play build never calls YouTube's private endpoints
// (docs/specs/2026-12-17-play-page-captions-only.md).

internal const val PAGE_TRANSCRIPT_REQUEST_STATE_KEY = "__dualSubTranscriptRequestV1"

/** How long the job waits for the transcript request before it also looks for the panel's button. */
internal const val PAGE_TRANSCRIPT_REQUEST_WAIT_MS = 8_000

/**
 * Installs `window.__dualSubTranscriptRequestV1.ask(videoId, track, only)` on a YouTube page: the
 * lines of YouTube's transcript panel, asked for by the page itself with the request its desktop
 * "Show transcript" button sends (`/youtubei/v1/get_panel`). It needs no caption address and no
 * proof-of-origin token, so it can work when YouTube answers every caption request with nothing
 * (docs/specs/2026-12-29-transcript-when-captions-come-back-empty.md).
 *
 * YouTube first gives the track it prefers. `track` is the wanted track's name as the page's player
 * lists it; when the panel's language menu has another one selected, the wanted one is asked for
 * with the menu's own continuation. The menu and the player name tracks alike, in the page's
 * language. With `only` (the player lists a single track), or without a name, the first answer is
 * taken when the menu can't tell. Never gives another track's lines: it fails with a short code.
 */
internal val WEB_PAGE_TRANSCRIPT_REQUEST_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const key = '$PAGE_TRANSCRIPT_REQUEST_STATE_KEY';
      if (window[key]) return true;
      const state = window[key] = {};
      const config = function(name) {
        try {
          if (window.ytcfg && typeof window.ytcfg.get === 'function') return window.ytcfg.get(name);
        } catch (_) {}
        return undefined;
      };
      const textOf = function(value) {
        if (typeof value === 'string') return value;
        if (!value || typeof value !== 'object') return '';
        if (Array.isArray(value.runs)) return value.runs.map(function(run) { return (run && run.text) || ''; }).join('');
        return String(value.simpleText || value.content || '');
      };
      const visit = function(node, depth, seen) {
        if (!node || typeof node !== 'object' || depth > 60 || seen(node) === false) return;
        Object.keys(node).forEach(function(name) { visit(node[name], depth + 1, seen); });
      };
      const send = function(request) {
        const context = config('INNERTUBE_CONTEXT');
        if (!context) return Promise.reject(new Error('no-context'));
        const headers = { 'content-type': 'application/json' };
        const visitor = config('VISITOR_DATA');
        if (visitor) headers['x-goog-visitor-id'] = String(visitor);
        return fetch('/youtubei/v1/get_panel?prettyPrint=false', {
          method: 'POST',
          credentials: 'include',
          headers: headers,
          body: JSON.stringify(Object.assign({ context: context }, request))
        }).then(function(response) {
          if (!response.ok) throw new Error('http-' + response.status);
          return response.text();
        }).then(function(text) {
          if (text.length > $MAX_PAGE_TRANSCRIPT_LENGTH) throw new Error('too-large');
          return JSON.parse(text);
        });
      };
      // The panel's language menu: each track's name, whether it is the one shown, and how to ask for it.
      const menu = function(reply) {
        const items = [];
        visit(reply && reply.content, 0, function(node) {
          const item = node.listItemViewModel;
          if (!item || typeof item.isSelected !== 'boolean') return;
          let continuation = null;
          visit(item, 0, function(part) {
            const data = part.reloadContinuationData;
            if (data && typeof data.continuation === 'string') continuation = data.continuation;
          });
          items.push({ name: textOf(item.title).trim(), selected: item.isSelected, continuation: continuation });
          return false;
        });
        return items;
      };
      const stamp = function(value) {
        const parts = String(value || '').trim().split(/[:.]/).map(Number);
        if (!parts.length || parts.some(function(part) { return !Number.isFinite(part); })) return NaN;
        return parts.reduce(function(total, part) { return total * 60 + part; }, 0);
      };
      const lines = function(reply) {
        const found = [];
        const walk = function(node, start, depth) {
          if (!node || typeof node !== 'object' || depth > 60) return;
          const command = node.onTap && node.onTap.innertubeCommand;
          const watch = command && command.watchEndpoint;
          if (watch && Number.isFinite(Number(watch.startTimeSeconds))) start = Number(watch.startTimeSeconds);
          const segment = node.transcriptSegmentViewModel;
          if (segment) {
            const seconds = Number.isFinite(start) ? start : stamp(textOf(segment.timestamp));
            const text = textOf(segment.simpleText || segment.snippet || segment.text).replace(/\s+/g, ' ').trim();
            if (text && seconds >= 0) found.push({ startMs: Math.round(seconds * 1000), text: text });
            return;
          }
          Object.keys(node).forEach(function(name) { walk(node[name], start, depth + 1); });
        };
        walk(reply && reply.content, NaN, 0);
        if (!found.length) throw new Error('empty');
        return found;
      };
      state.ask = function(videoId, track, only) {
        if (typeof videoId !== 'string' || !/^[A-Za-z0-9_-]{11}$/.test(videoId)) return Promise.reject(new Error('bad-video'));
        // YouTube's own request, as its page writes it: field 149 holds the video id and the panel's kind.
        const params = btoa('\xaa\x09\x0f\x0a\x0b' + videoId + '\x18\x04');
        return send({ panelId: 'PAmodern_transcript_view', params: params }).then(function(reply) {
          const items = menu(reply);
          const wanted = track ? items.find(function(item) { return item.name === track; }) : null;
          if (wanted && !wanted.selected) {
            if (!wanted.continuation) throw new Error('no-track');
            return send({ continuation: wanted.continuation }).then(function(other) {
              // Asked for by name: another track shown instead is no answer.
              const shown = menu(other).find(function(item) { return item.selected; });
              if (shown && shown.name !== track) throw new Error('other-track');
              return lines(other);
            });
          }
          const found = lines(reply);
          if (!wanted && track && !(only && items.length < 2)) throw new Error('no-track');
          return found;
        });
      };
      return true;
    })();
    """.trimIndent()

/**
 * The transcript-request step of [webPageTranscriptScript], once per attempt and before anything on
 * the page is pressed: `state.askTranscript` is true while the answer is still worth waiting for. A
 * late answer still finishes the job. The Google Play build's never asks.
 */
internal val PAGE_TRANSCRIPT_REQUEST_FUNCTIONS =
    """
    state.trackName = function(target) {
      const player = document.getElementById('movie_player');
      const responses = [];
      try { if (player && typeof player.getPlayerResponse === 'function') responses.push(player.getPlayerResponse()); } catch (_) {}
      responses.push(window.ytInitialPlayerResponse || null);
      for (let index = 0; index < responses.length; index++) {
        const response = responses[index];
        if (!response || !response.videoDetails || response.videoDetails.videoId !== target.videoId) continue;
        const renderer = response.captions && response.captions.playerCaptionsTracklistRenderer;
        const tracks = renderer && Array.isArray(renderer.captionTracks) ? renderer.captionTracks : [];
        const same = tracks.filter(function(track) {
          return track && track.languageCode === target.languageCode && (track.kind === 'asr') === target.generated;
        });
        const track = same.find(function(item) {
          try { return new URL(String(item.baseUrl), window.location.href).toString() === target.baseUrl; } catch (_) { return false; }
        }) || same[0];
        if (!track) continue;
        const name = track.name || {};
        const text = Array.isArray(name.runs) ? name.runs.map(function(run) { return (run && run.text) || ''; }).join('') : name.simpleText;
        return { name: String(text || '').trim(), only: tracks.length === 1 };
      }
      return null;
    };
    state.askTranscript = function(job, target) {
      if (job.status !== 'working') return false;
      if (job.request) return job.request === 'asked' && Date.now() - job.requested < $PAGE_TRANSCRIPT_REQUEST_WAIT_MS;
      const page = window['$PAGE_TRANSCRIPT_REQUEST_STATE_KEY'];
      if (!page || typeof page.ask !== 'function') {
        job.request = 'not-ready';
        return false;
      }
      // Without the wanted track's name, its lines could be another language's.
      const track = target.panelOnly ? { name: '', only: true } : state.trackName(target);
      if (!track || (!track.name && !track.only)) {
        job.request = 'no-name';
        return false;
      }
      job.request = 'asked';
      job.requested = Date.now();
      job.step = 'transcript-request';
      page.ask(target.videoId, track.name, track.only).then(function(lines) {
        if (job.status !== 'working') return;
        job.request = 'worked';
        state.closePanel(job);
        state.finish(job, {
          text: JSON.stringify({ panelLines: lines }),
          languageCode: target.languageCode,
          generated: target.generated,
          panel: true
        });
      }, function(error) {
        job.request = String((error && error.message) || 'failed').toLowerCase().replace(/[^a-z0-9-]/g, '-').slice(0, 40);
      });
      return true;
    };
    """.trim()
