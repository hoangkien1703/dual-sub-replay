package com.kienhoang.dualsubreplay.playback

import android.content.Intent
import android.os.SystemClock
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
 *
 * Bluetooth earphones pick Play or Pause from what Android tells them, and Android tells them "playing" for
 * as long as any sound output is open ([soundIsOpen]). WebView keeps its output open for some seconds after
 * the video pauses, so a press to continue then arrives as Pause (seen on the owner's phone 2026-12-24).
 * While sound is open a Pause is therefore a one-button press; once it is closed the earphones know better,
 * and Pause (sent when one is taken out of the ear) never starts a video.
 */
internal class EarphoneSessionCallback(
    private val send: (WebVideoCommand) -> Unit,
    private val soundIsOpen: () -> Boolean = { false },
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val onPress: (EarphonePress) -> Unit = {},
) : MediaSessionCompat.Callback() {
    private var lastPressMs: Long? = null

    override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
        val event = IntentCompat.getParcelableExtra(mediaButtonEvent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        val key = event?.let { earphoneCommand(it.keyCode) } ?: return super.onMediaButtonEvent(mediaButtonEvent)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val now = nowMs()
            val sinceLastMs = lastPressMs?.let { now - it }
            lastPressMs = now
            val soundOpen = soundIsOpen()
            val oneButton = key == WebVideoCommand.Pause && soundOpen && !isEcho(sinceLastMs)
            val command = if (oneButton) WebVideoCommand.Toggle else key
            onPress(EarphonePress(key, command, sinceLastMs, soundOpen))
            send(command)
        }
        return true
    }

    /** One press can arrive twice (each earphone sends its own); a person needs longer to press again. */
    private fun isEcho(sinceLastMs: Long?): Boolean = sinceLastMs != null && sinceLastMs < PRESS_ECHO_MS

    override fun onPlay() = send(WebVideoCommand.Play)

    override fun onPause() = send(WebVideoCommand.Pause)

    override fun onStop() = send(WebVideoCommand.Pause)

    override fun onSeekTo(pos: Long) = send(WebVideoCommand.SeekTo(pos))
}

/**
 * A Pause key this soon after another key never starts the video. It was 1.5 s, which also swallowed a quick
 * press to continue, so the owner had to press twice (2026-12-24).
 */
internal const val PRESS_ECHO_MS = 500L

/** One earphone key press: the [key], what it was [sent] to the page as, and what is needed to explain it. */
internal data class EarphonePress(
    val key: WebVideoCommand,
    val sent: WebVideoCommand = key,
    val sinceLastMs: Long? = null,
    val soundOpen: Boolean = false,
)

/**
 * Whether the phone may still tell Bluetooth earphones "playing". Their stream closes a few seconds after the
 * last sound output does, so the output counts as open for [SOUND_CLOSING_MS] more.
 */
internal class SoundOutput(
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var open = false
    private var closedAtMs: Long? = null

    fun onOutputs(count: Int) {
        if (open && count == 0) closedAtMs = nowMs()
        open = count > 0
    }

    fun isOpen(): Boolean = open || closedAtMs?.let { nowMs() - it < SOUND_CLOSING_MS } == true
}

internal const val SOUND_CLOSING_MS = 5_000L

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
    press: EarphonePress,
    answer: WebVideoAnswer?,
    after: WebVideoPlayback?,
): String? {
    val button =
        when (press.key) {
            WebVideoCommand.Play -> "play"
            WebVideoCommand.Pause -> "pause"
            WebVideoCommand.Toggle -> "one button"
            is WebVideoCommand.SeekTo -> return null
        }
    val context = pressContext(press)
    if (answer == null) return "$button: no answer$context"
    val wantPaused = (if (press.sent == WebVideoCommand.Toggle) answer.toggledTo else press.sent) == WebVideoCommand.Pause
    val result =
        when {
            answer.isPaused != wantPaused -> "still ${word(answer.isPaused)}"
            answer.wasPaused == wantPaused -> "already ${word(wantPaused)}"
            after != null && after.paused != wantPaused -> "worked, then ${word(after.paused)} again"
            else -> return null
        }
    return "$button while ${word(answer.wasPaused)}: $result$context"
}

/** Tells a press the app held back from one that came after the sound closed. */
private fun pressContext(press: EarphonePress): String {
    val gap = press.sinceLastMs?.let { ", ${it / 1_000}.${it % 1_000 / 100} s after the last press" }.orEmpty()
    return gap + if (press.soundOpen) ", sound open" else ", sound closed"
}

private fun word(paused: Boolean): String = if (paused) "paused" else "playing"

/** Writes [earphoneProblem]'s lines, a few per app run so they never push other problems out of the log. */
internal class EarphonePressLog(
    private val report: (String) -> Unit = { ProblemLog.record(ProblemArea.EARPHONE_BUTTON, it) },
) {
    private var lines = 0

    fun onChecked(
        press: EarphonePress,
        answer: WebVideoAnswer?,
        after: WebVideoPlayback?,
    ) {
        if (lines >= MAX_LINES_PER_RUN) return
        val problem = earphoneProblem(press, answer, after) ?: return
        lines += 1
        report(problem)
    }

    companion object {
        val Shared = EarphonePressLog()
    }
}
