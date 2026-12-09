package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WordStatusUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun wordCardMoreMenuOffersIgnoreAlongsideKnown() {
        var ignoredToggled = false
        var knownToggled = false
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxWidth().padding(16.dp)) {
                    var ignored by remember { mutableStateOf(false) }
                    WordCardActionBar(
                        save = SaveToPracticeState.READY,
                        saveEnabled = true,
                        onSave = {},
                        askAi = null,
                        anki = null,
                        known =
                            KnownWordToggle(
                                known = false,
                                seen = 0,
                                after = 10,
                                toggle = { knownToggled = true },
                                ignored = ignored,
                                toggleIgnored = {
                                    ignored = !ignored
                                    ignoredToggled = true
                                },
                            ),
                        onOpenSettings = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("word_card_more").performClick()
        composeRule.onNodeWithTag("known_word_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("ignore_word_toggle").assertIsDisplayed()
        saveUiEvidence("word-card-more-ignore")
        composeRule.onNodeWithTag("ignore_word_toggle").performClick()
        composeRule.runOnIdle {
            assertTrue(ignoredToggled)
            assertEquals(false, knownToggled)
        }
    }
}
