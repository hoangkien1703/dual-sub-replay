package com.kienhoang.dualsubreplay.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.annotation.RequiresApi
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.LIVE_AUDIO_SEND_RATE
import com.kienhoang.dualsubreplay.data.LiveAudioDrain
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** A grant belongs to just one session. A delayed service start must never reuse a dismissed page's consent. */
internal object ExploreCapture {
    val captions = LiveAudioSession()
    val playing = MutableStateFlow(false)
    val display = MutableStateFlow("")
    var position = 0L
    var local = false
    var overlay = false

    fun start(
        context: Context,
        grant: Intent,
        file: Boolean,
        showOverlay: Boolean,
    ) {
        val id =
            java.util.UUID
                .randomUUID()
                .toString()
        local = file
        overlay = !file && showOverlay
        playing.value = !file
        display.value = ""
        captions.start(LiveAudioRequest(id))
        try {
            context.startForegroundService(
                Intent(context, ExploreCaptureService::class.java).putExtra("grant", grant).putExtra("id", id),
            )
        } catch (_: RuntimeException) {
            captions.problem(id, AiSubtitleProblem.FAILED)
        }
    }

    fun stop(context: Context) {
        captions.stop(clearSentences = false)
        display.value = ""
        context.stopService(Intent(context, ExploreCaptureService::class.java))
    }
}

class ExploreCaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var projection: MediaProjection? = null
    private var recorder: AudioRecord? = null
    private var sessionId: String? = null
    private val overlay = CaptionOverlay()
    private val callback =
        object : MediaProjection.Callback() {
            override fun onStop() = stopSelf()
        }

    override fun onBind(intent: Intent?) = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val id = intent?.getStringExtra("id")
        if (Build.VERSION.SDK_INT < 29 || id == null || !ExploreCapture.captions.listening(id)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        sessionId = id
        try {
            startForeground(4921, notification())
            val grant = checkNotNull(intent.getParcelableExtra<Intent>("grant"))
            val manager = getSystemService(MediaProjectionManager::class.java)
            val capture = checkNotNull(manager.getMediaProjection(Activity.RESULT_OK, grant))
            projection = capture
            capture.registerCallback(callback, Handler(Looper.getMainLooper()))
            val audio = createRecorder(capture)
            recorder = audio
            audio.startRecording()
            if (ExploreCapture.overlay) overlay.show(this, scope)
            scope.launch { listen(id, audio) }
        } catch (_: RuntimeException) {
            ExploreCapture.captions.problem(id, AiSubtitleProblem.FAILED)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val title = getString(R.string.live_audio_title)
        val channel = "explore_audio"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, title, NotificationManager.IMPORTANCE_LOW))
        val stop =
            PendingIntent.getService(
                this,
                0,
                Intent(this, ExploreCaptureService::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification
            .Builder(this, channel)
            .setSmallIcon(R.drawable.ic_app_logo_mark)
            .setContentTitle(title)
            .setContentText(getString(R.string.live_audio_listening))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.whole_transcript_export_cancel), stop).build())
            .build()
    }

    @RequiresApi(29)
    @SuppressLint("MissingPermission") // The explicit check below runs again after projection consent.
    private fun createRecorder(capture: MediaProjection): AudioRecord {
        check(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val filter =
            AudioPlaybackCaptureConfiguration
                .Builder(capture)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
        if (ExploreCapture.local) filter.addMatchingUid(Process.myUid()) else filter.excludeUid(Process.myUid())
        val format =
            AudioFormat
                .Builder()
                .setSampleRate(LIVE_AUDIO_SEND_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
        return AudioRecord
            .Builder()
            .setAudioPlaybackCaptureConfig(filter.build())
            .setAudioFormat(format)
            .setBufferSizeInBytes(LIVE_AUDIO_SEND_RATE)
            .build()
    }

    private suspend fun listen(
        id: String,
        audio: AudioRecord,
    ) {
        val work =
            LiveAudioWork(
                this,
                LiveAudioRequest(id),
                ExploreCapture.playing,
                ExploreCapture.captions,
                { ExploreCapture.position },
            ) {
                val samples = ShortArray(LIVE_AUDIO_SEND_RATE / 2)
                val count = audio.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
                check(count >= 0)
                if ((0 until count).none { samples[it].toInt() != 0 }) {
                    null
                } else {
                    LiveAudioDrain(LIVE_AUDIO_SEND_RATE, samples.copyOf(count), "playback", true)
                }
            }
        try {
            listenContained(work)
        } finally {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        overlay.hide()
        recorder?.release()
        projection?.unregisterCallback(callback)
        projection?.stop()
        if (ExploreCapture.captions.listening(sessionId)) ExploreCapture.captions.stop(clearSentences = false)
        super.onDestroy()
    }
}
