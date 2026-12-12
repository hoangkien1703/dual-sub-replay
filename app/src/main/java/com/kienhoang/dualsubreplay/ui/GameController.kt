package com.kienhoang.dualsubreplay.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand

// A game controller on a phone or tablet (lion737, Discussion #81, 2026-12-08; spec
// 2026-12-08-game-controller-and-known-words.md). The TV layout keeps its own remote keys.

/** What a game controller button does on the video. */
internal enum class ControllerAction {
    TOGGLE_PLAY,
    PREVIOUS_LINE,
    NEXT_LINE,
    REPLAY_LINE,
    PREVIOUS_WORD,
    NEXT_WORD,
    TOGGLE_TRANSLATION,
    SAVE_WORD,
    SEND_WORD_TO_ANKI,
    IGNORE_WORD,
    MARK_WORD_KNOWN,
}

/** What a controller's shoulder button or trigger does to the picked word (lion737, #81, 2026-12-09). */
internal enum class ControllerWordAction {
    SAVE_TO_PRACTICE,
    SEND_TO_ANKI,
    IGNORE,
    MARK_KNOWN,
}

/**
 * What [keyCode] does, or null to leave it to Android: the D-pad's ◀ ▶ move between lines, ▲ shows
 * or hides the translation and ▼ replays the line; A (or Start) plays or pauses, B replays the line,
 * and X / Y pick the previous / next word of the line on the video. The shoulder buttons act on the
 * picked word: L1 saves it to Practice, R1 sends it to Anki, L2 ignores it and R2 marks it known.
 */
internal fun controllerAction(keyCode: Int): ControllerAction? =
    when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START -> ControllerAction.TOGGLE_PLAY
        KeyEvent.KEYCODE_DPAD_LEFT -> ControllerAction.PREVIOUS_LINE
        KeyEvent.KEYCODE_DPAD_RIGHT -> ControllerAction.NEXT_LINE
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_DOWN -> ControllerAction.REPLAY_LINE
        KeyEvent.KEYCODE_BUTTON_X -> ControllerAction.PREVIOUS_WORD
        KeyEvent.KEYCODE_BUTTON_Y -> ControllerAction.NEXT_WORD
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_SELECT -> ControllerAction.TOGGLE_TRANSLATION
        KeyEvent.KEYCODE_BUTTON_L1 -> ControllerAction.SAVE_WORD
        KeyEvent.KEYCODE_BUTTON_R1 -> ControllerAction.SEND_WORD_TO_ANKI
        KeyEvent.KEYCODE_BUTTON_L2 -> ControllerAction.IGNORE_WORD
        KeyEvent.KEYCODE_BUTTON_R2 -> ControllerAction.MARK_WORD_KNOWN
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

/** L2 and R2, which many controllers send as an axis, a key, or both. */
private fun ControllerAction.isTrigger(): Boolean = this == ControllerAction.IGNORE_WORD || this == ControllerAction.MARK_WORD_KNOWN

/** A trigger's key and axis reports closer together than this are one pull. */
private const val SAME_PULL_MS = 300L

/** How far a trigger must be pulled to count as pressed, and let go to count as released again. */
private const val TRIGGER_PRESSED = 0.6f
private const val TRIGGER_RELEASED = 0.3f

/**
 * Whether a trigger reading [value] is pressed, given it [was] pressed before: many controllers send
 * L2 / R2 only as axes, so a pull past [TRIGGER_PRESSED] presses it and a release below
 * [TRIGGER_RELEASED] lets it go (the gap keeps a half-pulled trigger from firing twice).
 */
internal fun triggerPressed(
    value: Float,
    was: Boolean,
): Boolean = if (was) value > TRIGGER_RELEASED else value >= TRIGGER_PRESSED

/** The word action of a controller action, or null for the line and play buttons. */
internal fun ControllerAction.wordAction(): ControllerWordAction? =
    when (this) {
        ControllerAction.SAVE_WORD -> ControllerWordAction.SAVE_TO_PRACTICE
        ControllerAction.SEND_WORD_TO_ANKI -> ControllerWordAction.SEND_TO_ANKI
        ControllerAction.IGNORE_WORD -> ControllerWordAction.IGNORE
        ControllerAction.MARK_WORD_KNOWN -> ControllerWordAction.MARK_KNOWN
        else -> null
    }

/**
 * The line's first or last word for [direction] +1 / -1 with nothing picked, else the next or previous
 * word; null with no words. Words [skip] names (known or ignored ones) are passed over, unless the
 * picked word is one of them: then the step still leaves it.
 */
internal fun steppedWord(
    tokens: List<AnalyzedToken>,
    selected: IntRange?,
    direction: Int,
    skip: (AnalyzedToken) -> Boolean = { false },
): Int? {
    val words = tokens.indices.filter { index -> tokens[index].text.any(Char::isLetterOrDigit) && !skip(tokens[index]) }
    if (words.isEmpty()) return selected?.first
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

    /** Told about the first controller button the app sees, so Settings can list Game controller. */
    var onSeen: (() -> Unit)? = null

    private fun seen() {
        onSeen?.let { tell ->
            onSeen = null
            tell()
        }
    }

    private val taken = mutableSetOf<Int>()
    private var hatKey: Int? = null
    private var leftTrigger = false
    private var rightTrigger = false
    private val triggerFiredAt = mutableMapOf<ControllerAction, Pair<Boolean, Long>>()

    /**
     * Whether a trigger's pull at [time] should act: a controller that sends L2 / R2 both as a key and
     * as an axis reports one pull twice, and Ignore / Mark known would then undo themselves.
     */
    private fun firstReport(
        action: ControllerAction,
        fromAxis: Boolean,
        time: Long,
    ): Boolean {
        val last = triggerFiredAt[action]
        if (last != null && last.first != fromAxis && time - last.second < SAME_PULL_MS) return false
        triggerFiredAt[action] = fromAxis to time
        return true
    }

    fun dispatch(event: KeyEvent): Boolean {
        if (controllerAction(event.keyCode) != null && isGameControllerSource(event.device?.sources ?: event.source)) seen()
        val act = handler
        if (act == null || !isGameControllerSource(event.device?.sources ?: event.source)) return taken.remove(event.keyCode)
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                val action = controllerAction(event.keyCode) ?: return false
                val took =
                    when {
                        event.repeatCount > 0 -> event.keyCode in taken
                        action.isTrigger() && !firstReport(action, fromAxis = false, event.eventTime) -> true
                        else -> act(action)
                    }
                if (took) taken += event.keyCode
                took
            }
            KeyEvent.ACTION_UP -> taken.remove(event.keyCode)
            else -> false
        }
    }

    /**
     * A D-pad sent as hat axes acts once each time it is pushed a new way, and L2 / R2 sent as trigger
     * axes act once per pull; the sticks are left to Android.
     */
    fun dispatchMotion(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) seen()
        val act = handler ?: return false
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE) return false
        val triggers = dispatchTriggers(event, act)
        val key = hatKeyCode(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
        val previous = hatKey
        hatKey = key
        if (key == null) return previous != null || triggers
        if (key != previous) controllerAction(key)?.let(act)
        return true
    }

    /** L2 / R2 as axes (some controllers send BRAKE / GAS instead); true when either moved past its edge. */
    private fun dispatchTriggers(
        event: MotionEvent,
        act: (ControllerAction) -> Boolean,
    ): Boolean {
        val left =
            triggerPressed(maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)), leftTrigger)
        val right =
            triggerPressed(maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)), rightTrigger)
        val changed = left != leftTrigger || right != rightTrigger
        if (left && !leftTrigger && firstReport(ControllerAction.IGNORE_WORD, fromAxis = true, event.eventTime)) {
            act(ControllerAction.IGNORE_WORD)
        }
        if (right && !rightTrigger && firstReport(ControllerAction.MARK_WORD_KNOWN, fromAxis = true, event.eventTime)) {
            act(ControllerAction.MARK_WORD_KNOWN)
        }
        leftTrigger = left
        rightTrigger = right
        return changed
    }
}

/**
 * A dialog window's input with the game controller's buttons taken first, as MainActivity takes them
 * for its own window: a focused window gets the keys, so the activity never sees them while a dialog
 * such as fullscreen video is open (lion737, Discussion #81, 2026-12-10).
 */
internal class GameControllerWindowCallback(
    private val window: Window.Callback,
) : Window.Callback by window {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = GameControllerKeys.dispatch(event) || window.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        GameControllerKeys.dispatchMotion(event) || window.dispatchGenericMotionEvent(event)

    // Default methods in Window.Callback, which delegation would leave out.
    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int,
    ) = window.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = window.onPointerCaptureChanged(hasCapture)
}

/** Call inside a Dialog: its window hands game controller buttons to the video, as the activity's does. */
@Composable
internal fun GameControllerInDialog() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    DisposableEffect(window) {
        val own = window.callback ?: return@DisposableEffect onDispose {}
        val forwarding = GameControllerWindowCallback(own)
        window.callback = forwarding
        onDispose { if (window.callback === forwarding) window.callback = own }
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
    val cursorFlow = LocalPlaybackCursor.current
    val currentState by rememberUpdatedState(state)
    val currentOnCaptionVisibilityChange by rememberUpdatedState(onCaptionVisibilityChange)
    // ▲ / Select: the translation shows always or never, as the gear popup's Show while playing sets it.
    val toggleTranslation = {
        val shown = currentState.translatedVisibility != CaptionVisibility.NEVER
        currentOnCaptionVisibilityChange(false, if (shown) CaptionVisibility.NEVER else CaptionVisibility.ALWAYS)
    }
    DisposableEffect(webController, selection, enabled, cursorFlow) {
        if (!enabled) return@DisposableEffect onDispose {}
        val handler = { action: ControllerAction ->
            val liveState = cursorFlow?.let { currentState.withCursor(it.value) } ?: currentState
            val video = liveState.activeVideoId != null
            if (video) runControllerAction(action, liveState, webController, selection, toggleTranslation)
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
        ControllerAction.SAVE_WORD, ControllerAction.SEND_WORD_TO_ANKI, ControllerAction.IGNORE_WORD, ControllerAction.MARK_WORD_KNOWN ->
            action.wordAction()?.let { selection?.wordAction(it) }
    }
}

/** L1's Save to Practice for the tap bar, following Settings → Flashcards & Anki → Video example for saved words. */
@Composable
internal fun rememberTapBarSave(viewModel: AppViewModel): suspend (WordTap, String) -> Unit {
    val studySettings by rememberStudySettings()
    val videoExample by rememberUpdatedState(studySettings.savedWordVideoExample)
    return remember(viewModel) { { tap, meaning -> viewModel.saveFromTapBar(tap, meaning, videoExample) } }
}
