package com.kienhoang.dualsubreplay.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.kienhoang.dualsubreplay.data.GEMINI_AUDIO_RATE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val RATE = GEMINI_AUDIO_RATE
private const val CHUNK = RATE / 40
private const val PCM = AudioFormat.ENCODING_PCM_16BIT

/** Poll nonblocking so cancellation releases the hardware even when no samples arrive. */
internal suspend fun Context.recordTurn(stop: () -> Boolean): ShortArray =
    withContext(Dispatchers.IO) {
        check(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val samples = ShortArray(RATE * 15)
        val channel = AudioFormat.CHANNEL_IN_MONO
        val size = AudioRecord.getMinBufferSize(RATE, channel, PCM)
        check(size > 0)
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, channel, PCM, maxOf(size, CHUNK * 8))
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            var count = 0
            val deadline = android.os.SystemClock.elapsedRealtime() + 15000L
            while (!stop() && count < samples.size && android.os.SystemClock.elapsedRealtime() < deadline) {
                val read = mic.read(samples, count, minOf(CHUNK, samples.size - count), AudioRecord.READ_NON_BLOCKING)
                check(read >= 0)
                count += read
                delay(if (read == 0) 15L else 1L)
            }
            check(count >= RATE / 5)
            samples.copyOf(count)
        } finally {
            mic.release()
        }
    }

internal suspend fun replayTurn(samples: ShortArray) =
    withContext(Dispatchers.IO) {
        val format =
            AudioFormat
                .Builder()
                .setEncoding(PCM)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        val player =
            AudioTrack
                .Builder()
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
        try {
            check(player.write(samples, 0, samples.size) == samples.size)
            player.play()
            val deadline = android.os.SystemClock.elapsedRealtime() + 17000L
            while (player.playbackHeadPosition < samples.size && android.os.SystemClock.elapsedRealtime() < deadline) delay(25)
        } finally {
            player.release()
        }
    }
