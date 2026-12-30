package com.kienhoang.dualsubreplay.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGreetingTest {
    private fun asked(
        text: String,
        context: String? = null,
    ) = listOf(
        AiChatMessage("1", AiRole.USER, text, 0, context),
        AiChatMessage("2", AiRole.ASSISTANT, "Hi! How can I help?", 0),
    )

    @Test
    fun greetingsAndThanksAreFoundInAnyDress() {
        listOf("hi", "Hi!", "  HELLO 👋 ", "Hey there...", "Xin chào", "こんにちは！", "你好。", "안녕하세요", "¡Hola!", "Thanks!").forEach {
            assertTrue(it, answersAiGreeting(asked(it)))
        }
    }

    @Test
    fun questionsAreNot() {
        listOf("What does hi mean?", "hi, what does に mean?", "食べる", "history", "", "👍").forEach {
            assertFalse(it, answersAiGreeting(asked(it)))
        }
        assertFalse(answersAiGreeting(asked("こんにちは", context = "The subtitle line")))
        assertFalse(answersAiGreeting(emptyList()))
    }

    @Test
    fun onlyTheLastQuestionCounts() {
        assertFalse(answersAiGreeting(asked("hi") + asked("What does に mean?")))
        assertTrue(answersAiGreeting(asked("What does に mean?") + asked("thank you")))
    }
}
