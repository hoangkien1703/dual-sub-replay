package com.kienhoang.dualsubreplay.playback

import android.content.Intent
import android.support.v4.media.session.MediaSessionCompat
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog

/**
 * What earphones, the lock screen and other media controls ask of the page video, sent on through [send].
 *
 * Android's own handling of a key press trusts the session's last state, which can be a moment behind the
 * page: it drops a Play it thinks is not needed and picks the wrong half of a one-button press. So key
 * presses are read here, and the page decides what a one-button press means.
 */
internal class EarphoneSessionCallback(
    private val send: (WebVideoCommand) -> Unit,
    private val onPress: (WebVideoCommand) -> Unit = {},
) : MediaSessionCompat.Callback() {
    override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
        val event = IntentCompat.getParcelableExtra(mediaButtonEvent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        val command = event?.let { earphoneCommand(it.keyCode) } ?: return super.onMediaButtonEvent(mediaButtonEvent)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            onPress(command)
            send(command)
        }
        return true
    }

    override fun onPlay() = send(WebVideoCommand.Play)

    override fun onPause() = send(WebVideoCommand.Pause)

    override fun onStop() = send(WebVideoCommand.Pause)

    override fun onSeekTo(pos: Long) = send(WebVideoCommand.SeekTo(pos))
}

/** Null for keys Android handles as before. */
private fun earphoneCommand(keyCode: Int): WebVideoCommand? =
    when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> WebVideoCommand.Play
        KeyEvent.KEYCODE_MEDIA_PAUSE -> WebVideoCommand.Pause
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> WebVideoCommand.Toggle
        else -> null
    }

/** Long enough for the page to answer and for a refused start to show. */
internal const val EARPHONE_PRESS_CHECK_MS = 3_000L

private const val MAX_LINES_PER_RUN = 5

/**
 * The problem log's line for an earphone press that did not do its job (owner report 2026-12-24,
 * docs/specs/2026-12-24-earphone-button.md), or null when it worked. It goes by the page's own [answer],
 * never by the app's last look, which can be behind. "Already" means the earphones asked for what the video
 * did anyway (many send Pause when taken out of the ear); "again" that the press worked and something, a tap
 * included, undid it within [EARPHONE_PRESS_CHECK_MS]. A key press that did nothing and left no line never
 * reached the app. Never says which video.
 */
internal fun earphoneProblem(
    command: WebVideoCommand,
    answer: WebVideoAnswer?,
    after: WebVideoPlayback?,
): String? {
    val key =
        when (command) {
            WebVideoCommand.Play -> "play"
            WebVideoCommand.Pause -> "pause"
            WebVideoCommand.Toggle -> "one button"
            is WebVideoCommand.SeekTo -> return null
        }
    if (answer == null) return "$key: no video"
    val wantPaused = (if (command == WebVideoCommand.Toggle) answer.toggledTo else command) == WebVideoCommand.Pause
    val result =
        when {
            answer.isPaused != wantPaused -> "still ${word(answer.isPaused)}"
            answer.wasPaused == wantPaused -> "already ${word(wantPaused)}"
            after != null && after.paused != wantPaused -> "worked, then ${word(after.paused)} again"
            else -> return null
        }
    return "$key while ${word(answer.wasPaused)}: $result"
}

private fun word(paused: Boolean): String = if (paused) "paused" else "playing"

/** Writes [earphoneProblem]'s lines, a few per app run so they never push other problems out of the log. */
internal class EarphonePressLog(
    private val report: (String) -> Unit = { ProblemLog.record(ProblemArea.EARPHONE_BUTTON, it) },
) {
    private var lines = 0

    fun onChecked(
        command: WebVideoCommand,
        answer: WebVideoAnswer?,
        after: WebVideoPlayback?,
    ) {
        if (lines >= MAX_LINES_PER_RUN) return
        val problem = earphoneProblem(command, answer, after) ?: return
        lines += 1
        report(problem)
    }

    companion object {
        val Shared = EarphonePressLog()
    }
}
