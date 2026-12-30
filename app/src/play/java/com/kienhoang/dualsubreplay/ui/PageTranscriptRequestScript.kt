package com.kienhoang.dualsubreplay.ui

/**
 * The Google Play build never calls YouTube's private endpoints itself
 * (docs/specs/2026-12-17-play-page-captions-only.md): nothing is installed on the page, and
 * [webPageTranscriptScript] goes straight on to YouTube's own transcript panel.
 */
internal val WEB_PAGE_TRANSCRIPT_REQUEST_SCRIPT: String = "false"

internal val PAGE_TRANSCRIPT_REQUEST_FUNCTIONS = "state.askTranscript = function() { return false; };"
