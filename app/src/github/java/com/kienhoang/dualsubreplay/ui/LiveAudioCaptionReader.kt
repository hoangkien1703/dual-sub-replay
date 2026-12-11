package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.os.SystemClock
import android.webkit.WebView
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AI_KEYS_PREFERENCES
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiKeyPacer
import com.kienhoang.dualsubreplay.assistant.AiKeyStore
import com.kienhoang.dualsubreplay.assistant.AiLiveAudioCaptioner
import com.kienhoang.dualsubreplay.assistant.AiLiveTranscriber
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiSubtitleException
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.assistant.KeystoreSecretCipher
import com.kienhoang.dualsubreplay.assistant.LIVE_TRANSCRIBE_MODELS
import com.kienhoang.dualsubreplay.assistant.LIVE_TRANSCRIBE_SESSION_MS
import com.kienhoang.dualsubreplay.assistant.LiveTranscriptEvent
import com.kienhoang.dualsubreplay.assistant.LiveTranscriptSession
import com.kienhoang.dualsubreplay.assistant.SharedPreferencesSecretStorage
import com.kienhoang.dualsubreplay.assistant.StoredGeminiKeys
import com.kienhoang.dualsubreplay.data.LIVE_AUDIO_SEND_RATE
import com.kienhoang.dualsubreplay.data.LinePcm
import com.kienhoang.dualsubreplay.data.LiveAudioRun
import com.kienhoang.dualsubreplay.data.LiveAudioWindow
import com.kienhoang.dualsubreplay.data.LiveTranscriptAssembler
import com.kienhoang.dualsubreplay.data.audiblePcm
import com.kienhoang.dualsubreplay.data.nextLiveAudioWindow
import com.kienhoang.dualsubreplay.data.nextStreamWindow
import com.kienhoang.dualsubreplay.data.parseLinePcm
import com.kienhoang.dualsubreplay.data.parseLiveAudioRuns
import com.kienhoang.dualsubreplay.data.pcmBytes
import com.kienhoang.dualsubreplay.data.resamplePcm
import com.kienhoang.dualsubreplay.data.scriptLanguage
import com.kienhoang.dualsubreplay.data.wavBytes
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** The GitHub build has live AI captions; the Google Play build's stub says false. */
internal const val LIVE_AUDIO_CAPTIONS_BUILT = true

/** How often the live mode sends what the page heard (the recorder hands over about 0.7 s at a time). */
private const val STREAM_CHECK_MS = 250L

/** After this long with no new words, the words said so far make a sentence and are translated. */
private const val SENTENCE_PAUSE_MS = 1_500L

/** Hearing nothing at all for this long (no sound track, a muted page), listening stops and says so. */
private const val NO_SOUND_LIMIT_MS = 20_000L

/** A session must be set up within this long. */
private const val SETUP_WAIT_MS = 15_000L

/** Problems in a row, of the kind that may pass (busy, network), before listening stops. */
private const val PASSING_PROBLEMS_LIMIT = 3
private const val PASSING_PROBLEM_WAIT_MS = 3_000L

/** The live mode sends sound in pieces of about this much, as the Live API asks (100 ms). */
private const val STREAM_PIECE_SAMPLES = LIVE_AUDIO_SEND_RATE / 10

/** The live mode asks Flash-Lite once for the spoken language when Latin letters don't tell it. */
private const val LANGUAGE_SAMPLE_MS = 8_000L
private const val LANGUAGE_TRIES = 3
private const val LANGUAGE_RETRY_MS = 20_000L

private const val RECORDER_STATE_CHARS = 120

private val LIVE_PAGE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * Listens to the open video (a live stream or any other) while it plays on screen and "AI live
 * real-time (Gemini)" is on (GitHub build only, owner OK 2026-12-12,
 * docs/specs/2026-12-11-live-ai-captions-from-page-sound.md). The sound comes from the page's own line
 * recorder (no permission); paused, off screen or during an ad nothing is sent. Any failure ends in a
 * message in the subtitle panel, never a crash.
 */
@Composable
internal fun LiveAudioCaptionReader(
    webView: WebView,
    onScreen: StateFlow<Boolean>,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(webView) {
        combine(LiveAudioCaptionBridge.request, onScreen, WebVideoBridge.playback) { request, shown, playback ->
            request?.takeIf { shown && playback?.videoId == it.videoId && playback.isPlaying() && !playback.ad }
        }.distinctUntilChanged().collectLatest { request ->
            if (request != null) listenContained(LiveAudioWork(context, webView, request))
        }
    }
}

/** What one listening run needs. */
private class LiveAudioWork(
    context: Context,
    val webView: WebView,
    val request: LiveAudioRequest,
) {
    val keys =
        StoredGeminiKeys(
            AiKeyStore(SharedPreferencesSecretStorage(context.getSharedPreferences(AI_KEYS_PREFERENCES, 0)), KeystoreSecretCipher()),
        )
    val captioner by lazy { AiLiveAudioCaptioner(keys, AiHttpTransport()) }
    val transcriber by lazy { AiLiveTranscriber() }
    val videoId: String get() = request.videoId
    private var heardAt = SystemClock.elapsedRealtime()

    /** The newest runs of sound the page holds; null after [NO_SOUND_LIMIT_MS] of none (listening stops). */
    suspend fun runs(): List<LiveAudioRun>? {
        val recorder = pageScript(webView, webLineAudioScript(on = true, videoId = videoId))
        val runs = parseLiveAudioRuns(pageScript(webView, RUNS_SCRIPT))
        val now = SystemClock.elapsedRealtime()
        if (runs.isNotEmpty()) heardAt = now
        if (runs.isEmpty() && now - heardAt > NO_SOUND_LIMIT_MS) {
            // For reports: the page recorder's own state (its audio context, whether it has the video's sound track).
            detail = "page sound: ${recorder?.take(RECORDER_STATE_CHARS) ?: "no recorder"}"
            return null
        }
        return runs
    }

    /** The page's sound for [window] (at the page's own rate), or null when the page doesn't hold all of it. */
    suspend fun clip(window: LiveAudioWindow): LinePcm? {
        val raw = pageScript(webView, clipScript(videoId, window)) ?: return null
        return withContext(Dispatchers.Default) { parseLinePcm(raw) }
    }

    /** The service's own words for the last session that closed, key removed; shown under a stop for reports. */
    @Volatile var detail: String? = null

    fun problem(
        problem: AiSubtitleProblem,
        detail: String? = this.detail,
    ) = LiveAudioCaptionBridge.problem(videoId, problem, detail)
}

private suspend fun listenContained(work: LiveAudioWork) {
    try {
        streamWhilePlaying(work)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (problem: AiSubtitleException) {
        work.problem(problem.problem, problem.message?.takeUnless { it == problem.problem.name })
    } catch (_: RuntimeException) {
        work.problem(AiSubtitleProblem.FAILED)
    } catch (_: LinkageError) {
        work.problem(AiSubtitleProblem.FAILED)
    }
}

/** Problems a live session may get over by connecting again a few seconds later. */
private val PASSING = setOf(AiSubtitleProblem.BUSY, AiSubtitleProblem.NETWORK, AiSubtitleProblem.FAILED)

// ---- Live: Gemini's live transcription, about a second behind ---------------------------------

private suspend fun streamWhilePlaying(work: LiveAudioWork) =
    coroutineScope {
        val language = LanguageGuess(work.request.language)
        if (language.value == null) launch { language.ask(work) }
        var passing = 0
        while (currentCoroutineContext().isActive) {
            val ended = oneSession(work, language)
            if (ended == null) {
                passing = 0
                continue
            }
            if (ended !in PASSING || ++passing >= PASSING_PROBLEMS_LIMIT) throw AiSubtitleException(ended, work.detail)
            delay(PASSING_PROBLEM_WAIT_MS)
        }
    }

/** The spoken language: picked in Original language, else Flash-Lite's guess from a few seconds of sound. */
private class LanguageGuess(
    @Volatile var value: String?,
) {
    suspend fun ask(work: LiveAudioWork) {
        repeat(LANGUAGE_TRIES) {
            val window = work.runs()?.let { nextLiveAudioWindow(it, null, minMs = LANGUAGE_SAMPLE_MS, maxMs = LANGUAGE_SAMPLE_MS) }
            val pcm = window?.let { work.clip(it) }
            if (window != null && pcm != null && audiblePcm(pcm.samples)) {
                val wav =
                    withContext(
                        Dispatchers.Default,
                    ) { wavBytes(resamplePcm(pcm.samples, pcm.sampleRate, LIVE_AUDIO_SEND_RATE), LIVE_AUDIO_SEND_RATE) }
                val heard = runCatching { work.captioner.caption(wav, window.endMs - window.startMs) }.getOrNull()
                heard?.language?.takeIf(String::isNotBlank)?.let {
                    value = it
                    return
                }
            }
            delay(LANGUAGE_RETRY_MS)
        }
    }
}

/**
 * One live transcription session, until it is due for renewal (null) or ends with a problem. Keys take
 * turns through the shared pacer, one request a session; a model this key can't use hands over to the next.
 */
private suspend fun oneSession(
    work: LiveAudioWork,
    language: LanguageGuess,
): AiSubtitleProblem? {
    val ids = work.keys.ids()
    if (ids.isEmpty()) return AiSubtitleProblem.NO_KEY
    val pacedIds = ids.map { "${AiProvider.GEMINI.key}/$it" }
    val paced = AiKeyPacer.Shared.take(pacedIds) ?: return AiSubtitleProblem.LIMIT
    val key = work.keys.key(ids[pacedIds.indexOf(paced)]) ?: return AiSubtitleProblem.NO_KEY
    var problem: AiSubtitleProblem = AiSubtitleProblem.VIDEO_UNAVAILABLE
    for (model in LIVE_TRANSCRIBE_MODELS) {
        val session = work.transcriber.open(key, model)
        try {
            when (val opened = withTimeoutOrNull(SETUP_WAIT_MS) { session.events.receiveCatching().getOrNull() }) {
                LiveTranscriptEvent.Ready -> {
                    AiKeyPacer.Shared.answered(paced)
                    return streamInto(work, session, language)
                }
                is LiveTranscriptEvent.Closed -> {
                    work.detail = opened.detail?.let { "$model: $it" }
                    problem = opened.problem ?: AiSubtitleProblem.FAILED
                }
                else -> {
                    work.detail = "$model: no answer to the setup"
                    problem = AiSubtitleProblem.BUSY
                }
            }
        } finally {
            session.close()
        }
        if (problem == AiSubtitleProblem.NO_KEY) AiKeyPacer.Shared.rejected(paced)
        if (problem != AiSubtitleProblem.VIDEO_UNAVAILABLE) return problem
    }
    return problem
}

/** Sends the page's new sound and shows what comes back, until the session is due for renewal or ends. */
private suspend fun streamInto(
    work: LiveAudioWork,
    session: LiveTranscriptSession,
    language: LanguageGuess,
): AiSubtitleProblem? =
    coroutineScope {
        val assembler = LiveTranscriptAssembler()
        val sending = launch { sendWhileOpen(work, session) }
        val renewAt = SystemClock.elapsedRealtime() + LIVE_TRANSCRIBE_SESSION_MS
        try {
            while (SystemClock.elapsedRealtime() < renewAt) {
                val wait = minOf(renewAt - SystemClock.elapsedRealtime(), SENTENCE_PAUSE_MS)
                val received = withTimeoutOrNull(wait) { session.events.receiveCatching() }
                if (received == null) {
                    // A pause: the finished words so far make a sentence, translated now rather than at the turn's end.
                    handOut(work, language, assembler.takeRest(withInterim = false))
                    continue
                }
                val event = received.getOrNull() ?: return@coroutineScope AiSubtitleProblem.BUSY
                val line =
                    when (event) {
                        is LiveTranscriptEvent.Interim -> assembler.interim(event.text)
                        is LiveTranscriptEvent.Final -> assembler.final(event.text)
                        LiveTranscriptEvent.TurnDone -> {
                            handOut(work, language, assembler.takeRest())
                            assembler.turnDone()
                            null
                        }
                        LiveTranscriptEvent.GoingAway -> break
                        is LiveTranscriptEvent.Closed -> {
                            work.detail = event.detail
                            return@coroutineScope event.problem ?: AiSubtitleProblem.BUSY
                        }
                        LiveTranscriptEvent.Ready -> null
                    }
                if (line != null) {
                    val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
                    LiveAudioCaptionBridge.show(work.videoId, line, language.value ?: scriptLanguage(line), heard)
                }
                if (event is LiveTranscriptEvent.Final) assembler.takeSentences().forEach { handOut(work, language, it) }
            }
            null
        } finally {
            handOut(work, language, assembler.takeRest())
            sending.cancel()
        }
    }

/** One finished sentence for the panel's list and the translation (each is translated once). */
private fun handOut(
    work: LiveAudioWork,
    language: LanguageGuess,
    sentence: String?,
) {
    if (sentence == null) return
    val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
    LiveAudioCaptionBridge.sentence(work.videoId, sentence, language.value ?: scriptLanguage(sentence), heard)
}

/** Every [STREAM_CHECK_MS], sends what the page played since the last send, in 100 ms pieces. */
private suspend fun sendWhileOpen(
    work: LiveAudioWork,
    session: LiveTranscriptSession,
) {
    var sentUntil: Long? = null
    while (currentCoroutineContext().isActive) {
        delay(STREAM_CHECK_MS)
        val runs =
            work.runs() ?: run {
                work.problem(AiSubtitleProblem.NO_SPEECH)
                return
            }
        val window = nextStreamWindow(runs, sentUntil) ?: continue
        val pcm = work.clip(window) ?: continue
        sentUntil = window.endMs
        val sound = withContext(Dispatchers.Default) { resamplePcm(pcm.samples, pcm.sampleRate, LIVE_AUDIO_SEND_RATE) }
        var at = 0
        while (at < sound.size) {
            val end = minOf(sound.size, at + STREAM_PIECE_SAMPLES)
            if (!session.send(pcmBytes(sound.copyOfRange(at, end)))) return
            at = end
        }
    }
}

// ---- Page scripts -----------------------------------------------------------------------------

private const val RUNS_SCRIPT =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
      const recorder = window.__dualSubLineAudio;
      return recorder ? recorder.runs() : null;
    })();
    """

/** The page recorder's sound for [window]: the same cut as a card's sentence clip, ending exactly at the window's end. */
internal fun clipScript(
    videoId: String,
    window: LiveAudioWindow,
): String {
    val safeId = videoId.takeIf { it.matches(LIVE_PAGE_VIDEO_ID) }.orEmpty()
    val start = window.startMs / 1000.0
    val end = window.endMs / 1000.0
    return """
        (function() {
          const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
          if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
          const recorder = window.__dualSubLineAudio;
          return recorder ? recorder.clip('$safeId', $start, $end, $end) : null;
        })();
        """.trimIndent()
}

private suspend fun pageScript(
    webView: WebView,
    script: String,
): String? =
    withContext(Dispatchers.Main) {
        if (!isYouTubeWebUrl(webView.url.orEmpty())) return@withContext null
        suspendCancellableCoroutine { continuation ->
            webView.evaluateJavascript(script) { value -> if (continuation.isActive) continuation.resume(value) }
        }
    }

// ---- The panel's button ------------------------------------------------------------------------

/**
 * The panel's "Start AI live captions" (with a Gemini key) or "Add a free Gemini key", and why the last
 * try stopped. "AI live real-time (Gemini)" in the Original language list starts the same for any video.
 */
@Composable
internal fun LiveAudioCaptionOffer(
    assistant: StateFlow<AiAssistantUiState>?,
    listen: (() -> Unit)?,
    openAiSettings: (() -> Unit)?,
    problem: AiSubtitleProblem?,
) {
    if (listen == null || assistant == null) return
    val aiState by assistant.collectAsState()
    problem?.let {
        Text(
            stringResource(liveAudioProblemText(it)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("live_audio_problem"),
        )
    }
    if (geminiReady(aiState)) {
        Button(onClick = listen, modifier = Modifier.testTag("live_audio_listen")) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (problem != null) R.string.ai_subtitles_try_again else R.string.live_audio_listen))
        }
        Text(
            stringResource(R.string.live_audio_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (openAiSettings != null) {
        Button(onClick = openAiSettings, modifier = Modifier.testTag("live_audio_add_key")) {
            Text(stringResource(R.string.ai_subtitles_add_key))
        }
        Text(
            stringResource(R.string.live_audio_needs_key),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
