package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.MAX_PAGE_TRANSCRIPT_LENGTH

// GitHub builds only: the Google Play build never calls YouTube's private endpoints
// (docs/specs/2026-12-17-play-page-captions-only.md).

internal const val PAGE_TRANSCRIPT_REQUEST_STATE_KEY = "__dualSubTranscriptRequestV1"

/** How long the job waits for the transcript request before it also looks for the panel's button. */
internal const val PAGE_TRANSCRIPT_REQUEST_WAIT_MS = 8_000

/**
 * Languages the request reliably gets by naming them as its interface language, each seen on
 * YouTube's phone page (2026-12-29). For others YouTube answers with an error, or could show the
 * video's default track instead.
 */
private const val PAGE_TRANSCRIPT_REQUEST_LANGUAGES =
    "ar bg bn ca cs da de el en es et fa fi fil fr gl he hi hr hu hy id it iw ja ko lt lv mn mr my ne nl pl pt ro ru sl sr sv " +
        "th tr uk ur uz vi zh"

/**
 * Installs `window.__dualSubTranscriptRequestV1.ask(videoId, language)` on a YouTube page: the
 * lines of YouTube's transcript panel, asked for by the page itself with the request its desktop
 * "Show transcript" button sends (`/youtubei/v1/get_panel`). It needs no caption address and no
 * proof-of-origin token, so it can work when YouTube answers every caption request with nothing
 * (docs/specs/2026-12-29-transcript-when-captions-come-back-empty.md).
 *
 * The reply doesn't name its track. YouTube shows the one in the interface language of the request,
 * else the video's default, so `language` is sent as that. Fails with a short code.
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
      state.ask = function(videoId, language) {
        if (typeof videoId !== 'string' || !/^[A-Za-z0-9_-]{11}$/.test(videoId)) return Promise.reject(new Error('bad-video'));
        const context = config('INNERTUBE_CONTEXT');
        if (!context) return Promise.reject(new Error('no-context'));
        const client = Object.assign({}, context.client, language ? { hl: language } : {});
        const headers = { 'content-type': 'application/json' };
        const visitor = config('VISITOR_DATA');
        if (visitor) headers['x-goog-visitor-id'] = String(visitor);
        // YouTube's own request, as its page writes it: field 149 holds the video id and the panel's kind.
        const params = btoa('\xaa\x09\x0f\x0a\x0b' + videoId + '\x18\x04');
        return fetch('/youtubei/v1/get_panel?prettyPrint=false', {
          method: 'POST',
          credentials: 'include',
          headers: headers,
          body: JSON.stringify({
            context: Object.assign({}, context, { client: client }),
            panelId: 'PAmodern_transcript_view',
            params: params
          })
        }).then(function(response) {
          if (!response.ok) throw new Error('http-' + response.status);
          return response.text();
        }).then(function(text) {
          if (text.length > $MAX_PAGE_TRANSCRIPT_LENGTH) throw new Error('too-large');
          return lines(JSON.parse(text));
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
    // The language to ask for, '' for the video's only one, or null when the answer could be another track's.
    state.requestLanguage = function(target) {
      if (target.panelOnly) return '';
      const player = document.getElementById('movie_player');
      const responses = [];
      try { if (player && typeof player.getPlayerResponse === 'function') responses.push(player.getPlayerResponse()); } catch (_) {}
      responses.push(window.ytInitialPlayerResponse || null);
      const response = responses.find(function(item) {
        return item && item.captions && item.videoDetails && item.videoDetails.videoId === target.videoId;
      });
      const renderer = response && response.captions.playerCaptionsTracklistRenderer;
      const tracks = renderer && Array.isArray(renderer.captionTracks) ? renderer.captionTracks : [];
      const codes = tracks.map(function(track) { return String((track && track.languageCode) || ''); });
      if (codes.indexOf(target.languageCode) < 0) return null;
      // Several creator-written tracks of one language (one can be romanized): the answer could be any of them.
      if (tracks.filter(function(track, index) { return codes[index] === target.languageCode && track.kind !== 'asr'; }).length > 1) return null;
      const others = codes.filter(function(code) { return code !== target.languageCode; });
      if (!others.length) return '';
      // Two forms of one language (zh-CN and zh-TW) can't be told apart: YouTube gives one of them for both.
      const base = target.languageCode.split('-')[0];
      if (others.some(function(code) { return code.split('-')[0] === base; })) return null;
      return '$PAGE_TRANSCRIPT_REQUEST_LANGUAGES'.split(' ').indexOf(base) < 0 ? null : target.languageCode;
    };
    state.askTranscript = function(job, target) {
      if (job.status !== 'working') return false;
      if (job.request) return job.request === 'asked' && Date.now() - job.requested < $PAGE_TRANSCRIPT_REQUEST_WAIT_MS;
      const page = window['$PAGE_TRANSCRIPT_REQUEST_STATE_KEY'];
      if (!page || typeof page.ask !== 'function') {
        job.request = 'not-ready';
        return false;
      }
      const language = state.requestLanguage(target);
      if (language === null) {
        job.request = 'unsure-language';
        return false;
      }
      job.request = 'asked';
      job.requested = Date.now();
      job.step = 'transcript-request';
      page.ask(target.videoId, language).then(function(lines) {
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
        job.request = String((error && error.message) || 'no-answer').toLowerCase().replace(/[^a-z0-9-]/g, '-').slice(0, 40);
      });
      return true;
    };
    """.trim()
