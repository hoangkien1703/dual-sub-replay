package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OverlayDragUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dragUsesAllMovesEvenBeforeTheParentEchoesItsPosition() {
        var x = 0.5f
        var y = 0.5f
        var finished = 0
        val orientation = mutableStateOf(Configuration.ORIENTATION_PORTRAIT)
        val movable = mutableStateOf(true)
        var travelY = 0f
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val phone =
            Configuration(context.resources.configuration).apply {
                screenWidthDp = 400
                screenHeightDp = 800
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides phone) {
                DualSubTheme {
                    Box(Modifier.fillMaxSize()) {
                        // 400 dp wide video at 16:9 gives 56 + 225 - 80 - 84 = 117 dp of locked travel.
                        val travel = if (orientation.value == Configuration.ORIENTATION_LANDSCAPE) 160.dp else 117.dp
                        travelY = with(LocalDensity.current) { travel.toPx() }
                        LearningSubtitleOverlay(
                            content = LearningOverlayContent("Wait.", null, null),
                            fontScale = 1f,
                            position = 0.5f,
                            horizontalPosition = 0.5f,
                            lockToVideo = true,
                            orientation = orientation.value,
                            movableEnabled = movable.value,
                            modifier = Modifier.align(Alignment.Center),
                            onPositionChange = { y = it },
                            onHorizontalPositionChange = { x = it },
                            onPositionChangeFinished = { finished++ },
                            onSettings = {},
                            onClose = {},
                        )
                    }
                }
            }
        }
        val box = composeRule.onNodeWithTag("learning_subtitle_overlay")

        fun reverseAtEdge() {
            box.performTouchInput {
                down(center)
                // Reach both bounds, then reverse without waiting for recomposition.
                moveBy(Offset(2_000f, -2_000f))
                repeat(8) { moveBy(Offset(-10f, travelY / 32f)) }
                up()
            }
        }

        reverseAtEdge()
        composeRule.runOnIdle {
            assertEquals(0.25f, y, 0.01f)
            assertTrue("all horizontal samples counted: $x", x < 0.98f)
            assertEquals(1, finished)
            orientation.value = Configuration.ORIENTATION_LANDSCAPE
            y = 0.5f
        }
        reverseAtEdge()
        composeRule.runOnIdle {
            assertEquals(0.25f, y, 0.01f)
            assertEquals(2, finished)
            movable.value = false
        }
        reverseAtEdge()
        composeRule.runOnIdle { assertEquals(2, finished) }
    }
}
