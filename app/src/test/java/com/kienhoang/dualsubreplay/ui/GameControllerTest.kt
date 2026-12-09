package com.kienhoang.dualsubreplay.ui

import android.view.InputDevice
import android.view.KeyEvent
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameControllerTest {
    @Test
    fun buttonsFollowTheRequestedLayout() {
        assertEquals(ControllerAction.PREVIOUS_LINE, controllerAction(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(ControllerAction.NEXT_LINE, controllerAction(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(ControllerAction.TOGGLE_PLAY, controllerAction(KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(ControllerAction.REPLAY_LINE, controllerAction(KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(ControllerAction.PREVIOUS_WORD, controllerAction(KeyEvent.KEYCODE_BUTTON_X))
        assertEquals(ControllerAction.NEXT_WORD, controllerAction(KeyEvent.KEYCODE_BUTTON_Y))
        assertEquals(ControllerAction.TOGGLE_TRANSLATION, controllerAction(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(ControllerAction.REPLAY_LINE, controllerAction(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test
    fun shoulderButtonsActOnThePickedWord() {
        assertEquals(ControllerAction.SAVE_WORD, controllerAction(KeyEvent.KEYCODE_BUTTON_L1))
        assertEquals(ControllerAction.SEND_WORD_TO_ANKI, controllerAction(KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(ControllerAction.IGNORE_WORD, controllerAction(KeyEvent.KEYCODE_BUTTON_L2))
        assertEquals(ControllerAction.MARK_WORD_KNOWN, controllerAction(KeyEvent.KEYCODE_BUTTON_R2))
        assertEquals(ControllerWordAction.SAVE_TO_PRACTICE, ControllerAction.SAVE_WORD.wordAction())
        assertEquals(ControllerWordAction.SEND_TO_ANKI, ControllerAction.SEND_WORD_TO_ANKI.wordAction())
        assertEquals(ControllerWordAction.IGNORE, ControllerAction.IGNORE_WORD.wordAction())
        assertEquals(ControllerWordAction.MARK_KNOWN, ControllerAction.MARK_WORD_KNOWN.wordAction())
        assertNull(ControllerAction.NEXT_WORD.wordAction())
        assertNull(ControllerAction.TOGGLE_PLAY.wordAction())
    }

    @Test
    fun aTriggerPressesOncePerPull() {
        assertFalse(triggerPressed(0.4f, was = false))
        assertTrue(triggerPressed(0.7f, was = false))
        // Half let go stays pressed, so a shaky finger does not press it twice.
        assertTrue(triggerPressed(0.4f, was = true))
        assertFalse(triggerPressed(0.1f, was = true))
    }

    @Test
    fun otherKeysStayWithAndroid() {
        assertNull(controllerAction(KeyEvent.KEYCODE_BACK))
        assertNull(controllerAction(KeyEvent.KEYCODE_A))
        assertNull(controllerAction(KeyEvent.KEYCODE_SPACE))
        assertNull(controllerAction(KeyEvent.KEYCODE_BUTTON_MODE))
    }

    @Test
    fun onlyGameControllersCount() {
        assertTrue(isGameControllerSource(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_KEYBOARD))
        assertTrue(isGameControllerSource(InputDevice.SOURCE_JOYSTICK))
        assertFalse(isGameControllerSource(InputDevice.SOURCE_KEYBOARD))
        assertFalse(isGameControllerSource(InputDevice.SOURCE_DPAD))
        assertFalse(isGameControllerSource(InputDevice.SOURCE_TOUCHSCREEN))
    }

    @Test
    fun theHatPointsLikeTheDpad() {
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, hatKeyCode(-1f, 0f))
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, hatKeyCode(1f, 0f))
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, hatKeyCode(0f, -1f))
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, hatKeyCode(0f, 1f))
        assertNull(hatKeyCode(0f, 0f))
        assertNull(hatKeyCode(0.2f, -0.2f))
    }

    @Test
    fun wordButtonsStepThroughWordsAndSkipPunctuation() {
        // "I go , to school ."
        val tokens = listOf("I", "go", ",", "to", "school", ".").map { AnalyzedToken(it, 0, it.length, PartOfSpeech.OTHER) }
        assertEquals(0, steppedWord(tokens, null, 1))
        assertEquals(4, steppedWord(tokens, null, -1))
        assertEquals(3, steppedWord(tokens, 1..1, 1))
        assertEquals(1, steppedWord(tokens, 3..3, -1))
        // The ends stay put.
        assertEquals(4, steppedWord(tokens, 4..4, 1))
        assertEquals(0, steppedWord(tokens, 0..0, -1))
        // From a picked phrase, the word after its end or before its start.
        assertEquals(4, steppedWord(tokens, 1..3, 1))
        assertEquals(0, steppedWord(tokens, 1..3, -1))
    }

    @Test
    fun wordButtonsSkipKnownAndIgnoredWords() {
        // "I go to school today": "go" and "school" are known or ignored.
        val tokens = listOf("I", "go", "to", "school", "today").map { AnalyzedToken(it, 0, it.length, PartOfSpeech.OTHER) }
        val skip = { token: AnalyzedToken -> token.text == "go" || token.text == "school" }
        assertEquals(2, steppedWord(tokens, 0..0, 1, skip))
        assertEquals(4, steppedWord(tokens, 2..2, 1, skip))
        assertEquals(2, steppedWord(tokens, 4..4, -1, skip))
        assertEquals(4, steppedWord(tokens, null, -1, skip))
        // A word just marked known still steps on.
        assertEquals(2, steppedWord(tokens, 1..1, 1, skip))
        // Every word known: the picked word stays, and nothing is picked from nothing.
        assertEquals(1, steppedWord(tokens, 1..1, 1) { true })
        assertNull(steppedWord(tokens, null, 1) { true })
    }

    @Test
    fun aLineWithoutWordsPicksNothing() {
        val tokens = listOf("♪", "…").map { AnalyzedToken(it, 0, it.length, PartOfSpeech.OTHER) }
        assertNull(steppedWord(tokens, null, 1))
        assertNull(steppedWord(emptyList(), null, -1))
    }

    @Test
    fun knownWordCountsShowMostFirst() {
        val known =
            mapOf(
                "ja" to setOf("a", "b"),
                "es" to setOf("x", "y", "z"),
                "de" to emptySet(),
                "en" to setOf("q", "r"),
            )
        val counts = knownWordCounts(known)
        assertEquals(listOf("es" to 3, "en" to 2, "ja" to 2), counts)
    }
}
