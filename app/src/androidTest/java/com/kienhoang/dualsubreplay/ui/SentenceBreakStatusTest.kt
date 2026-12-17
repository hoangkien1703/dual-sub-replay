package com.kienhoang.dualsubreplay.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.BreakFailure
import com.kienhoang.dualsubreplay.data.BreakProgress
import com.kienhoang.dualsubreplay.data.BreakStage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SentenceBreakStatusTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun retryRequiresConfirmationAndIsUnavailableWhileRunning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val progress = mutableStateOf(BreakProgress(BreakStage.RUNNING, total = 8, cached = 2, part = 5))
        var retried = 0
        rule.setContent { MaterialTheme { SentenceBreakStatus(progress.value, { retried++ }) } }
        rule.onNodeWithTag("break_retry").assertDoesNotExist()
        saveUiEvidence("break-progress")
        rule.runOnIdle {
            progress.value = progress.value.copy(stage = BreakStage.STOPPED, failed = 3, failure = BreakFailure.WORD_MISMATCH)
        }
        rule.onNodeWithText(context.getString(R.string.break_stopped)).assertIsDisplayed()
        rule.onNodeWithTag("break_retry").performClick()
        rule.onNodeWithText(context.getString(R.string.break_confirm)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.ai_action_cancel)).performClick()
        rule.runOnIdle { assertEquals(0, retried) }
        rule.onNodeWithTag("break_retry").performClick()
        rule.waitForIdle()
        saveUiEvidence("break-confirm")
        rule.onNodeWithTag("break_confirm_retry").performClick()
        rule.runOnIdle { assertEquals(1, retried) }
    }
}
