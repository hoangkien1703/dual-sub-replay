package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.assistant.AiActionState
import com.kienhoang.dualsubreplay.assistant.AiStep
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Rule
import org.junit.Test

private const val PANEL = "ai_steps_panel"

/** While an answer works, the Thinking row lists each step it took (agent upgrade, 2026-12-10). */
class AiAgentStepsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theThinkingRowListsEachStepSoFar() {
        composeRule.setContent {
            DualSubTheme {
                Surface(
                    modifier = Modifier.fillMaxWidth().systemBarsPadding().testTag(PANEL),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) {
                    Column(Modifier.padding(12.dp)) {
                        AiThinkingRow(
                            listOf(
                                AiStep(guide = true),
                                AiStep("Text size 150%"),
                                AiStep("Reset all settings to defaults", AiActionState.WAITING),
                            ),
                        )
                    }
                }
            }
        }
        composeRule.onAllNodesWithTag("ai_step", useUnmergedTree = true).assertCountEquals(3)
        composeRule.onNodeWithText("Read the app guide").assertExists()
        composeRule.onNodeWithText("Thinking…").assertExists()
        saveUiEvidence("ai-agent-steps", composeRule.onNodeWithTag(PANEL).captureToImage())
    }
}
