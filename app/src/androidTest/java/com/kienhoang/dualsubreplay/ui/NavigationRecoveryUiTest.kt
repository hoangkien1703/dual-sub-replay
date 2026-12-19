package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NavigationRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    /** The fixture page made below; destroyed after the test so it can't keep working under later tests. */
    private var fixturePage: WebView? = null

    @After fun destroyFixturePage() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { fixturePage?.destroy() }
        fixturePage = null
    }

    @Test fun drawerNavigatesDismissesAndKeepsWebViewAlive() {
        var created = 0
        var disposed = 0
        var practice = 0
        var settings = 0
        var progress = 0
        var explore = 0
        compose.setContent {
            MaterialTheme {
                AppNavigation(
                    onPractice = { practice++ },
                    onSettings = { settings++ },
                    onProgress = { progress++ },
                    onExplore = { explore++ },
                ) { menu ->
                    Column {
                        menu()
                        AndroidView(factory = { context ->
                            created++
                            WebView(context).apply {
                                loadData("<html>Offline video fixture</html>", "text/html", "UTF-8")
                                fixturePage = this
                            }
                        }, modifier = Modifier.weight(1f))
                        DisposableEffect(Unit) { onDispose { disposed++ } }
                    }
                }
            }
        }
        compose
            .onNodeWithTag("navigation_menu_button")
            .assertWidthIsEqualTo(72.dp)
            .assertHeightIsEqualTo(48.dp)
            .performTouchInput {
                click(
                    androidx.compose.ui.geometry
                        .Offset(width - 4f, height / 2f),
                )
            }
        compose.onNodeWithText("Practice").assertIsDisplayed()
        // Explore (videos on the phone) is in the GitHub build's menu, between Practice and Progress.
        compose.onNodeWithTag("open_explore").assertIsDisplayed()
        compose.onNodeWithTag("check_for_updates").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Check for updates").assertIsDisplayed()
        // The menu's links are three named icons; Privacy policy and the licences live in Settings > About.
        compose.onNodeWithContentDescription("Join our Discord").assertIsDisplayed()
        compose.onNodeWithContentDescription("See the GitHub repo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Report a problem").assertIsDisplayed()
        compose.onAllNodesWithText("Open-source licenses").assertCountEquals(0)
        saveUiEvidence("navigation-drawer")
        compose.onNodeWithTag("report_problem").performClick()
        compose.onNodeWithTag(DIALOG_CLOSE_TAG).assertIsDisplayed().performClick()
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        closeSystemDialogs()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithText("Practice").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, practice)
            assertEquals(1, created)
            assertEquals(0, disposed)
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithTag("open_explore").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, explore)
            assertEquals(1, created)
            assertEquals(0, disposed)
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, settings)
            assertEquals(1, created)
            assertEquals(0, disposed)
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithTag("open_progress").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, progress)
            assertEquals(1, created)
            assertEquals(0, disposed)
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onRoot().performTouchInput {
            click(
                androidx.compose.ui.geometry
                    .Offset(width - 2f, height / 2f),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
    }

    @Test fun drawerCloseButtonDismissesTheMenu() {
        compose.setContent {
            MaterialTheme {
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithText("Practice").assertIsDisplayed()
        compose.onNodeWithTag("close_navigation_menu").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
    }

    @Test fun menuLeavesThePageInViewAndSlidesLikeTheAiPanel() {
        compose.setContent {
            MaterialTheme {
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.waitForIdle()
        val screen = compose.onRoot().getBoundsInRoot()
        val open = compose.onNodeWithTag("navigation_menu_sheet").getBoundsInRoot()
        // The dimmed page stays in view beside the menu, as beside the AI assistant panel.
        assertTrue(open.width < screen.width * 0.9f)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("close_navigation_menu").performClick()
        compose.mainClock.advanceTimeBy(100)
        // Material's own close spring left a few pixels after 100 ms; the softer slide is still under way.
        val closing = compose.onNodeWithTag("navigation_menu_sheet").getBoundsInRoot()
        assertTrue("menu right edge ${closing.right} after 100 ms", closing.right > open.width * 0.25f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
    }

    /** Clips of the menu sliding in and out, for the UI screenshots comment on PRs. */
    @Test fun menuSlideClips() {
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        saveUiMotion("menu-open", compose) {
            compose.onNodeWithContentDescription("Open navigation menu").performClick()
        }
        compose.onNodeWithText("Practice").assertIsDisplayed()
        saveUiMotion("menu-close", compose) {
            compose.onNodeWithTag("close_navigation_menu").performClick()
        }
        compose.onNodeWithText("Practice").assertIsNotDisplayed()
    }

    @Test fun menuTitleStaysOnOneLineWithLargeText() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                MaterialTheme {
                    AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
                }
            }
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithTag("navigation_menu_title")
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        assertEquals(1, layouts.single().lineCount)
    }

    @Test fun livePanelShowsBothLanguagesAndRetriesWithoutReplay() {
        var retries = 0
        compose.setContent {
            MaterialTheme {
                LiveSubtitlePanel(
                    DualSubUiState(
                        liveFallback = true,
                        liveOriginal = "Hello world",
                        liveTranslated = "Xin chào thế giới",
                        resolvedSourceLanguage = "en",
                        wordHighlightEnabled = false,
                        wordLearningEnabled = false,
                    ),
                    onRetry = { retries++ },
                    onWordClick = {},
                )
            }
        }
        compose.onNodeWithText("Live subtitles").assertIsDisplayed()
        compose.onNodeWithText("Hello world").assertIsDisplayed()
        compose.onNodeWithText("Xin chào thế giới").assertIsDisplayed()
        compose.onNodeWithContentDescription("Replay this paragraph").assertDoesNotExist()
        saveUiEvidence("live-subtitle-fallback")
        compose.onNodeWithText("Retry full transcript").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText("Hello world").assertIsDisplayed()
    }
}
