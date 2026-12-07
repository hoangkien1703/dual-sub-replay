package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BottomTouchLockAndWordStatusUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @After
    fun restoreTheme() {
        preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
    }

    @Test
    fun touchLockAbsorbsUnderlyingTapsUnlocksWithXAndRestores() {
        var underlyingTaps = 0
        composeRule.setContent {
            DualSubTheme {
                var locked by remember { mutableStateOf(true) }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().height(260.dp)) {
                                Text("Video area", Modifier.align(Alignment.Center))
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clickable { underlyingTaps++ }
                                    .testTag("underlying_feed"),
                            ) {
                                Text("Recommended videos", Modifier.align(Alignment.Center))
                            }
                        }
                        PortraitBottomTouchLock(
                            playerFrame = null,
                            locked = locked,
                            onLockedChange = { locked = it },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("bottom_touch_lock_shield").assertIsDisplayed()
        saveUiEvidence("bottom-touch-lock-dark", composeRule.onRoot().captureToImage())
        composeRule.onNodeWithTag("bottom_touch_lock_shield").performClick()
        composeRule.runOnIdle { assertEquals(0, underlyingTaps) }

        composeRule.onNodeWithTag("bottom_touch_lock_hide").performClick()
        composeRule.onNodeWithTag("bottom_touch_lock_shield").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_touch_lock_restore").assertIsDisplayed()
        composeRule.onNodeWithTag("underlying_feed").performClick()
        composeRule.runOnIdle { assertEquals(1, underlyingTaps) }

        composeRule.onNodeWithTag("bottom_touch_lock_restore").performClick()
        composeRule.onNodeWithTag("bottom_touch_lock_shield").assertIsDisplayed()
    }

    @Test
    fun touchLockRendersCleanlyOnLightTheme() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        PortraitBottomTouchLock(
                            playerFrame = null,
                            locked = true,
                            onLockedChange = {},
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("bottom_touch_lock_shield").assertIsDisplayed()
        saveUiEvidence("bottom-touch-lock-light", composeRule.onRoot().captureToImage())
    }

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
