package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The top bar next to a pretend camera hole (the emulators have none), with stand-ins for its two buttons. */
class TopBarCameraUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cameraInTheRightCornerKeepsBothButtonsOnOneLine() = checkCorner("right", right = true)

    @Test fun cameraInTheLeftCornerKeepsBothButtonsOnOneLine() = checkCorner("left", right = false)

    private fun checkCorner(
        name: String,
        right: Boolean,
    ) {
        compose.setContent {
            DualSubTheme {
                val density = LocalDensity.current
                val screen = LocalView.current.rootView.width
                val hole = with(density) { HOLE.roundToPx() }
                val gap = with(density) { GAP.roundToPx() }
                val left = if (right) screen - gap - hole else gap
                Surface(Modifier.fillMaxWidth().height(120.dp).testTag("bar"), color = MaterialTheme.colorScheme.surface) {
                    Box {
                        TopBarCorners(
                            cutouts = listOf(CutoutBox(left, gap, left + hole, gap + hole)),
                            start = { Button(Icons.Default.Menu, "menu") },
                            end = { Button(Icons.Default.AutoAwesome, "ai") },
                        )
                        val holeLeft = with(density) { left.toDp() }
                        Box(Modifier.absoluteOffset(holeLeft, GAP).size(HOLE).background(Color.Black, CircleShape))
                    }
                }
            }
        }
        val menuTop = compose.onNodeWithTag("menu").getUnclippedBoundsInRoot().top
        val aiTop = compose.onNodeWithTag("ai").getUnclippedBoundsInRoot().top
        assertEquals(menuTop.value, aiTop.value, 0.5f)
        assertTrue("Both buttons are below the camera", menuTop.value >= (GAP + HOLE).value - 1f)
        saveUiEvidence("top-bar-camera-$name-corner", compose.onNodeWithTag("bar").captureToImage())
    }

    @Composable
    private fun Button(
        icon: ImageVector,
        tag: String,
    ) {
        Box(Modifier.size(TOP_BAR_BUTTON_WIDTH, TOP_BAR_BUTTON_HEIGHT).testTag(tag), Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }

    private companion object {
        val HOLE = 28.dp
        val GAP = 10.dp
    }
}
