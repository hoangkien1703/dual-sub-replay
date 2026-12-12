package com.kienhoang.dualsubreplay.assistant

import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.AiSubtitleReplyException
import com.kienhoang.dualsubreplay.data.liveAudioRequestBody
import com.kienhoang.dualsubreplay.data.parseAiSubtitleReply
import okhttp3.HttpUrl.Companion.toHttpUrl

/** A piece of a live stream waits at most this long: a later answer is too late to show. */
internal const val LIVE_AUDIO_TIMEOUT_MS = 30_000L

/**
 * Asks Gemini for the lines of one piece of a live stream's sound, sent as a WAV file (GitHub build
 * only, docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). Keys take turns through [pacer] as
 * background requests, shared with subtitle translation; a key that is refused or out of its limit
 * hands the piece to the next key, and a model that is busy, unknown or out of its limit to the next
 * model. A live piece is never asked again after a wait: the next piece is already on its way.
 */
internal class AiLiveAudioCaptioner(
    private val keys: AiSubtitleKeys,
    private val poster: AiHttpPoster,
    private val pacer: AiKeyPacer = AiKeyPacer.Shared,
    private val models: List<String> = AI_SUBTITLE_MODELS,
) {
    /** The lines heard in [wav], timed from its start ([lengthMs] long). Throws [AiSubtitleException]. */
    suspend fun caption(
        wav: ByteArray,
        lengthMs: Long,
    ): AiSubtitlePart {
        val ids = keys.ids()
        if (ids.isEmpty()) throw AiSubtitleException(AiSubtitleProblem.NO_KEY)
        val body = liveAudioRequestBody(wav)
        var failure = AiSubtitleException(AiSubtitleProblem.LIMIT, "Every Gemini key is resting after its limit.")
        for (model in models) {
            try {
                return withEachKey(ids, model, body, lengthMs)
            } catch (problem: AiSubtitleException) {
                if (problem.problem !in NEXT_MODEL) throw problem
                failure = problem
            }
        }
        throw failure
    }

    private suspend fun withEachKey(
        ids: List<String>,
        model: String,
        body: String,
        lengthMs: Long,
    ): AiSubtitlePart {
        val pacedIds = ids.map { "${AiProvider.GEMINI.key}/$it" }
        var lastKeyProblem: AiSubtitleException? = null
        repeat(ids.size) {
            val paced = pacer.take(pacedIds) ?: throw lastKeyProblem ?: AiSubtitleException(AiSubtitleProblem.LIMIT)
            val key = keys.key(ids[pacedIds.indexOf(paced)])
            if (key == null) {
                pacer.rejected(paced)
                return@repeat
            }
            val (code, reply) = post(model, key, body)
            val detail = providerErrorMessage(reply)?.let { redactApiKey(it, key) }
            when (aiSubtitleStatus(code, detail, startMs = 0L)) {
                StatusMeaning.OK -> {
                    pacer.answered(paced)
                    return read(reply, lengthMs)
                }
                StatusMeaning.BAD_KEY -> {
                    pacer.rejected(paced)
                    lastKeyProblem = AiSubtitleException(AiSubtitleProblem.NO_KEY, detail)
                }
                StatusMeaning.LIMITED -> lastKeyProblem = AiSubtitleException(AiSubtitleProblem.LIMIT, detail)
                StatusMeaning.BUSY -> throw AiSubtitleException(AiSubtitleProblem.BUSY, detail ?: "HTTP $code")
                // An unknown model, or one that won't take audio: the next model may.
                else -> throw AiSubtitleException(AiSubtitleProblem.FAILED, detail ?: "HTTP $code")
            }
        }
        throw lastKeyProblem ?: AiSubtitleException(AiSubtitleProblem.LIMIT)
    }

    private suspend fun post(
        model: String,
        key: String,
        body: String,
    ): Pair<Int, String> =
        try {
            poster.post(
                AiHttpPost(
                    url = "$GEMINI_MODELS_URL$model:generateContent".toHttpUrl(),
                    body = body,
                    headers = mapOf("x-goog-api-key" to key),
                    timeoutMs = LIVE_AUDIO_TIMEOUT_MS,
                ),
            )
        } catch (error: AiChatException) {
            when (error.kind) {
                AiErrorKind.TIMEOUT -> throw AiSubtitleException(AiSubtitleProblem.BUSY, error.detail, error)
                AiErrorKind.INVALID_KEY -> throw AiSubtitleException(AiSubtitleProblem.NO_KEY, error.detail, error)
                else -> throw AiSubtitleException(AiSubtitleProblem.NETWORK, error.detail, error)
            }
        }

    private fun read(
        reply: String,
        lengthMs: Long,
    ): AiSubtitlePart =
        try {
            parseAiSubtitleReply(reply, 0L, lengthMs)
        } catch (error: AiSubtitleReplyException) {
            throw AiSubtitleException(if (error.refused) AiSubtitleProblem.REFUSED else AiSubtitleProblem.FAILED, error.message, error)
        }
}

private val NEXT_MODEL = setOf(AiSubtitleProblem.LIMIT, AiSubtitleProblem.BUSY, AiSubtitleProblem.FAILED, AiSubtitleProblem.REFUSED)
