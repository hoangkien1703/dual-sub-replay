package com.kienhoang.dualsubreplay.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Fullscreen video is a Dialog, a window of its own, so a game controller's buttons went to that
 * window and never reached MainActivity (lion737, Discussion #81, 2026-12-10).
 */
class GameControllerDialogTest {
    @get:Rule val compose = createComposeRule()

    private val actions = mutableListOf<ControllerAction>()

    @After fun clearHandler() {
        GameControllerKeys.handler = null
    }

    @Test fun controllerButtonsPressedWhileADialogIsOpenReachTheVideo() {
        GameControllerKeys.handler = { action ->
            actions += action
            true
        }
        showDialog()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeySync(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y, InputDevice.SOURCE_GAMEPAD))
        instrumentation.sendKeySync(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_Y, InputDevice.SOURCE_GAMEPAD))
        instrumentation.sendKeySync(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L1, InputDevice.SOURCE_GAMEPAD))
        instrumentation.sendKeySync(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_L1, InputDevice.SOURCE_GAMEPAD))
        compose.waitForIdle()
        assertEquals(listOf(ControllerAction.NEXT_WORD, ControllerAction.SAVE_WORD), actions)
    }

    @Test fun keyboardKeysInADialogAreLeftToTheDialog() {
        GameControllerKeys.handler = { action ->
            actions += action
            true
        }
        val window = showDialog()
        compose.runOnUiThread {
            window.callback.dispatchKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y, InputDevice.SOURCE_KEYBOARD))
        }
        assertTrue(actions.isEmpty())
    }

    @Test fun closingTheDialogGivesItsWindowItsOwnInputBack() {
        lateinit var window: Window
        val shown = mutableStateOf(true)
        compose.setContent {
            if (shown.value) {
                Dialog(onDismissRequest = {}) {
                    GameControllerInDialog()
                    window = (LocalView.current.parent as DialogWindowProvider).window
                    Box(Modifier.size(80.dp))
                }
            }
        }
        compose.waitForIdle()
        assertTrue(window.callback is GameControllerWindowCallback)
        compose.runOnUiThread { shown.value = false }
        compose.waitForIdle()
        assertFalse(window.callback is GameControllerWindowCallback)
    }

    private fun showDialog(): Window {
        lateinit var window: Window
        compose.setContent {
            Dialog(onDismissRequest = {}) {
                GameControllerInDialog()
                window = (LocalView.current.parent as DialogWindowProvider).window
                Box(Modifier.size(80.dp))
            }
        }
        compose.waitForIdle()
        return window
    }

    private fun key(
        action: Int,
        code: Int,
        source: Int,
    ): KeyEvent {
        val now = SystemClock.uptimeMillis()
        // An id no device has, so the event's own source decides (InputDevice.getDevice gives null).
        return KeyEvent(now, now, action, code, 0, 0, UNKNOWN_DEVICE_ID, 0, 0, source)
    }

    private companion object {
        const val UNKNOWN_DEVICE_ID = 987_654
    }
}
