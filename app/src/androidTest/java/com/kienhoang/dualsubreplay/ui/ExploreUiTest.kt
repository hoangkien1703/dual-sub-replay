package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.*
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ExploreUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun streamingWaitsForConsent() {
        compose.setContent {
            DualSubTheme {
                var open by remember { mutableStateOf(false) }
                AppNavigation(onPractice = {}, onSettings = {}, onExplore = { open = true }) { menu -> menu() }
                if (open) ExplorePage(DualSubUiState(), {}, { _, _ -> error("Unexpected translation") }) { open = false }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("open_explore").performScrollTo().performClick()
        compose.onNodeWithTag("explore_file").assertIsDisplayed()
        compose.waitForIdle()
        saveUiEvidence("explore-sources")
        compose.onNodeWithTag("explore_stream").performClick()
        compose.onNodeWithText("Start AI live captions").performScrollTo().assertIsDisplayed()
        assertNull(ExploreCapture.captions.request.value)
        saveUiEvidence("explore-streaming")
    }
}
