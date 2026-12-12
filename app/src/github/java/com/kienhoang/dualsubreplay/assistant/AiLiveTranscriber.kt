package com.kienhoang.dualsubreplay.assistant

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit

/*
 * Gemini's live transcription over the Live API (GitHub build only, owner asks 2026-12-12 for a live
 * version, docs/specs/2026-12-11-live-ai-captions-from-page-sound.md): one WebSocket session takes the
 * stream's sound as 16 kHz PCM and answers with interim and finished text about a second later.
 * Sessions last at most 10 minutes, so the reader opens a new one before that.
 */

/** Tried in turn: the name in Google's cookbook, then the one in the Live API's transcription guide. */
internal val LIVE_TRANSCRIBE_MODELS = listOf("gemini-transcribe-live-1", "gemini-3.5-transcribe-live")

/**
 * Gemini Live Translate (owner pick 2026-12-12): hears the sound and answers with what was said and its
 * translation, both as text (and translated speech, which the app doesn't play). Tried in turn, newest first.
 */
internal val LIVE_TRANSLATE_MODELS = listOf("gemini-4-live-translate", "gemini-3.5-live-translate-preview")

private const val LIVE_TRANSCRIBE_URL =
    "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

/** A session is renewed after this long; the Live API ends it at 10 minutes. */
internal const val LIVE_TRANSCRIBE_SESSION_MS = 9 * 60_000L

/** What the live transcription said. */
internal sealed interface LiveTranscriptEvent {
    /** The session is set up: sound can go. */
    data object Ready : LiveTranscriptEvent

    /** Its best guess at what is being said now; it may still change. */
    data class Interim(
        val text: String,
    ) : LiveTranscriptEvent

    /** Finished text (in Smart mode the whole turn so far), with the detected BCP-47 [languageCode] when present. */
    data class Final(
        val text: String,
        val languageCode: String? = null,
    ) : LiveTranscriptEvent

    /** Live Translate: the next words heard (or all so far). */
    data class Heard(
        val text: String,
    ) : LiveTranscriptEvent

    /** Live Translate: the next words of the translation (or all so far). */
    data class Translated(
        val text: String,
    ) : LiveTranscriptEvent

    /** The speaker finished a turn: the next text starts a new line. */
    data object TurnDone : LiveTranscriptEvent

    /** The server will end the session soon: open a new one. */
    data object GoingAway : LiveTranscriptEvent

    /** The session ended; [problem] says why, or null when it was closed on purpose. */
    data class Closed(
        val problem: AiSubtitleProblem?,
        val detail: String? = null,
    ) : LiveTranscriptEvent
}

/** The first message: the model, text only, and transcription of the sound (with language hints, if any). */
internal fun liveTranscribeSetup(
    model: String,
    languages: List<String> = emptyList(),
): String =
    JSONObject()
        .put(
            "setup",
            JSONObject()
                .put("model", "models/$model")
                .put("generationConfig", JSONObject().put("responseModalities", JSONArray(listOf("TEXT"))))
                .put("inputAudioTranscription", JSONObject().put("languageCodes", JSONArray(languages))),
        ).toString()

/**
 * Live Translate's first message: speech out (the only kind it gives; the app ignores it), what was heard
 * and the translation as text, into [target]; speech already in [target] is repeated, so it still shows.
 * Top-level (`nested = false`) matches `BidiGenerateContentSetup` and is tried first; `nested = true` puts
 * the switches inside `generationConfig` as a fallback.
 */
internal fun liveTranslateSetup(
    model: String,
    target: String,
    nested: Boolean = false,
): String {
    val generation =
        JSONObject()
            .put("responseModalities", JSONArray(listOf("AUDIO")))
            .put("translationConfig", JSONObject().put("targetLanguageCode", target).put("echoTargetLanguage", true))
    val setup = JSONObject().put("model", "models/$model").put("generationConfig", generation)
    val transcripts = if (nested) generation else setup
    transcripts.put("inputAudioTranscription", JSONObject()).put("outputAudioTranscription", JSONObject())
    return JSONObject().put("setup", setup).toString()
}

/** One piece of sound: little-endian 16-bit mono PCM at 16 kHz. */
internal fun liveTranscribeAudio(pcm: ByteArray): String =
    JSONObject()
        .put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject().put("data", Base64.getEncoder().encodeToString(pcm)).put("mimeType", "audio/pcm;rate=16000"),
            ),
        ).toString()

/** Hybrid VAD end-of-utterance prompt so the server finalizes the current turn right away on a short pause. */
internal fun liveTranscribeAudioStreamEnd(): String =
    JSONObject()
        .put("realtimeInput", JSONObject().put("audioStreamEnd", true))
        .toString()

/**
 * The events in one server message; none for a message it doesn't know. With [translating] (Live
 * Translate), heard and translated text come as [LiveTranscriptEvent.Heard] and [LiveTranscriptEvent.Translated].
 */
internal fun parseLiveTranscribeMessage(
    text: String,
    translating: Boolean = false,
): List<LiveTranscriptEvent> {
    val root =
        try {
            JSONObject(text)
        } catch (_: JSONException) {
            return emptyList()
        }
    val events = mutableListOf<LiveTranscriptEvent>()
    if (root.has("setupComplete")) events += LiveTranscriptEvent.Ready
    root.optJSONObject("serverContent")?.let { content ->
        content
            .optJSONObject("interimInputTranscription")
            ?.optString("text")
            ?.takeIf(String::isNotBlank)
            ?.let { events += LiveTranscriptEvent.Interim(it) }
        // Live Translate's pieces keep their spaces, so they are taken as they come.
        content.optJSONObject("inputTranscription")?.let { input ->
            val spoken = input.optString("text").takeIf(String::isNotBlank)
            if (spoken != null) {
                val language = input.optString("languageCode").takeIf(String::isNotBlank)
                events += if (translating) LiveTranscriptEvent.Heard(spoken) else LiveTranscriptEvent.Final(spoken, language)
            }
        }
        if (translating) {
            content
                .optJSONObject("outputTranscription")
                ?.optString("text")
                ?.takeIf(String::isNotEmpty)
                ?.let { events += LiveTranscriptEvent.Translated(it) }
        }
        if (content.optBoolean("turnComplete")) events += LiveTranscriptEvent.TurnDone
    }
    if (root.has("goAway")) events += LiveTranscriptEvent.GoingAway
    root.optJSONObject("error")?.let { error ->
        events +=
            LiveTranscriptEvent.Closed(liveTranscribeProblem(error.optInt("code"), error.optString("message")), error.optString("message"))
    }
    return events
}

/**
 * What a closed or refused session means: a bad key, a used-up free limit, a model this key can't use
 * (reported as [AiSubtitleProblem.VIDEO_UNAVAILABLE], "live transcription isn't open to your key"),
 * a busy server, or something else.
 */
internal fun liveTranscribeProblem(
    code: Int,
    reason: String?,
): AiSubtitleProblem {
    val lower = reason.orEmpty().lowercase()
    return when {
        "api key" in lower || "api_key" in lower || code == 401 -> AiSubtitleProblem.NO_KEY
        "quota" in lower || "exhausted" in lower || "rate limit" in lower || code == 429 -> AiSubtitleProblem.LIMIT
        "not found" in lower || "not supported" in lower || "not available" in lower || "billing" in lower ||
            "permission" in lower || code == 403 || code == 404 || code == 1008 -> AiSubtitleProblem.VIDEO_UNAVAILABLE
        "unavailable" in lower || "overloaded" in lower || code == 1011 || code == 1013 || code in 500..599 -> AiSubtitleProblem.BUSY
        else -> AiSubtitleProblem.FAILED
    }
}

/** One open live transcription session. */
internal class LiveTranscriptSession(
    private val socket: WebSocket,
    val events: ReceiveChannel<LiveTranscriptEvent>,
) {
    /** Sends [pcm]; false when the session can't take it any more. */
    fun send(pcm: ByteArray): Boolean = socket.send(liveTranscribeAudio(pcm))

    /** Signals a short speech pause (Hybrid VAD) so the server returns the finalized transcript promptly. */
    fun endAudioStream(): Boolean = socket.send(liveTranscribeAudioStreamEnd())

    fun close() {
        socket.close(NORMAL_CLOSE, null)
    }
}

private const val NORMAL_CLOSE = 1000

/** Opens live transcription sessions with a Gemini key; the key goes in the address, as the Live API asks. */
internal class AiLiveTranscriber(
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .dns(PreferIpv4Dns())
            .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(PING_SECONDS, TimeUnit.SECONDS)
            .build(),
) {
    /**
     * Opens a session of [model]: live transcription, or Live Translate into [translateTo] (with the
     * transcription switches [nested] or not, see [liveTranslateSetup]).
     */
    fun open(
        key: String,
        model: String,
        languages: List<String> = emptyList(),
        translateTo: String? = null,
        nested: Boolean = false,
    ): LiveTranscriptSession {
        val translating = translateTo != null
        val setup = translateTo?.let { liveTranslateSetup(model, it, nested) } ?: liveTranscribeSetup(model, languages)
        val events = Channel<LiveTranscriptEvent>(Channel.UNLIMITED)
        val request = Request.Builder().url("$LIVE_TRANSCRIBE_URL?key=$key").build()
        val socket =
            client.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(
                        webSocket: WebSocket,
                        response: Response,
                    ) {
                        webSocket.send(setup)
                    }

                    override fun onMessage(
                        webSocket: WebSocket,
                        text: String,
                    ) {
                        parseLiveTranscribeMessage(text, translating).forEach { events.trySend(it) }
                    }

                    // The Live API sends its JSON as binary frames.
                    override fun onMessage(
                        webSocket: WebSocket,
                        bytes: ByteString,
                    ) {
                        parseLiveTranscribeMessage(bytes.utf8(), translating).forEach { events.trySend(it) }
                    }

                    override fun onClosing(
                        webSocket: WebSocket,
                        code: Int,
                        reason: String,
                    ) {
                        webSocket.close(NORMAL_CLOSE, null)
                        val problem = if (code == NORMAL_CLOSE) null else liveTranscribeProblem(code, reason)
                        events.trySend(LiveTranscriptEvent.Closed(problem, redactApiKey(reason, key)))
                        events.close()
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) {
                        val detail = response?.body?.string()?.let { providerErrorMessage(it) ?: it.take(DETAIL_CHARS) }
                        val problem = response?.let { liveTranscribeProblem(it.code, detail) } ?: AiSubtitleProblem.NETWORK
                        events.trySend(LiveTranscriptEvent.Closed(problem, detail?.let { redactApiKey(it, key) }))
                        events.close()
                    }
                },
            )
        return LiveTranscriptSession(socket, events)
    }
}

private const val PING_SECONDS = 20L
private const val CONNECT_SECONDS = 10L
private const val DETAIL_CHARS = 300
