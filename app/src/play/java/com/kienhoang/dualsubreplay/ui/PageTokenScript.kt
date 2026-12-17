package com.kienhoang.dualsubreplay.ui

/**
 * The Google Play build makes no YouTube proof-of-origin token and never asks YouTube's BotGuard
 * (docs/specs/2026-12-17-play-page-captions-only.md): nothing is installed on the page, and the
 * page-token step of [webPageTranscriptScript] only goes on to the next step.
 */
internal val WEB_PAGE_TOKEN_SCRIPT: String = "false"

internal val PAGE_TOKEN_TRANSCRIPT_FUNCTIONS =
    """
    state.withToken = function(job, target, otherwise) {
      if (job.status === 'working' && otherwise) otherwise();
    };
    """.trim()
