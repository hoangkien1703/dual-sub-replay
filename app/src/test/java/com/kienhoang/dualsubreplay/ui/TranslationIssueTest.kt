package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the top-right icon reports, and which engine translates, after a Google failure. */
class TranslationIssueTest {
    private val google = DualSubUiState(activeVideoId = "video", translationEngine = TranslationEngine.GOOGLE_WEB)

    @Test fun noIconWhileTranslationWorksOrNoVideoIsOpen() {
        assertNull(google.translationIssue())
        assertNull(google.copy(activeVideoId = null, onDeviceFallback = true).translationIssue())
    }

    @Test fun aGoogleFailureSwitchesThisVideoToOnDeviceAndShowsWhy() {
        val fallback =
            google.copy(
                onDeviceFallback = true,
                onlineTranslationFailureDetail = "Google Translate refused the request (HTTP 429).",
            )
        assertFalse(fallback.translatesWithGoogle())
        assertEquals(TranslationEngine.GOOGLE_WEB, fallback.translationEngine)
        assertEquals(TranslationIssue.OnDeviceFallback("Google Translate refused the request (HTTP 429)."), fallback.translationIssue())
    }

    @Test fun aStoppedTranslationOutranksTheFallback() {
        val stopped = google.copy(onDeviceFallback = true, translationError = "The translation model download took too long.")
        assertEquals(TranslationIssue.Unavailable("The translation model download took too long."), stopped.translationIssue())
    }

    @Test fun aFailingAiShowsWhyWhileGoogleLinesShow() {
        val ai = google.copy(aiTranslation = true, aiTranslationProblem = "HTTP 429: quota exceeded")
        assertEquals(TranslationIssue.AiPaused("HTTP 429: quota exceeded"), ai.translationIssue())
        // With AI translation turned off, an old AI problem is not shown; a Google fallback outranks it.
        assertNull(ai.copy(aiTranslation = false).translationIssue())
        assertEquals(TranslationIssue.OnDeviceFallback(null), ai.copy(onDeviceFallback = true).translationIssue())
    }

    // Owner report 2026-12-11: "The AI reply has no JSON." told them to check three working keys.
    @Test fun anUnusableAiAnswerDoesNotBlameTheKey() {
        val key = google.copy(aiTranslation = true, aiTranslationProblem = "HTTP 429: quota exceeded")
        assertEquals(R.string.translation_issue_ai_message, aiPausedMessage(key.translationIssue()!!))
        val answer = key.copy(aiTranslationProblem = "The AI reply has no JSON.", aiTranslationAnswerProblem = true)
        assertEquals(TranslationIssue.AiPaused("The AI reply has no JSON.", answer = true), answer.translationIssue())
        assertEquals(R.string.translation_issue_ai_reply_message, aiPausedMessage(answer.translationIssue()!!))
        assertFalse(withGoogleAgain(answer).aiTranslationAnswerProblem)
    }

    @Test fun googleTranslatesOnlyWhenChosenAndNotFallenBack() {
        assertTrue(google.translatesWithGoogle())
        assertFalse(google.copy(translationEngine = TranslationEngine.ON_DEVICE).translatesWithGoogle())
    }
}
