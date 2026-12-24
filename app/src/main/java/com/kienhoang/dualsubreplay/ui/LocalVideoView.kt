package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.widget.VideoView

/**
 * Where a local video is, and whether it should play, kept while Android takes its player away:
 * with another app in front the video's surface goes, and the player is made again on the way back.
 */
internal class LocalPlaybackPlace(
    startMs: Long,
) {
    /** True while a player is prepared; without one, its time reads as 0 and means nothing. */
    var ready = false
        private set
    var positionMs = startMs
        private set
    var durationMs = 0L
        private set

    /** Whether the video plays once a player is ready. The first one always does. */
    var plays = true
        private set

    /** Nothing is saved before the first player: its time is not known yet. */
    private var opened = false

    /** True after the app left the screen, whose own pause is not the learner's. */
    private var away = false

    /** A player is ready: it goes to [positionMs] and plays when [plays]. */
    fun prepared(durationMs: Long) {
        ready = true
        opened = true
        away = false
        if (durationMs > 0L) this.durationMs = durationMs
        // At the very end there is nothing left to play: Play starts again from the beginning.
        if (this.durationMs > 0L && positionMs >= this.durationMs - END_MS) positionMs = 0L
    }

    /** Where the player is now; ignored while there is none. */
    fun tick(
        positionMs: Long,
        playing: Boolean,
    ) {
        if (!ready) return
        this.positionMs = positionMs
        if (!away) plays = playing
    }

    fun movedTo(positionMs: Long) {
        this.positionMs = positionMs.coerceAtLeast(0L)
    }

    /** The learner pressed play or pause, also while no player is ready. */
    fun asked(play: Boolean) {
        away = false
        plays = play
    }

    /** The app leaves the screen: what plays now plays on when the learner comes back. */
    fun leaving(playing: Boolean) {
        if (ready) plays = playing
        away = true
    }

    fun released() {
        ready = false
    }

    /** The place to remember for the next open, or null when the video never opened. */
    fun placeToSave(): Long? = positionMs.takeIf { opened }
}

private const val END_MS = 500L

/**
 * What Explore's file picker offers: videos, and sound on its own such as an MP3 podcast (jhonecard,
 * Discussion #81). Some phones call an Ogg sound file `application/ogg`.
 */
internal val LOCAL_MEDIA_TYPES = arrayOf("video/*", "audio/*", "application/ogg")

/**
 * True when the file [player] opened has no picture. A video can say 0 for its width until its first
 * picture is there, so its tracks decide; when they can't be read, it counts as a video.
 */
internal fun isSoundOnly(player: MediaPlayer): Boolean =
    player.videoWidth == 0 &&
        runCatching {
            player.trackInfo.none { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO }
        }.getOrDefault(false)

/**
 * Explore's local video. It goes to the exact time asked for (a plain [VideoView] goes to the last
 * key frame before it, often seconds early, in an earlier line), and it keeps its place, its speed
 * and whether it plays when Android takes the player away.
 */
@SuppressLint("ViewConstructor")
internal class LocalVideoView(
    context: Context,
    startMs: Long,
) : VideoView(context) {
    var onVideoSize: (Int, Int) -> Unit = { _, _ -> }
    val place = LocalPlaybackPlace(startMs)
    private var player: MediaPlayer? = null

    /** Playback speed. A paused player only gets it when it plays, because setting it starts the video. */
    var speed = 1f
        set(value) {
            field = value
            if (isPlaying) applySpeed()
        }

    init {
        holder.addCallback(
            object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) = Unit

                override fun surfaceChanged(
                    holder: SurfaceHolder,
                    format: Int,
                    width: Int,
                    height: Int,
                ) {
                    // VideoView owns MediaPlayer's size listener. Read decoded dimensions,
                    // not the potentially scaled surface bounds supplied to this callback.
                    player?.let { onVideoSize(it.videoWidth, it.videoHeight) }
                }

                // VideoView lets its player go here too.
                override fun surfaceDestroyed(holder: SurfaceHolder) = playerGone()
            },
        )
    }

    /** [mediaPlayer] can play: back to the place the video was at, playing if it was. */
    fun onPlayerReady(mediaPlayer: MediaPlayer) {
        player = mediaPlayer
        onVideoSize(mediaPlayer.videoWidth, mediaPlayer.videoHeight)
        place.prepared(mediaPlayer.duration.toLong())
        if (place.positionMs > 0L) seekTo(place.positionMs.toInt())
        if (place.plays) start()
    }

    fun playerGone() {
        player = null
        place.released()
    }

    /** The app leaves the screen: pauses, and remembers whether the video was playing. */
    fun leave() {
        rememberPlace()
        place.leaving(isPlaying)
        super.pause()
    }

    /** Reads the player's time into [place]. */
    fun rememberPlace() {
        if (place.ready) place.tick(currentPosition.toLong().coerceAtLeast(0L), isPlaying)
    }

    override fun seekTo(msec: Int) {
        place.movedTo(msec.toLong())
        player?.takeIf { place.ready }?.seekTo(place.positionMs, MediaPlayer.SEEK_CLOSEST)
    }

    override fun start() {
        place.asked(play = true)
        if (!place.ready) return
        super.start()
        applySpeed()
    }

    override fun pause() {
        place.asked(play = false)
        if (place.ready) super.pause()
    }

    override fun stopPlayback() {
        playerGone()
        super.stopPlayback()
    }

    private fun applySpeed() {
        // Some files or phones refuse a speed; the video then plays on at its own.
        runCatching { player?.let { if (it.playbackParams.speed != speed) it.playbackParams = it.playbackParams.setSpeed(speed) } }
    }
}
