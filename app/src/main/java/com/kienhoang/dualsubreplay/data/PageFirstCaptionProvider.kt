package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select

/**
 * Asks the YouTube page for the transcript and runs [download] (the app's own lookup) at the same
 * time; the first success wins. When the page cannot help, the download's result or error stands,
 * so its messages and the live-subtitle fallback stay as they were; the page keeps watching after
 * that and announces a late transcript on [PageTranscriptSource.lateTranscripts].
 *
 * Without a [download] (the Google Play build, docs/specs/2026-12-17-play-page-captions-only.md)
 * only the page is asked, and when it gives nothing the error says why the page could not.
 */
internal class PageFirstCaptionProvider(
    private val page: PageTranscriptSource,
    private val download: CaptionProvider?,
    private val pageTimeoutMs: Long = PAGE_TRANSCRIPT_TIMEOUT_MS,
) : CaptionProvider {
    override suspend fun fetch(
        videoId: String,
        preferredLanguages: List<String>,
        learningLanguage: String?,
        preferredTrack: String?,
    ): CaptionTrackResult {
        val choice = CaptionLanguageChoice(preferredLanguages, learningLanguage, preferredTrack)
        val download = download ?: return pageOnly(videoId, choice)
        return coroutineScope {
            val fromPage = async { page.transcript(videoId, choice, pageTimeoutMs) }
            val downloaded = async { attempt { download.fetch(videoId, preferredLanguages, learningLanguage, preferredTrack) } }
            select {
                fromPage.onAwait { track ->
                    if (track != null) {
                        downloaded.cancel()
                        track
                    } else {
                        downloaded.await().getOrThrow()
                    }
                }
                downloaded.onAwait { result ->
                    result.getOrNull()?.also { fromPage.cancel() }
                        ?: fromPage.await()
                        ?: result.getOrThrow()
                }
            }
        }
    }

    /** Only the page's transcript; when there is none, an error that says what the page found. */
    private suspend fun pageOnly(
        videoId: String,
        choice: CaptionLanguageChoice,
    ): CaptionTrackResult =
        page.transcript(videoId, choice, pageTimeoutMs) ?: throw pageOnlyFailure(page.problem(videoId))

    /** The download's result or its error, without swallowing cancellation. */
    private suspend fun attempt(block: suspend () -> CaptionTrackResult): Result<CaptionTrackResult> =
        try {
            Result.success(block())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Result.failure(error)
        }
}

/**
 * Why a page-only lookup (the Google Play build) gave no captions: a page that listed no track is
 * a video without captions, so the no-captions card shows; anything else keeps the live-subtitle path.
 */
internal fun pageOnlyFailure(problem: PageTranscriptProblem?): CaptionUnavailableException =
    if (problem == PageTranscriptProblem.NO_TRACKS) {
        NoPublicCaptionsException("The YouTube page lists no caption track for this video.")
    } else {
        CaptionUnavailableException(
            "The YouTube page has not loaded this video's captions yet" +
                (problem?.let { " (${it.name.lowercase()})" } ?: "") + ".",
        )
    }
