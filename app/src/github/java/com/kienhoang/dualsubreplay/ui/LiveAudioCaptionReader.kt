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
import com.kienhoang.dualsubreplay.assistant.AiKeyPacer
import com.kienhoang.dualsubreplay.assistant.AiKeyStore
import com.kienhoang.dualsubreplay.assistant.AiLiveTranscriber
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiSubtitleException
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.assistant.KeystoreSecretCipher
import com.kienhoang.dualsubreplay.assistant.LIVE_TRANSCRIBE_MODELS
import com.kienhoang.dualsubreplay.assistant.LIVE_TRANSCRIBE_SESSION_MS
import com.kienhoang.dualsubreplay.assistant.LIVE_TRANSLATE_MODELS
import com.kienhoang.dualsubreplay.assistant.LiveTranscriptEvent
import com.kienhoang.dualsubreplay.assistant.LiveTranscriptSession
import com.kienhoang.dualsubreplay.assistant.SharedPreferencesSecretStorage
import com.kienhoang.dualsubreplay.assistant.StoredGeminiKeys
import com.kienhoang.dualsubreplay.data.HybridVadDetector
import com.kienhoang.dualsubreplay.data.LIVE_AUDIO_SEND_RATE
import com.kienhoang.dualsubreplay.data.LiveAudioDrain
import com.kienhoang.dualsubreplay.data.LiveSentenceDeduper
import com.kienhoang.dualsubreplay.data.LiveTranscriptAssembler
import com.kienhoang.dualsubreplay.data.LiveTranslationPairer
import com.kienhoang.dualsubreplay.data.parseLiveAudioDrain
import com.kienhoang.dualsubreplay.data.pcmBytes
import com.kienhoang.dualsubreplay.data.resamplePcm
import com.kienhoang.dualsubreplay.data.scriptLanguage
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** The GitHub build has live AI captions; the Google Play build's stub says false. */
internal const val LIVE_AUDIO_CAPTIONS_BUILT = true

/** How often the low-latency tap drains 16 kHz PCM from the page (2048 samples = 128 ms blocks). */
private const val STREAM_CHECK_MS = 120L

/** Hearing nothing at all for this long while playing (no sound track, muted page), listening stops. */
private const val NO_SOUND_LIMIT_MS = 20_000L

/** Keep the WebSocket open across brief pauses or livestream micro-buffering before closing. */
private const val PAUSE_KEEP_OPEN_MS = 12_000L

/** A session must be set up within this long. */
private const val SETUP_WAIT_MS = 15_000L

/** Problems in a row, of the kind that may pass (busy, network), before listening stops. */
private const val PASSING_PROBLEMS_LIMIT = 3
private const val PASSING_PROBLEM_WAIT_MS = 3_000L

/** The live mode sends sound in 100 ms pieces, as the Live API asks. */
private const val STREAM_PIECE_SAMPLES = LIVE_AUDIO_SEND_RATE / 10

private val LIVE_PAGE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * Listens to the open video (a live stream or any other) while it plays on screen and AI live captions
 * are on (GitHub build only, owner OK 2026-12-12, docs/specs/2026-12-11-live-ai-captions-from-page-sound.md).
 * A lightweight page tap (`window.__dualSubLiveAudio`) streams 16 kHz PCM in ~128 ms blocks with no new
 * Android permission; brief pauses/buffering pause sending without tearing down the WebSocket.
 */
@Composable
internal fun LiveAudioCaptionReader(
    webView: WebView,
    onScreen: StateFlow<Boolean>,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(webView) {
        LiveAudioCaptionBridge.request.collectLatest { request ->
            if (request == null) return@collectLatest
            val sendingActive = MutableStateFlow(false)
            coroutineScope {
                val watcher =
                    launch {
                        val active =
                            combine(onScreen, WebVideoBridge.playback) { shown, playback ->
                                shown && playback?.videoId == request.videoId && playback.isPlaying() && !playback.ad
                            }
                        active.distinctUntilChanged().collect { sendingActive.value = it }
                    }
                val work = LiveAudioWork(context, webView, request, sendingActive)
                try {
                    listenContained(work)
                } finally {
                    watcher.cancel()
                    withContext(NonCancellable) { pageScript(webView, LIVE_AUDIO_STOP_SCRIPT) }
                }
            }
        }
    }
}

/** What one listening run needs. */
private class LiveAudioWork(
    context: Context,
    val webView: WebView,
    val request: LiveAudioRequest,
    val sendingActive: StateFlow<Boolean>,
) {
    val keys =
        StoredGeminiKeys(
            AiKeyStore(SharedPreferencesSecretStorage(context.getSharedPreferences(AI_KEYS_PREFERENCES, 0)), KeystoreSecretCipher()),
        )
    val transcriber by lazy { AiLiveTranscriber() }
    val videoId: String get() = request.videoId

    /** The Live Translate model and setup layout this key took, once one worked. */
    @Volatile var translateSetup: Pair<String, Boolean>? = null

    /** Live Translate refused every setup: this run uses the transcription and Google's translation. */
    @Volatile var translateRefused = false

    /** Keeps the transcript rows of this run from repeating words across Gemini's turns and sessions. */
    val deduper = LiveSentenceDeduper()

    /** Spoken language: picked by the user, or filled in from `inputTranscription.languageCode`. */
    @Volatile var detectedLanguage: String? = request.language

    /** The service's own words for the last session that closed, key removed; shown under a stop for reports. */
    @Volatile var detail: String? = null

    private var heardAt = SystemClock.elapsedRealtime()

    /** Resets the no-sound clock when playback resumes after a pause or buffer stall. */
    fun resetSilenceClock() {
        heardAt = SystemClock.elapsedRealtime()
    }

    /** Drains new PCM from the page's live tap; null when no audio arrived for [NO_SOUND_LIMIT_MS] while playing. */
    suspend fun drain(): LiveAudioDrain? {
        val raw = pageScript(webView, liveAudioDrainScript(videoId))
        val drained = parseLiveAudioDrain(raw)
        val now = SystemClock.elapsedRealtime()
        if (drained != null && drained.samples.isNotEmpty() && drained.sampleRate > 0) {
            heardAt = now
            return drained
        }
        if (now - heardAt > NO_SOUND_LIMIT_MS) {
            val state = drained?.let { "state=${it.state}, rate=${it.sampleRate}, track=${it.track}" } ?: "no tap"
            detail = "page sound: $state"
            return null
        }
        return drained ?: LiveAudioDrain(0, ShortArray(0), "", false)
    }

    fun languageFor(text: String): String? = detectedLanguage ?: scriptLanguage(text)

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

private suspend fun streamWhilePlaying(work: LiveAudioWork) {
    var passing = 0
    while (currentCoroutineContext().isActive) {
        // Wait until the video is actually playing on screen before opening a WebSocket.
        work.sendingActive.first { it }
        work.resetSilenceClock()
        val ended = oneSession(work)
        if (ended == null) {
            passing = 0
            continue
        }
        if (ended !in PASSING || ++passing >= PASSING_PROBLEMS_LIMIT) throw AiSubtitleException(ended, work.detail)
        delay(PASSING_PROBLEM_WAIT_MS)
    }
}

/** Setups Live Translate is tried with: top-level (`nested = false`, BidiGenerateContentSetup) first, then nested. */
private val LIVE_TRANSLATE_SETUPS = LIVE_TRANSLATE_MODELS.flatMap { listOf(it to false, it to true) }

/** Setup answers that mean this key or layout can't use Live Translate (not a passing problem): try the next. */
private val TRANSLATE_REFUSALS = setOf(AiSubtitleProblem.VIDEO_UNAVAILABLE, AiSubtitleProblem.FAILED)

/**
 * One live session, until it is due for renewal or paused too long (null), or ends with a problem.
 * Keys take turns through the shared pacer, one take per session.
 */
private suspend fun oneSession(work: LiveAudioWork): AiSubtitleProblem? {
    val ids = work.keys.ids()
    if (ids.isEmpty()) return AiSubtitleProblem.NO_KEY
    val pacedIds = ids.map { "${AiProvider.GEMINI.key}/$it" }
    val paced = AiKeyPacer.Shared.take(pacedIds) ?: return AiSubtitleProblem.LIMIT
    val key = work.keys.key(ids[pacedIds.indexOf(paced)]) ?: return AiSubtitleProblem.NO_KEY
    val target = work.request.target
    if (target != null && !work.translateRefused) {
        val translateOutcome = tryLiveTranslate(work, key, paced, target)
        if (translateOutcome.handled) return translateOutcome.problem
        if (!work.request.fallback) return translateOutcome.problem
        work.translateRefused = true
    }
    return tryLiveTranscribe(work, key, paced)
}

private data class SessionAttempt(
    val handled: Boolean,
    val problem: AiSubtitleProblem?,
)

private suspend fun tryLiveTranslate(
    work: LiveAudioWork,
    key: String,
    paced: String,
    target: String,
): SessionAttempt {
    var problem: AiSubtitleProblem = AiSubtitleProblem.VIDEO_UNAVAILABLE
    for ((model, nested) in work.translateSetup?.let { listOf(it) } ?: LIVE_TRANSLATE_SETUPS) {
        val session = work.transcriber.open(key, model, translateTo = target, nested = nested)
        try {
            val refused = setUp(work, model, session)
            if (refused == null) {
                AiKeyPacer.Shared.answered(paced)
                work.translateSetup = model to nested
                return SessionAttempt(handled = true, problem = translateInto(work, session))
            }
            problem = refused
        } finally {
            session.close()
        }
        if (problem == AiSubtitleProblem.NO_KEY) AiKeyPacer.Shared.rejected(paced)
        if (problem !in TRANSLATE_REFUSALS) return SessionAttempt(handled = true, problem = problem)
    }
    work.translateSetup = null
    return SessionAttempt(handled = false, problem = problem)
}

private suspend fun tryLiveTranscribe(
    work: LiveAudioWork,
    key: String,
    paced: String,
): AiSubtitleProblem? {
    val languages = listOfNotNull(work.request.language)
    var problem: AiSubtitleProblem = AiSubtitleProblem.VIDEO_UNAVAILABLE
    for (model in LIVE_TRANSCRIBE_MODELS) {
        val session = work.transcriber.open(key, model, languages = languages)
        try {
            val refused = setUp(work, model, session)
            if (refused == null) {
                AiKeyPacer.Shared.answered(paced)
                return streamInto(work, session)
            }
            problem = refused
        } finally {
            session.close()
        }
        if (problem == AiSubtitleProblem.NO_KEY) AiKeyPacer.Shared.rejected(paced)
        if (problem != AiSubtitleProblem.VIDEO_UNAVAILABLE) return problem
    }
    return problem
}

/** Waits for [session]'s setup: null once it is ready, else why it wasn't (said in [LiveAudioWork.detail]). */
private suspend fun setUp(
    work: LiveAudioWork,
    model: String,
    session: LiveTranscriptSession,
): AiSubtitleProblem? =
    when (val opened = withTimeoutOrNull(SETUP_WAIT_MS) { session.events.receiveCatching().getOrNull() }) {
        LiveTranscriptEvent.Ready -> null
        is LiveTranscriptEvent.Closed -> {
            work.detail = opened.detail?.let { "$model: $it" }
            opened.problem ?: AiSubtitleProblem.FAILED
        }
        else -> {
            work.detail = "$model: no answer to the setup"
            AiSubtitleProblem.BUSY
        }
    }

/**
 * Live Translate: sends the page's new sound and shows the capped words heard with their translation
 * as they grow; each sentence finished on both sides goes to the panel's list with its translation.
 */
private suspend fun translateInto(
    work: LiveAudioWork,
    session: LiveTranscriptSession,
): AiSubtitleProblem? =
    coroutineScope {
        val pairer = LiveTranslationPairer()
        var heardAny = false
        val sending = launch { sendWhileOpen(work, session, useHybridVad = false) }
        val renewAt = SystemClock.elapsedRealtime() + LIVE_TRANSCRIBE_SESSION_MS
        try {
            while (true) {
                val left = renewAt - SystemClock.elapsedRealtime()
                if (left <= 0 || !sending.isActive) break
                val received = withTimeoutOrNull(minOf(left, SESSION_POLL_SLICE_MS)) { session.events.receiveCatching() } ?: continue
                val event = received.getOrNull() ?: return@coroutineScope AiSubtitleProblem.BUSY
                when (event) {
                    is LiveTranscriptEvent.Heard -> {
                        pairer.heard(event.text)
                        heardAny = true
                    }
                    is LiveTranscriptEvent.Translated -> pairer.translated(event.text)
                    LiveTranscriptEvent.TurnDone -> pairer.takeRest()?.let { handOut(work, it.first, it.second) }
                    LiveTranscriptEvent.GoingAway -> break
                    is LiveTranscriptEvent.Closed -> {
                        work.detail = event.detail
                        val problem = event.problem ?: AiSubtitleProblem.BUSY
                        if (!heardAny && problem in TRANSLATE_REFUSALS && work.request.fallback) {
                            work.translateRefused = true
                            return@coroutineScope null
                        }
                        return@coroutineScope problem
                    }
                    LiveTranscriptEvent.Ready, is LiveTranscriptEvent.Interim, is LiveTranscriptEvent.Final -> Unit
                }
                pairer.takePairs().forEach { (original, translated) -> handOut(work, original, translated) }
                val original = pairer.displayOriginal
                if (original.isNotEmpty()) {
                    val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
                    LiveAudioCaptionBridge.show(
                        videoId = work.videoId,
                        text = original,
                        language = work.languageFor(original),
                        mediaTimeMs = heard,
                        translated = pairer.displayTranslation.ifEmpty { null },
                    )
                }
            }
            null
        } finally {
            pairer.takeRest()?.let { handOut(work, it.first, it.second) }
            sending.cancel()
        }
    }

/**
 * Live transcription (`gemini-transcribe-live-1`): streams interim words with [tentativeStart] so new
 * words render softly until finalized, reads `languageCode` directly from finalized turns, and extracts
 * stabilized sentences during continuous speech so translation never stalls.
 */
private suspend fun streamInto(
    work: LiveAudioWork,
    session: LiveTranscriptSession,
): AiSubtitleProblem? =
    coroutineScope {
        val assembler = LiveTranscriptAssembler()
        val sending = launch { sendWhileOpen(work, session, useHybridVad = true) }
        val renewAt = SystemClock.elapsedRealtime() + LIVE_TRANSCRIBE_SESSION_MS
        try {
            while (true) {
                val left = renewAt - SystemClock.elapsedRealtime()
                if (left <= 0 || !sending.isActive) break
                val received = withTimeoutOrNull(minOf(left, SESSION_POLL_SLICE_MS)) { session.events.receiveCatching() } ?: continue
                val event = received.getOrNull() ?: return@coroutineScope AiSubtitleProblem.BUSY
                val problem = handleTranscribeEvent(work, assembler, event)
                if (problem === SESSION_RENEW) break
                if (problem != null) return@coroutineScope problem
            }
            null
        } finally {
            assembler.takeRest().forEach { handOut(work, it) }
            sending.cancel()
        }
    }

/** Sentinel telling [streamInto] to close cleanly and open a fresh session. */
private val SESSION_RENEW = AiSubtitleProblem.NO_FREE_LYRICS

private fun handleTranscribeEvent(
    work: LiveAudioWork,
    assembler: LiveTranscriptAssembler,
    event: LiveTranscriptEvent,
): AiSubtitleProblem? {
    val updated =
        when (event) {
            is LiveTranscriptEvent.Interim -> {
                assembler.interim(event.text)
                true
            }
            is LiveTranscriptEvent.Final -> {
                if (work.request.language == null && !event.languageCode.isNullOrBlank()) {
                    work.detectedLanguage = event.languageCode
                }
                assembler.final(event.text)
                true
            }
            LiveTranscriptEvent.TurnDone -> {
                // A short pause ends Gemini's turn: an unfinished sentence waits for the next turn's words.
                assembler.endTurn().forEach { handOut(work, it) }
                false
            }
            LiveTranscriptEvent.GoingAway -> return SESSION_RENEW
            is LiveTranscriptEvent.Closed -> {
                work.detail = event.detail
                return event.problem ?: AiSubtitleProblem.BUSY
            }
            LiveTranscriptEvent.Ready, is LiveTranscriptEvent.Heard, is LiveTranscriptEvent.Translated -> false
        }
    if (updated) {
        assembler.snapshot()?.let { snap ->
            val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
            LiveAudioCaptionBridge.show(work.videoId, snap.text, work.languageFor(snap.text), heard, tentativeStart = snap.tentativeStart)
        }
    }
    if (event is LiveTranscriptEvent.Interim) assembler.takeInterimSentences().forEach { handOut(work, it) }
    if (event is LiveTranscriptEvent.Final) assembler.takeSentences().forEach { handOut(work, it) }
    return null
}

/** One finished sentence for the panel's transcript list, with Gemini's translation when it came with one. */
private fun handOut(
    work: LiveAudioWork,
    sentence: String,
    translated: String? = null,
) {
    val kept = work.deduper.accept(sentence, trimStart = translated == null) ?: return
    val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
    LiveAudioCaptionBridge.sentence(work.videoId, kept, work.languageFor(kept), heard, translated)
}

/**
 * Every [STREAM_CHECK_MS], drains newly captured PCM from the page's live tap and sends 100 ms frames.
 * Brief pauses/buffering pause sending without closing the socket; a pause longer than [PAUSE_KEEP_OPEN_MS]
 * returns so the session closes cleanly until playback resumes.
 */
private suspend fun sendWhileOpen(
    work: LiveAudioWork,
    session: LiveTranscriptSession,
    useHybridVad: Boolean,
) {
    val vad = HybridVadDetector()
    var pausedSince: Long? = null
    while (currentCoroutineContext().isActive) {
        delay(STREAM_CHECK_MS)
        if (!work.sendingActive.value) {
            val now = SystemClock.elapsedRealtime()
            if (pausedSince == null) {
                pausedSince = now
                if (useHybridVad) session.endAudioStream()
                vad.reset()
            } else if (now - pausedSince > PAUSE_KEEP_OPEN_MS) {
                return
            }
            continue
        }
        if (pausedSince != null) {
            pausedSince = null
            work.resetSilenceClock()
        }
        val drained =
            work.drain() ?: run {
                work.problem(AiSubtitleProblem.NO_SPEECH)
                return
            }
        if (drained.samples.isEmpty() || drained.sampleRate <= 0) continue
        val sound =
            if (drained.sampleRate == LIVE_AUDIO_SEND_RATE) {
                drained.samples
            } else {
                withContext(Dispatchers.Default) { resamplePcm(drained.samples, drained.sampleRate, LIVE_AUDIO_SEND_RATE) }
            }
        if (!sendPcmFrames(session, sound)) return
        if (useHybridVad && vad.observe(sound, LIVE_AUDIO_SEND_RATE) && !session.endAudioStream()) return
    }
}

private fun sendPcmFrames(
    session: LiveTranscriptSession,
    sound: ShortArray,
): Boolean {
    var at = 0
    while (at < sound.size) {
        val end = minOf(sound.size, at + STREAM_PIECE_SAMPLES)
        if (!session.send(pcmBytes(sound.copyOfRange(at, end)))) return false
        at = end
    }
    return true
}

private const val SESSION_POLL_SLICE_MS = 1_000L

// ---- Low-latency live page audio tap (GitHub build only) --------------------------------------

/**
 * Ensures the low-latency 16 kHz live tap (`window.__dualSubLiveAudio`) is attached to [videoId] and
 * drains all newly captured PCM blocks in one JS round-trip. Re-verifies `https:` + `*.youtube.com`.
 */
internal fun liveAudioDrainScript(videoId: String): String {
    val safeId = if (videoId.matches(LIVE_PAGE_VIDEO_ID)) videoId else ""
    return """
        (function() {
          const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
          if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
          let tap = window.__dualSubLiveAudio;
          if (!tap) {
            $WEB_LIVE_AUDIO_TAP
          }
          return tap.drain('$safeId');
        })();
        """.trimIndent()
}

private const val LIVE_AUDIO_STOP_SCRIPT =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.$/, '');
      if (window.location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return null;
      if (window.__dualSubLiveAudio) window.__dualSubLiveAudio.stop();
      return 'off';
    })();
    """

/**
 * Lightweight 16 kHz page audio tap for real-time captions: 2048-sample blocks (~128 ms at 16 kHz)
 * drained directly into a short FIFO (max 4 s). Independent of `LineAudioScripts.kt`'s 16384-sample
 * Anki sentence recorder. Never alters playback, volume, speed, or network requests.
 */
private val WEB_LIVE_AUDIO_TAP =
    """
    const state = { context: null, node: null, source: null, stream: null, track: null, video: null, videoId: '', queue: [], samples: 0 };
    const pageVideo = function() {
      return document.querySelector('#movie_player video.html5-main-video') || document.querySelector('video.html5-main-video') || document.querySelector('video');
    };
    const pageVideoId = function() {
      const query = new URLSearchParams(window.location.search).get('v');
      if (query) return query;
      const path = window.location.pathname.match(/^\/(?:shorts|live|embed)\/([A-Za-z0-9_-]{11})/);
      return path ? path[1] : '';
    };
    const adShowing = function() { return !!document.querySelector('.ad-showing, .ad-interrupting'); };
    const clear = function() { state.queue = []; state.samples = 0; };
    const resume = function() {
      if (state.context && state.context.state !== 'running' && state.context.state !== 'closed') state.context.resume().catch(function() {});
    };
    const connect = function(track) {
      if (state.source) { try { state.source.disconnect(); } catch (error) {} }
      state.source = null;
      state.track = track;
      if (!track) return;
      state.source = state.context.createMediaStreamSource(new MediaStream([track]));
      state.source.connect(state.node);
    };
    const follow = function() {
      const tracks = state.stream ? state.stream.getAudioTracks().filter(function(track) { return track.readyState === 'live'; }) : [];
      const newest = tracks.length ? tracks[tracks.length - 1] : null;
      if (newest !== state.track) connect(newest);
    };
    const attach = function(video) {
      if (state.stream) state.stream.removeEventListener('addtrack', follow);
      state.stream = null;
      state.video = video;
      connect(null);
      if (!video || typeof video.captureStream !== 'function') return;
      try { state.stream = video.captureStream(); } catch (error) { return; }
      state.stream.addEventListener('addtrack', follow);
      follow();
    };
    const wake = function(event) {
      if (!state.context || !event || event.target !== pageVideo()) return;
      if (event.target !== state.video || !state.stream) attach(event.target);
      else follow();
      resume();
    };
    const listen = function(event) {
      const video = state.video;
      if (!video || video.paused || video.seeking || video.ended || video.readyState < 3 || adShowing() || pageVideoId() !== state.videoId) return;
      const input = event.inputBuffer.getChannelData(0);
      const samples = new Int16Array(input.length);
      for (let i = 0; i < input.length; i++) {
        const value = Math.max(-1, Math.min(1, input[i]));
        samples[i] = value < 0 ? value * 32768 : value * 32767;
      }
      state.queue.push(samples);
      state.samples += samples.length;
      const cap = state.context.sampleRate * 4;
      while (state.queue.length > 1 && state.samples > cap) state.samples -= state.queue.shift().length;
    };
    tap = {
      drain: function(videoId) {
        if (!videoId) return null;
        if (videoId !== state.videoId) { clear(); state.videoId = videoId; }
        if (state.context && state.context.state === 'closed') { state.context = null; state.source = null; state.stream = null; state.track = null; state.video = null; }
        if (!state.context) {
          try { state.context = new AudioContext({ sampleRate: 16000 }); } catch (error) { state.context = new AudioContext(); }
          state.node = state.context.createScriptProcessor(2048, 1, 1);
          state.node.onaudioprocess = listen;
          state.node.connect(state.context.destination);
          document.addEventListener('play', wake, true);
          document.addEventListener('playing', wake, true);
          document.addEventListener('pointerdown', resume, true);
          document.addEventListener('touchend', resume, true);
          document.addEventListener('keydown', resume, true);
        }
        const video = pageVideo();
        if (video !== state.video || !state.stream) attach(video);
        else follow();
        if (video && !video.paused) resume();
        let pcm = '';
        if (state.samples > 0) {
          const joined = new Int16Array(state.samples);
          let at = 0;
          state.queue.forEach(function(chunk) { joined.set(chunk, at); at += chunk.length; });
          clear();
          const bytes = new Uint8Array(joined.buffer);
          let binary = '';
          for (let i = 0; i < bytes.length; i += 0x8000) binary += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
          pcm = btoa(binary);
        }
        return JSON.stringify({ state: state.context.state, rate: state.context.sampleRate, track: !!state.track, pcm: pcm });
      },
      stop: function() {
        document.removeEventListener('play', wake, true);
        document.removeEventListener('playing', wake, true);
        document.removeEventListener('pointerdown', resume, true);
        document.removeEventListener('touchend', resume, true);
        document.removeEventListener('keydown', resume, true);
        if (state.stream) state.stream.removeEventListener('addtrack', follow);
        if (state.source) { try { state.source.disconnect(); } catch (error) {} }
        if (state.node) { try { state.node.disconnect(); } catch (error) {} }
        if (state.context) state.context.close().catch(function() {});
        clear();
        delete window.__dualSubLiveAudio;
      },
    };
    window.__dualSubLiveAudio = tap;
    """.trimIndent()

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
