package com.kienhoang.dualsubreplay.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/*
 * The app's motion tokens (docs/project/ui-and-motion.md "Motion tokens"; owner request 2026-12-15 for motion on
 * every button). Use these instead of numbers picked per screen, so the whole app moves the same way.
 */
object Motion {
    /** How far a pressed button, chip or icon shrinks before it springs back. */
    const val PRESSED_SCALE = 0.95f
    const val FADE_QUICK_MS = 120
    const val FADE_MS = 220
    const val PAGE_IN_MS = 260
    const val PAGE_OUT_MS = 160

    /** Brand moments (logo intro, app open): Material's emphasized ease. */
    val BrandEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Touch: quick, with a small bounce. */
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)

    /** Something that just appeared or got saved. */
    fun <T> pop(): SpringSpec<T> = spring(dampingRatio = 0.5f, stiffness = 400f)

    /** Panels, sheets and items moving to a new place. */
    fun <T> move(): SpringSpec<T> = spring(dampingRatio = 0.85f, stiffness = 380f)
}

/** The press scale for [interactionSource]: [Motion.PRESSED_SCALE] while pressed, springing back to 1 on release. */
@Composable
internal fun rememberPressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): State<Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed && enabled) Motion.PRESSED_SCALE else 1f,
        animationSpec = Motion.press(),
        label = "press scale",
    )
}

/** Scales this element by [scale], read while drawing so a press redraws without recomposing. */
internal fun Modifier.pressScaled(scale: State<Float>): Modifier =
    graphicsLayer {
        val value = scale.value
        scaleX = value
        scaleY = value
    }
