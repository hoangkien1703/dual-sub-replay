package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.MAX_PAGE_TRANSCRIPT_LENGTH

// GitHub builds only: the Google Play build never calls YouTube's private endpoints
// (docs/specs/2026-12-17-play-page-captions-only.md).

internal const val PAGE_TRANSCRIPT_REQUEST_STATE_KEY = "__dualSubTranscriptRequestV1"

/** How long the job waits for the transcript request before it also looks for the panel's button. */
internal const val PAGE_TRANSCRIPT_REQUEST_WAIT_MS = 8_000

/**
 * Installs `window.__dualSubTranscriptRequestV1.ask(videoId, trackId)` on a YouTube page: the
 * lines of YouTube's transcript panel, asked for by the page itself with the request its desktop
 * "Show transcript" button sends (`/youtubei/v1/get_panel`). It needs no caption address and no
 * proof-of-origin token, so it can work when YouTube answers every caption request with nothing
 * (docs/specs/2026-12-29-transcript-when-captions-come-back-empty.md).
 *
 * The request names its track by YouTube's own id (`vssId`: `.ja` creator-written, `a.ja`
 * auto-generated), because the reply on the phone page doesn't say which track it holds. YouTube
 * answers an unknown id with the video's default track, so only an id from the page's own track
 * list may be asked for, and an empty id asks for that default. Fails with a short fixed code (see [PAGE_TRANSCRIPT_REQUEST_CODES]).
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
      // NaN for anything that is not a time: Number('') and Number(null) are 0, the video's start.
      const seconds = function(value) {
        return typeof value === 'number' || (typeof value === 'string' && /^\d+(\.\d+)?$/.test(value)) ? Number(value) : NaN;
      };
      const stamp = function(value) {
        const text = String(value || '').trim();
        if (!/^\d+([:.]\d{2}){1,2}$/.test(text)) return NaN;
        return text.split(/[:.]/).reduce(function(total, part) { return total * 60 + Number(part); }, 0);
      };
      const lines = function(reply) {
        const found = [];
        let untimed = 0;
        const walk = function(node, start, depth) {
          if (!node || typeof node !== 'object' || depth > 60) return;
          const command = node.onTap && node.onTap.innertubeCommand;
          if (command && command.watchEndpoint) start = seconds(command.watchEndpoint.startTimeSeconds);
          const segment = node.transcriptSegmentViewModel;
          if (segment) {
            const at = start >= 0 ? start : stamp(textOf(segment.timestamp));
            const text = textOf(segment.simpleText || segment.snippet || segment.text).replace(/\s+/g, ' ').trim();
            // A line without a time is left out: at 0:00 it would play at the wrong moment.
            if (text && at >= 0) found.push({ startMs: Math.round(at * 1000), text: text });
            else if (text) untimed++;
            return;
          }
          Object.keys(node).forEach(function(name) { walk(node[name], start, depth + 1); });
        };
        walk(reply && reply.content, NaN, 0);
        if (!found.length) throw new Error(untimed ? 'no-times' : 'empty');
        return found;
      };
      // JSON.parse quotes the text it can't read in its message, so that message is never passed on.
      const parse = function(text) {
        try { return JSON.parse(text); } catch (_) { throw new Error('unreadable'); }
      };
      state.ask = function(videoId, trackId) {
        if (typeof videoId !== 'string' || !/^[A-Za-z0-9_-]{11}$/.test(videoId)) return Promise.reject(new Error('bad-video'));
        if (typeof trackId !== 'string' || !/^[ -~]{0,100}$/.test(trackId)) return Promise.reject(new Error('no-track'));
        const context = config('INNERTUBE_CONTEXT');
        if (!context) return Promise.reject(new Error('no-context'));
        const headers = { 'content-type': 'application/json' };
        const visitor = config('VISITOR_DATA');
        if (visitor) headers['x-goog-visitor-id'] = String(visitor);
        // YouTube's own request, as its page writes it: field 149 holds the video id, the panel's kind and the track.
        const wanted = '\x0a\x0b' + videoId + '\x18\x04' + (trackId ? '\x32' + String.fromCharCode(trackId.length) + trackId : '');
        const params = btoa('\xaa\x09' + String.fromCharCode(wanted.length) + wanted);
        return fetch('/youtubei/v1/get_panel?prettyPrint=false', {
          method: 'POST',
          credentials: 'include',
          headers: headers,
          body: JSON.stringify({
            context: context,
            panelId: 'PAmodern_transcript_view',
            params: params
          })
        }).then(function(response) {
          if (!response.ok) throw new Error('http-' + response.status);
          return response.text();
        }).then(function(text) {
          if (text.length > $MAX_PAGE_TRANSCRIPT_LENGTH) throw new Error('too-large');
          return lines(parse(text));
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
    state.askTranscript = function(job, target) {
      if (job.status !== 'working') return false;
      if (job.request) return job.request === 'asked' && Date.now() - job.requested < $PAGE_TRANSCRIPT_REQUEST_WAIT_MS;
      const page = window['$PAGE_TRANSCRIPT_REQUEST_STATE_KEY'];
      if (!page || typeof page.ask !== 'function') {
        job.request = 'not-ready';
        return false;
      }
      // A listed track without an id: the answer could be another track's, so the page doesn't ask. When the page
      // lists no track at all (panelOnly), any track helps and the app finds its language in the lines.
      if (!target.panelOnly && !target.trackId) {
        job.request = 'no-track';
        return false;
      }
      job.request = 'asked';
      job.requested = Date.now();
      job.step = 'transcript-request';
      page.ask(target.videoId, target.panelOnly ? '' : target.trackId).then(function(lines) {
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
        // Only the script's own codes: a browser's error message can quote what YouTube sent.
        const code = String((error && error.message) || '');
        job.request = /^(?:$PAGE_TRANSCRIPT_REQUEST_CODES)$/.test(code) ? code : 'no-answer';
      });
      return true;
    };
    """.trim()
