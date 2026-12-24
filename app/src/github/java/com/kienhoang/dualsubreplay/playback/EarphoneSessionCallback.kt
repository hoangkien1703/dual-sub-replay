package com.kienhoang.dualsubreplay.playback

import android.support.v4.media.session.MediaSessionCompat

/** What earphones, the lock screen and other media controls ask of the page video, sent on through [send]. */
internal class EarphoneSessionCallback(
    private val send: (WebVideoCommand) -> Unit,
) : MediaSessionCompat.Callback() {
    override fun onPlay() = send(WebVideoCommand.Play)

    override fun onPause() = send(WebVideoCommand.Pause)

    override fun onStop() = send(WebVideoCommand.Pause)

    override fun onSeekTo(pos: Long) = send(WebVideoCommand.SeekTo(pos))
}
