package com.kienhoang.dualsubreplay.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog

/** What Shadowing is doing now; the subtitle panel shows it. */
internal enum class ShadowingPhase { IDLE, LISTENING, PLAYING }

internal const val SHADOWING_PERMISSION = Manifest.permission.RECORD_AUDIO

/**
 * Settings → Study tools → Play mode → Shadowing (owner pick 2026-12-08, an idea from LinguaCap,
 * english-trainer and lingotube): after a line, records the learner saying it and plays their voice
 * back. The recording lives only in memory for that one turn: it is never saved, sent or kept.
 *
 * Runs on its own thread; [onEnd] is called on the main thread once the turn is over (also when it
 * could not start). A newer [start] or [cancel] ends a turn without calling its [onEnd].
 */
internal class ShadowingVoice(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var turn = 0L

    @Volatile private var finishEarly = false

    var phase by mutableStateOf(ShadowingPhase.IDLE)
        private set

    val active: Boolean get() = phase != ShadowingPhase.IDLE

    fun permitted(): Boolean = appContext.checkSelfPermission(SHADOWING_PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Listens for the learner's turn on a line of [lineMs], plays their voice back, then calls [onEnd].
     * Returns false, without calling [onEnd], when the microphone is not allowed.
     */
    fun start(
        lineMs: Long,
        onEnd: () -> Unit,
    ): Boolean {
        if (!permitted()) return false
        val token = ++turn
        finishEarly = false
        phase = ShadowingPhase.LISTENING
        Thread({ runTurn(token, lineMs, onEnd) }, "Shadowing").start()
        return true
    }

    /** The learner is done speaking (the Done button): play their voice back now. */
    fun finishListening() {
        finishEarly = true
    }

    /** Ends the turn at once, with no playback and no [start]'s onEnd (the learner played or sought). */
    fun cancel() {
        turn++
        phase = ShadowingPhase.IDLE
    }

    private fun current(token: Long): Boolean = token == turn

    private fun runTurn(
        token: Long,
        lineMs: Long,
        onEnd: () -> Unit,
    ) {
        val voice =
            try {
                record(token, lineMs)
            } catch (error: RuntimeException) {
                ProblemLog.record(ProblemArea.STUDY_TOOLS, "SHADOWING_RECORD_${error.javaClass.simpleName}")
                null
            }
        if (voice != null && current(token)) {
            main.post { if (current(token)) phase = ShadowingPhase.PLAYING }
            try {
                play(token, voice)
            } catch (error: RuntimeException) {
                ProblemLog.record(ProblemArea.STUDY_TOOLS, "SHADOWING_PLAY_${error.javaClass.simpleName}")
            }
        }
        main.post {
            if (!current(token)) return@post
            phase = ShadowingPhase.IDLE
            onEnd()
        }
    }

    /** Records until [ShadowingTurnDetector] ends the turn; the voice part, made louder, or null. */
    @SuppressLint("MissingPermission") // start() checks the permission; a refusal since then throws and is caught.
    private fun record(
        token: Long,
        lineMs: Long,
    ): ShortArray? {
        val frame = SHADOWING_SAMPLE_RATE * SHADOWING_FRAME_MS / MS_PER_SECOND
        val minBuffer = AudioRecord.getMinBufferSize(SHADOWING_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder =
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SHADOWING_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, frame * 2 * BUFFER_FRAMES),
            )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            ProblemLog.record(ProblemArea.STUDY_TOOLS, "SHADOWING_RECORDER_UNINITIALIZED")
            return null
        }
        val detector = ShadowingTurnDetector(lineMs)
        val samples = ShortArray((SHADOWING_SAMPLE_RATE * shadowingMaxMs(lineMs) / MS_PER_SECOND).toInt() + frame)
        var count = 0
        var step = ShadowingStep.LISTEN
        try {
            recorder.startRecording()
            while (current(token) && step == ShadowingStep.LISTEN && count + frame <= samples.size) {
                val read = recorder.read(samples, count, frame)
                if (read <= 0) break
                step = detector.feed(shadowingLevel(samples, count, read))
                count += read
                if (finishEarly) step = if (detector.take != null) ShadowingStep.SPOKE else ShadowingStep.SILENT
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        val take = detector.take
        if (!current(token) || step == ShadowingStep.SILENT || take == null) return null
        val range = shadowingPlaybackRange(take, count)
        if (range.isEmpty()) return null
        val voice = samples.copyOfRange(range.first, range.last + 1)
        val gain = shadowingGain(voice.maxOf { kotlin.math.abs(it.toInt()) })
        if (gain > 1f) {
            for (index in voice.indices) {
                voice[index] = (voice[index] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return voice
    }

    /** Plays [voice] once, stopping early if the turn is called off. */
    private fun play(
        token: Long,
        voice: ShortArray,
    ) {
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setSampleRate(SHADOWING_SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                ).setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(voice.size * 2)
                .build()
        try {
            track.write(voice, 0, voice.size)
            track.play()
            val endMs = voice.size.toLong() * MS_PER_SECOND / SHADOWING_SAMPLE_RATE + PLAYBACK_SETTLE_MS
            val startedAt = System.currentTimeMillis()
            while (current(token) && System.currentTimeMillis() - startedAt < endMs) Thread.sleep(POLL_MS)
            runCatching { track.stop() }
        } finally {
            track.release()
        }
    }

    private companion object {
        const val MS_PER_SECOND = 1_000
        const val BUFFER_FRAMES = 8
        const val POLL_MS = 50L
        const val PLAYBACK_SETTLE_MS = 150L
    }
}
