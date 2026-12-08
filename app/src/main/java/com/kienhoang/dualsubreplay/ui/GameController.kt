package com.kienhoang.dualsubreplay.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand

// A game controller on a phone or tablet (lion737, Discussion #81, 2026-12-08; spec
// 2026-12-08-game-controller-known-words-fixed-word-bar.md). The TV layout keeps its own remote keys.

/** What a game controller button does on the video. */
internal enum class ControllerAction {
    TOGGLE_PLAY,
    PREVIOUS_LINE,
    NEXT_LINE,
    REPLAY_LINE,
    PREVIOUS_WORD,
    NEXT_WORD,
    TOGGLE_TRANSLATION,
}

/**
 * What [keyCode] does, or null to leave it to Android: the D-pad's ◀ ▶ move between lines, ▲ shows
 * or hides the translation and ▼ replays the line; A (or Start) plays or pauses, B replays the line,
 * and X / Y (or L1 / R1) pick the previous / next word of the line on the video.
 */
internal fun controllerAction(keyCode: Int): ControllerAction? =
    when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START -> ControllerAction.TOGGLE_PLAY
        KeyEvent.KEYCODE_DPAD_LEFT -> ControllerAction.PREVIOUS_LINE
        KeyEvent.KEYCODE_DPAD_RIGHT -> ControllerAction.NEXT_LINE
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_DOWN -> ControllerAction.REPLAY_LINE
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_L1 -> ControllerAction.PREVIOUS_WORD
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_R1 -> ControllerAction.NEXT_WORD
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_SELECT -> ControllerAction.TOGGLE_TRANSLATION
        else -> null
    }

/** Whether input [sources] (an [InputDevice]'s or an event's) belong to a game controller. */
internal fun isGameControllerSource(sources: Int): Boolean =
    (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
        (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK

/** The D-pad key a controller's hat (its D-pad sent as two axes) points at, or null when it is let go. */
internal fun hatKeyCode(
    x: Float,
    y: Float,
): Int? =
    when {
        x <= -HAT_PRESSED -> KeyEvent.KEYCODE_DPAD_LEFT
        x >= HAT_PRESSED -> KeyEvent.KEYCODE_DPAD_RIGHT
        y <= -HAT_PRESSED -> KeyEvent.KEYCODE_DPAD_UP
        y >= HAT_PRESSED -> KeyEvent.KEYCODE_DPAD_DOWN
        else -> null
    }

private const val HAT_PRESSED = 0.5f

/** The line's first or last word for [direction] +1 / -1 with nothing picked, else the next or previous word; null with no words. */
internal fun steppedWord(
    tokens: List<AnalyzedToken>,
    selected: IntRange?,
    direction: Int,
): Int? {
    val words = tokens.indices.filter { index -> tokens[index].text.any(Char::isLetterOrDigit) }
    if (words.isEmpty()) return null
    return when {
        selected == null -> if (direction > 0) words.first() else words.last()
        direction > 0 -> words.firstOrNull { it > selected.last } ?: selected.last
        else -> words.lastOrNull { it < selected.first } ?: selected.first
    }
}

/** The TV remote's line action for a controller's line action. */
private fun ControllerAction.lineAction(): TvRemoteAction? =
    when (this) {
        ControllerAction.PREVIOUS_LINE -> TvRemoteAction.PREVIOUS_LINE
        ControllerAction.NEXT_LINE -> TvRemoteAction.NEXT_LINE
        ControllerAction.REPLAY_LINE -> TvRemoteAction.REPLAY_LINE
        else -> null
    }

/**
 * Hands a game controller's buttons to the video. [handler] is set while a phone layout shows a
 * video; keys from other devices (a keyboard, a TV remote) never reach it. A button whose press it
 * took also has its release taken, so the page never sees half a press.
 */
internal object GameControllerKeys {
    /** Acts on a controller button and says whether it took it. */
    var handler: ((ControllerAction) -> Boolean)? = null

    private val taken = mutableSetOf<Int>()
    private var hatKey: Int? = null

    fun dispatch(event: KeyEvent): Boolean {
        val act = handler
        if (act == null || !isGameControllerSource(event.device?.sources ?: event.source)) return taken.remove(event.keyCode)
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                val action = controllerAction(event.keyCode) ?: return false
                val took = if (event.repeatCount > 0) event.keyCode in taken else act(action)
                if (took) taken += event.keyCode
                took
            }
            KeyEvent.ACTION_UP -> taken.remove(event.keyCode)
            else -> false
        }
    }

    /** A D-pad sent as hat axes acts once each time it is pushed a new way; the sticks are left to Android. */
    fun dispatchMotion(event: MotionEvent): Boolean {
        val act = handler ?: return false
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE) return false
        val key = hatKeyCode(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
        val previous = hatKey
        hatKey = key
        if (key == null) return previous != null
        if (key != previous) controllerAction(key)?.let(act)
        return true
    }
}

/** Gives the game controller's buttons to the video while [enabled] (a phone layout, not the TV layout). */
@Composable
internal fun BindGameController(
    state: DualSubUiState,
    webController: YouTubeWebController,
    enabled: Boolean,
    onCaptionVisibilityChange: (original: Boolean, visibility: CaptionVisibility) -> Unit,
) {
    val selection = LocalPhraseSelection.current
    val currentState by rememberUpdatedState(state)
    val currentOnCaptionVisibilityChange by rememberUpdatedState(onCaptionVisibilityChange)
    // ▲ / Select: the translation shows always or never, as the gear popup's Show while playing sets it.
    val toggleTranslation = {
        val shown = currentState.translatedVisibility != CaptionVisibility.NEVER
        currentOnCaptionVisibilityChange(false, if (shown) CaptionVisibility.NEVER else CaptionVisibility.ALWAYS)
    }
    DisposableEffect(webController, selection, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val handler = { action: ControllerAction ->
            val video = currentState.activeVideoId != null
            if (video) runControllerAction(action, currentState, webController, selection, toggleTranslation)
            video
        }
        GameControllerKeys.handler = handler
        onDispose { if (GameControllerKeys.handler === handler) GameControllerKeys.handler = null }
    }
}

private fun runControllerAction(
    action: ControllerAction,
    state: DualSubUiState,
    webController: YouTubeWebController,
    selection: PhraseSelectionController?,
    toggleTranslation: () -> Unit,
) {
    val playback = WebVideoBridge.playback.value
    when (action) {
        ControllerAction.TOGGLE_PLAY -> if (playback != null) WebVideoBridge.toggle() else WebVideoBridge.send(WebVideoCommand.Play)
        ControllerAction.PREVIOUS_LINE, ControllerAction.NEXT_LINE, ControllerAction.REPLAY_LINE ->
            action.lineAction()?.let { line ->
                tvLineStartMs(state.segments.map { it.startMs }, state.currentIndex, playback?.positionMs, line)
                    ?.let { webController.replayFrom(it / 1_000f) }
            }
        ControllerAction.PREVIOUS_WORD -> selection?.stepWord(-1)
        ControllerAction.NEXT_WORD -> selection?.stepWord(1)
        ControllerAction.TOGGLE_TRANSLATION -> toggleTranslation()
    }
}
