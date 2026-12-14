package com.kienhoang.dualsubreplay.ui

import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizer
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import com.google.mlkit.genai.speechrecognition.speechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.speechRecognizerRequest
import com.kienhoang.dualsubreplay.assistant.AiSubtitleException
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.LIVE_AUDIO_SEND_RATE
import com.kienhoang.dualsubreplay.data.LiveTranscriptAssembler
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.pcmBytes
import com.kienhoang.dualsubreplay.data.resamplePcm
import com.kienhoang.dualsubreplay.data.sentenceEnd
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

// Live captions on this phone (owner picks 2026-12-14, docs/specs/2026-12-14-live-captions-on-this-phone.md):
// the page video's sound, from the same 16 kHz page tap the Gemini captions use, goes through a pipe to
// Google's on-device speech recognition (ML Kit GenAI Speech Recognition, basic mode, Android 12+). No key,
// no microphone and no RECORD_AUDIO: the sound never leaves the phone. GitHub build only.

/** How often the page tap is drained, as for Gemini (2048-sample blocks, about 128 ms each). */
private const val DEVICE_CHECK_MS = 120L

/** Keep one recognition running across short pauses and buffering; after this long it ends until play. */
private const val DEVICE_PAUSE_KEEP_MS = 12_000L

/** Silence written once when the video pauses, so the recognizer finishes the words it holds. */
private const val PAUSE_SILENCE_MS = 800

/** A recognition that ends sooner than this without a problem waits this long before the next one. */
private const val QUICK_END_MS = 2_000L

/** The phone's own speech recognition needs Android 12 (the basic mode's minimum). */
internal fun deviceSpeechBuilt(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** A recognizer for [tag] ([DeviceSpeechLanguage.tag]) in basic mode, the one most phones have. */
internal fun deviceSpeechRecognizer(tag: String): SpeechRecognizer =
    SpeechRecognition.getClient(
        speechRecognizerOptions {
            locale = Locale.forLanguageTag(tag)
            preferredMode = SpeechRecognizerOptions.Mode.MODE_BASIC
        },
    )

/** What the phone says about hearing [tag]: [FeatureStatus] (available, downloadable, downloading, unavailable). */
internal suspend fun deviceSpeechStatus(tag: String): Int {
    if (!deviceSpeechBuilt()) return FeatureStatus.UNAVAILABLE
    return try {
        deviceSpeechRecognizer(tag).use { it.checkStatus() }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        deviceSpeechFailed("status", error)
        FeatureStatus.UNAVAILABLE
    } catch (error: LinkageError) {
        deviceSpeechFailed("status", error)
        FeatureStatus.UNAVAILABLE
    }
}

/**
 * Notes in Report a problem's log why Google's speech recognition failed. Its calls can end with any
 * exception, also a checked one it doesn't declare (a gRPC status from the phone's speech service crashed
 * the app on a OnePlus Ace 5, 2026-12-14), so callers catch every Exception and say "can't" instead.
 */
internal fun deviceSpeechFailed(
    step: String,
    error: Throwable,
) {
    val code = (error as? GenAiException)?.errorCode?.let { " $it" }.orEmpty()
    ProblemLog.record(ProblemArea.CAPTIONS, "on-device $step$code: ${error.message ?: error.javaClass.simpleName}")
}

/** Downloads [tag]'s speech model; the flow ends after [DownloadStatus.DownloadCompleted] or a failure. */
internal fun deviceSpeechDownload(recognizer: SpeechRecognizer): Flow<DownloadStatus> = recognizer.download()

/** The live captions' problem for the recognizer's [errorCode] ([GenAiException.ErrorCode]). */
internal fun deviceSpeechProblem(errorCode: Int): AiSubtitleProblem =
    when (errorCode) {
        GenAiException.ErrorCode.NOT_AVAILABLE,
        GenAiException.ErrorCode.NOT_SUPPORTED,
        GenAiException.ErrorCode.FEATURE_NOT_FOUND,
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
        -> AiSubtitleProblem.VIDEO_UNAVAILABLE
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> AiSubtitleProblem.NETWORK
        GenAiException.ErrorCode.BUSY -> AiSubtitleProblem.BUSY
        else -> AiSubtitleProblem.FAILED
    }

/**
 * Whether a finished piece the recognizer sends is a row of its own. Without any full stop in it (some
 * languages come unpunctuated) a piece ends where the speaker paused, which is the best cut there is;
 * with punctuation, an unfinished end waits for the next piece like Gemini's turns do.
 */
internal fun devicePieceIsRow(text: String): Boolean = text.isNotBlank() && sentenceEnd(text) == null

/**
 * Captions [work]'s video with the phone's own recognition while it plays on screen. One recognition runs
 * until the video stays paused for [DEVICE_PAUSE_KEEP_MS] or the recognizer ends it, then the next starts
 * on play. A problem stops listening and says why.
 */
internal suspend fun listenOnDevice(work: LiveAudioWork) {
    val tag = work.request.deviceLocale ?: throw AiSubtitleException(AiSubtitleProblem.VIDEO_UNAVAILABLE, "no language")
    if (!deviceSpeechBuilt()) throw AiSubtitleException(AiSubtitleProblem.VIDEO_UNAVAILABLE, "Android ${Build.VERSION.SDK_INT}")
    while (currentCoroutineContext().isActive) {
        work.sendingActive.first { it }
        work.resetSilenceClock()
        val startedAt = SystemClock.elapsedRealtime()
        val ended = oneRecognition(work, tag)
        if (ended != null) throw AiSubtitleException(ended, work.detail)
        // A recognizer that ends at once again and again must not spin: wait a little before the next one.
        if (SystemClock.elapsedRealtime() - startedAt < QUICK_END_MS) delay(QUICK_END_MS)
    }
}

/** One recognition from a fresh pipe: null when it ended cleanly (long pause, recognizer done), else why it failed. */
private suspend fun oneRecognition(
    work: LiveAudioWork,
    tag: String,
): AiSubtitleProblem? {
    val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
    val recognizer = deviceSpeechRecognizer(tag)
    val assembler = LiveTranscriptAssembler()
    var problem: AiSubtitleProblem? = null
    try {
        coroutineScope {
            val output = ParcelFileDescriptor.AutoCloseOutputStream(writeEnd)
            val writer =
                launch(Dispatchers.IO) {
                    try {
                        if (!writeWhilePlaying(work, output)) problem = AiSubtitleProblem.NO_SPEECH
                    } finally {
                        runCatching { output.close() }
                    }
                }
            val request = speechRecognizerRequest { audioSource = AudioSource.fromPfd(readEnd, AudioSource.Mode.STREAMING) }
            recognizer.startRecognition(request).collect { response ->
                when (response) {
                    is SpeechRecognizerResponse.PartialTextResponse -> heardPartial(work, assembler, response.text)
                    is SpeechRecognizerResponse.FinalTextResponse -> heardPiece(work, assembler, response.text)
                    is SpeechRecognizerResponse.ErrorResponse -> {
                        work.detail = "on-device ${response.e.errorCode}: ${response.e.message.orEmpty()}".take(DEVICE_DETAIL_CHARS)
                        if (problem == null) problem = deviceSpeechProblem(response.e.errorCode)
                    }
                    else -> Unit
                }
            }
            writer.cancel()
        }
    } catch (error: GenAiException) {
        work.detail = "on-device ${error.errorCode}: ${error.message.orEmpty()}".take(DEVICE_DETAIL_CHARS)
        problem = problem ?: deviceSpeechProblem(error.errorCode)
    } finally {
        assembler.takeRest().forEach { handOut(work, it) }
        withContext(NonCancellable) {
            runCatching { recognizer.stopRecognition() }
            runCatching { recognizer.close() }
            runCatching { readEnd.close() }
        }
    }
    return problem
}

private fun heardPartial(
    work: LiveAudioWork,
    assembler: LiveTranscriptAssembler,
    text: String,
) {
    if (text.isBlank()) return
    assembler.interim(text)
    showLine(work, assembler)
    assembler.takeInterimSentences().forEach { handOut(work, it) }
}

/** A finished piece: its sentences go to the transcript list, and a piece without punctuation is one row. */
private fun heardPiece(
    work: LiveAudioWork,
    assembler: LiveTranscriptAssembler,
    text: String,
) {
    if (text.isBlank()) return
    assembler.final(text)
    showLine(work, assembler)
    assembler.takeSentences().forEach { handOut(work, it) }
    val rest = if (devicePieceIsRow(text)) assembler.takeRest().also { assembler.turnDone() } else assembler.endTurn()
    rest.forEach { handOut(work, it) }
}

private fun showLine(
    work: LiveAudioWork,
    assembler: LiveTranscriptAssembler,
) {
    val snap = assembler.snapshot() ?: return
    val heard = WebVideoBridge.playback.value?.positionMs ?: 0L
    LiveAudioCaptionBridge.show(work.videoId, snap.text, work.languageFor(snap.text), heard, tentativeStart = snap.tentativeStart)
}

/**
 * Drains the page tap every [DEVICE_CHECK_MS] into [output] as 16 kHz 16-bit mono PCM, at the pace the video
 * plays. A pause writes a little silence once, so the last words come out; a pause longer than
 * [DEVICE_PAUSE_KEEP_MS] returns true to end this recognition. False when no sound came for 20 s.
 */
private suspend fun writeWhilePlaying(
    work: LiveAudioWork,
    output: OutputStream,
): Boolean {
    var pausedSince: Long? = null
    while (currentCoroutineContext().isActive) {
        delay(DEVICE_CHECK_MS)
        if (!work.sendingActive.value) {
            val now = SystemClock.elapsedRealtime()
            if (pausedSince == null) {
                pausedSince = now
                if (!write(output, ShortArray(LIVE_AUDIO_SEND_RATE * PAUSE_SILENCE_MS / 1_000))) return true
            } else if (now - pausedSince > DEVICE_PAUSE_KEEP_MS) {
                return true
            }
            continue
        }
        if (pausedSince != null) {
            pausedSince = null
            work.resetSilenceClock()
        }
        val drained = work.drain() ?: return false
        if (drained.samples.isEmpty() || drained.sampleRate <= 0) continue
        val sound =
            if (drained.sampleRate ==
                LIVE_AUDIO_SEND_RATE
            ) {
                drained.samples
            } else {
                resamplePcm(drained.samples, drained.sampleRate, LIVE_AUDIO_SEND_RATE)
            }
        if (!write(output, sound)) return true
    }
    return true
}

/** False once the recognizer closed its end of the pipe. */
private fun write(
    output: OutputStream,
    sound: ShortArray,
): Boolean =
    try {
        output.write(pcmBytes(sound))
        output.flush()
        true
    } catch (_: IOException) {
        false
    }

private const val DEVICE_DETAIL_CHARS = 160
