package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Settings → Music and the gear popup's My transcript (owner request 2026-12-18). */
class MyTranscriptUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private var commandToken: Any? = null

    @After
    fun forget() {
        preferences
            .edit()
            .remove(SUGGEST_LYRICS_PREFERENCE)
            .remove(MY_TRANSCRIPTS_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
        commandToken?.let(WebVideoBridge::unbindCommands)
        WebVideoBridge.publish(null)
    }

    private fun light() {
        composeRule.runOnIdle {
            preferences
                .edit()
                .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
                .commit()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun musicSettingsSuggestLyricsByDefaultAndKeepMyTranscriptsOff() {
        composeRule.setContent {
            DualSubTheme {
                // A Surface, as the real Settings sheet has, so the titles get the theme's text color.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Music", style = MaterialTheme.typography.titleMedium)
                        MusicSettingsSection()
                    }
                }
            }
        }
        composeRule.onNodeWithText("Suggest synced lyrics").assertIsDisplayed()
        composeRule.onNodeWithText("My transcripts").assertIsDisplayed()
        switchIn("suggest_lyrics_switch").assertIsOn()
        switchIn("my_transcripts_switch").assertIsOff()
        saveUiEvidence("music-settings-dark")
        light()
        saveUiEvidence("music-settings-light")
        switchIn("my_transcripts_switch").performClick()
        switchIn("suggest_lyrics_switch").performClick()
        composeRule.runOnIdle {
            assertTrue(preferences.getBoolean(MY_TRANSCRIPTS_PREFERENCE, false))
            assertEquals(false, preferences.getBoolean(SUGGEST_LYRICS_PREFERENCE, true))
        }
    }

    private fun switchIn(tag: String) = composeRule.onNodeWithTag(tag)

    @Test
    fun theGearPopupOpensMyTranscript() {
        var opened = false
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = {},
                    onOpenAllSettings = {},
                    onOpenWholeTranscript = {},
                    onOpenMyTranscript = { opened = true },
                    onDismiss = {},
                )
            }
        }
        Thread.sleep(700)
        saveUiEvidence("gear-popup-my-transcript")
        composeRule.onNodeWithTag("open_my_transcript").performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun pastedLyricsSaveAndASavedTranscriptMovesItsTiming() {
        val saves = mutableListOf<String>()
        val shifts = mutableListOf<Long>()
        var removed = 0
        var stored: SavedMyTranscript? = null
        val access =
            MyTranscriptAccess(
                load = { stored },
                save = { _, text ->
                    saves += text
                    true
                },
                remove = { _ -> removed++ },
                setShift = { _, shift -> shifts += shift },
            )
        var shown by mutableStateOf(true)
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    if (shown) {
                        MyTranscriptDialog(
                            videoId = "dQw4w9WgXcQ",
                            access = access,
                            durationMs = 210_000,
                            onSyncByTapping = {},
                            onDismiss = { shown = false },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("my_transcript_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("my_transcript_save").assertIsNotEnabled()
        composeRule.onNodeWithTag("my_transcript_sync").assertIsNotEnabled()
        composeRule
            .onNodeWithTag("my_transcript_field")
            .performTextReplacement("We're no strangers to love\nYou know the rules\nAnd so do I")
        composeRule.onNodeWithText("3 lines without times").assertIsDisplayed()
        composeRule.onNodeWithTag("my_transcript_sync").assertIsEnabled()
        saveUiEvidence("my-transcript-paste-dark")
        composeRule
            .onNodeWithTag("my_transcript_field")
            .performTextReplacement("[00:18.50] We're no strangers to love\n[00:22.80] You know the rules")
        composeRule.onNodeWithText("2 timed lines").assertIsDisplayed()
        composeRule.onNodeWithTag("my_transcript_save").assertIsEnabled()
        composeRule.onNodeWithTag("my_transcript_save").performClick()
        composeRule.runOnIdle { assertEquals(1, saves.size) }
        composeRule.runOnIdle { shown = false }
        composeRule.waitForIdle()

        // Opened again with the saved lines: Timing moves them, and Remove asks first.
        stored = SavedMyTranscript(saves.single(), 0)
        composeRule.runOnIdle { shown = true }
        composeRule.onNodeWithTag("my_transcript_shift_value").assertTextContains("0 s")
        composeRule.onNodeWithTag("my_transcript_shift_500").performClick()
        composeRule.onNodeWithTag("my_transcript_shift_-100").performClick()
        composeRule.onNodeWithTag("my_transcript_shift_value").assertTextContains("+0.4 s")
        composeRule.waitUntil(3_000) { shifts.isNotEmpty() }
        composeRule.runOnIdle { assertEquals(400L, shifts.last()) }
        saveUiEvidence("my-transcript-timing-dark")
        light()
        saveUiEvidence("my-transcript-timing-light")
        composeRule.onNodeWithTag("my_transcript_remove").performClick()
        composeRule.onNodeWithText("Remove your transcript for this video?").assertIsDisplayed()
        composeRule.onNodeWithTag("my_transcript_remove_confirm").performClick()
        composeRule.runOnIdle {
            assertEquals(1, removed)
            assertEquals(false, shown)
        }
    }

    private fun pausedAt(positionMs: Long) =
        WebVideoPlayback(
            "dQw4w9WgXcQ",
            "Song",
            paused = true,
            positionMs = positionMs,
            durationMs = 210_000,
            playbackRate = 1f,
        )

    @Test
    fun syncByTappingTimesEachLineWhereTheVideoIs() {
        val commands = mutableListOf<WebVideoCommand>()
        commandToken = WebVideoBridge.bindCommands { commands += it }
        WebVideoBridge.publish(pausedAt(0))
        var result: List<Long>? = null
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    TapSyncBar(
                        lines = listOf("We're no strangers to love", "You know the rules", "And so do I"),
                        onFinish = { result = it },
                        onCancel = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("tap_sync_bar").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(WebVideoCommand.SeekTo(0), WebVideoCommand.Play), commands.take(2)) }
        composeRule.onNodeWithText("Line 1 of 3").assertIsDisplayed()
        composeRule.onNodeWithTag("tap_sync_line").assertTextContains("We're no strangers to love")
        saveUiEvidence("tap-sync-dark")

        WebVideoBridge.publish(pausedAt(18_500))
        composeRule.onNodeWithTag("tap_sync_now").performClick()
        composeRule.onNodeWithText("Line 2 of 3").assertIsDisplayed()
        composeRule.onNodeWithTag("tap_sync_undo").performClick()
        composeRule.runOnIdle { assertEquals(WebVideoCommand.SeekTo(0), commands.last()) }
        composeRule.onNodeWithTag("tap_sync_now").performClick()
        WebVideoBridge.publish(pausedAt(22_800))
        composeRule.onNodeWithTag("tap_sync_now").performClick()
        light()
        saveUiEvidence("tap-sync-light")
        composeRule.onNodeWithTag("tap_sync_done").performClick()
        composeRule.runOnIdle { assertEquals(listOf(18_500L, 22_800L), result) }
    }
}
