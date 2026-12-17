package com.kienhoang.dualsubreplay.data

/**
 * The Google Play build has no caption download of its own (docs/specs/2026-12-17-play-page-captions-only.md):
 * it never reads YouTube's watch page or asks YouTube's private player endpoint, so captions come only
 * from what YouTube's own player in the page loads (`PageTranscriptSource`).
 */
internal fun youTubeCaptionDownload(): CaptionProvider? = null
