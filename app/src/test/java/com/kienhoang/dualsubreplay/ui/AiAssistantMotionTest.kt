package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.assistant.AiChatMessage
import com.kienhoang.dualsubreplay.assistant.AiRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAssistantMotionTest {
    private fun message(
        id: String,
        timeMs: Long,
        role: AiRole = AiRole.USER,
    ) = AiChatMessage(id, role, "text", timeMs)

    @Test
    fun wordEndsSplitSpacedWordsAndEachChineseOrJapaneseCharacter() {
        val english = "Hello  big world"
        assertEquals(listOf("Hello", "Hello  big", "Hello  big world"), aiWordEnds(english).map { english.substring(0, it) })
        val japanese = "に is a particle"
        assertEquals(listOf("に", "に is", "に is a", "に is a particle"), aiWordEnds(japanese).map { japanese.substring(0, it) })
        assertEquals(3, aiWordEnds("你好吗").size)
        assertEquals(0, aiWordEnds("   ").size)
        // A character outside the basic plane counts as one piece, never half of one.
        val rare = "\uD840\uDC0B字"
        assertEquals(listOf(2, 3), aiWordEnds(rare).toList())
    }

    @Test
    fun theRevealIsQuickForShortAnswersAndCappedForLongOnes() {
        assertEquals(AI_REVEAL_MIN_MS, aiRevealMillis(1))
        assertEquals(50 * AI_REVEAL_MS_PER_WORD, aiRevealMillis(50))
        assertEquals(AI_REVEAL_MAX_MS, aiRevealMillis(5_000))
    }

    @Test
    fun onlyAQuestionOrAnswerThatJustArrivedInTheSameChatAnimates() {
        val now = 100_000L
        val question = message("q", now)
        // The first look at a chat animates nothing.
        assertTrue(freshAiMessageIds(null, null, "c1", listOf(question), now).isEmpty())
        // A new chat's first question, and the answer to it.
        assertEquals(setOf("q"), freshAiMessageIds(null, emptySet(), "c1", listOf(question), now))
        val answer = message("a", now, AiRole.ASSISTANT)
        assertEquals(setOf("a"), freshAiMessageIds("c1", setOf("q"), "c1", listOf(question, answer), now))
        // Switching to another chat animates nothing.
        assertTrue(freshAiMessageIds("c1", setOf("q"), "c2", listOf(message("x", now)), now).isEmpty())
        // Opening a saved chat from an empty panel: too many at once, or too old.
        val saved = (1..3).map { message("s$it", now) }
        assertTrue(freshAiMessageIds(null, emptySet(), "c3", saved, now).isEmpty())
        val old = listOf(message("o", now - AI_FRESH_WINDOW_MS - 1))
        assertTrue(freshAiMessageIds(null, emptySet(), "c4", old, now).isEmpty())
    }

    @Test
    fun aMessageAnimatesOnceAndNotWhileThePanelIsClosed() {
        val motion = AiMessageMotion()
        val now = 5_000L
        motion.observe(null, emptyList(), watching = true, nowMs = now)
        motion.observe("c1", listOf(message("q", now)), watching = true, nowMs = now)
        assertTrue(motion.take("q"))
        assertFalse(motion.take("q"))
        // An answer that arrives while the panel is closed shows as it is when the panel opens.
        motion.observe("c1", listOf(message("q", now), message("a", now, AiRole.ASSISTANT)), watching = false, nowMs = now)
        motion.observe("c1", listOf(message("q", now), message("a", now, AiRole.ASSISTANT)), watching = true, nowMs = now)
        assertFalse(motion.take("a"))
    }

    @Test
    fun theFollowUpsWaitUntilAnAnswerHasFinishedAppearing() {
        val motion = AiMessageMotion()
        motion.observe("chat", emptyList(), watching = true, nowMs = 1_000L)
        motion.observe("chat", listOf(message("a", 1_000L, AiRole.ASSISTANT)), watching = true, nowMs = 1_000L)
        assertTrue(motion.take("a", reveals = true))
        assertTrue(motion.isRevealing("a"))
        motion.revealed("a")
        assertFalse(motion.isRevealing("a"))
    }
}
