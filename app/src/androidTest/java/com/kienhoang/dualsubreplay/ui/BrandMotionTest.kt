package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Rule
import org.junit.Test

/**
 * The motion the owner picked on 2026-12-15 (docs/specs/2026-12-15-motion-redesign.md): each test saves a clip for
 * the PR's UI comment and checks that the last frame says everything.
 */
class BrandMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomeLogoIntroWritesTheGreetingThenBringsTheTitleDown() {
        var shown by mutableStateOf(false)
        compose.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (shown) {
                        Box(Modifier.padding(top = 48.dp)) {
                            WelcomeLogoIntro(
                                learningLanguage = "en",
                                nativeLanguage = "vi",
                                title = "Welcome to DualSub Replay",
                                intro = "Pick your languages to start.",
                            )
                        }
                    }
                }
            }
        }
        saveUiMotion("welcome-logo-intro", compose, durationMs = 3000) { shown = true }
        compose.onNodeWithText("Hello, nice to meet you").assertIsDisplayed()
        compose.onNodeWithText("Xin chào, rất vui được gặp bạn").assertIsDisplayed()
        compose.onNodeWithText("Welcome to DualSub Replay").assertIsDisplayed()
    }

    @Test fun appOpenGrowsTheSapphireThenSlidesTheAppDownAndLeavesItUsable() {
        appOpenClip(AppOpenStyle.SLIDE_DOWN, "app-open-slide-down", durationMs = 1400)
    }

    @Test fun firstOpenOfTheWeekHopsTheLogoThenSlidesDown() {
        appOpenClip(AppOpenStyle.HOP_AND_SLIDE_DOWN, "app-open-hop-and-slide-down", durationMs = 2100)
    }

    private fun appOpenClip(
        style: AppOpenStyle,
        name: String,
        durationMs: Long,
    ) {
        // The page behind is ready at once here, so the clip shows the whole move (no wait for a page).
        AppOpenMotion.markPageReady()
        var open by mutableStateOf<AppOpenStyle?>(null)
        compose.setContent {
            DualSubTheme {
                AppOpenHost(open) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                        Text("Video and subtitles")
                    }
                }
            }
        }
        saveUiMotion(name, compose, durationMs = durationMs) { open = style }
        compose.onNodeWithTag("app_open_animation").assertDoesNotExist()
        compose.onNodeWithText("Video and subtitles").assertIsDisplayed()
    }

    @Test fun captionLoadingLightPassesOverThePlaceholderRows() {
        var loadKey by mutableStateOf<String?>(null)
        compose.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.height(240.dp)) {
                        if (loadKey != null) CaptionsLoadingPlaceholder("Loading captions…", loadKey)
                    }
                }
            }
        }
        saveUiMotion("captions-loading-sweep", compose, durationMs = 2400) { loadKey = "dQw4w9WgXcQ" }
        compose.onNodeWithTag("captions_loading").assertIsDisplayed()
        compose.onNodeWithText("Loading captions…").assertIsDisplayed()
    }

    @Test fun buttonsSquashWhilePressedAndSpringBack() {
        compose.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(48.dp)) {
                        Button(onClick = {}, modifier = Modifier.testTag("springy_button")) { Text("Continue") }
                    }
                }
            }
        }
        val button = compose.onNodeWithTag("springy_button")
        saveUiMotion("button-press", compose, durationMs = 240) { button.performTouchInput { down(center) } }
        saveUiMotion("button-release", compose, durationMs = 480) { button.performTouchInput { up() } }
        button.assertIsDisplayed()
    }
}
