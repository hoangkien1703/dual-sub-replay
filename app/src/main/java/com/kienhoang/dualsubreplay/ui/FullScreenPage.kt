package com.kienhoang.dualsubreplay.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A page that takes the whole screen over the player: Practice, Progress, Settings and Whole transcript
 * ([spec](docs/specs/2026-12-07-motion-and-practice-polish.md)).
 *
 * It draws under the status and navigation bars (content pads itself with the safe-drawing insets), rises in
 * when it opens, sinks out when [close] runs, and on Android's predictive back it shrinks with the finger so
 * the player shows behind it before the person lets go. Every motion goes through Compose's animation clock,
 * so the system's "Remove animations" makes it instant.
 *
 * [backClosesPage] says whether Back would close the whole page; while false (a sub-page, a search field),
 * Back goes to [onBackStep] and the page does not shrink. Back handlers inside [content] come first.
 */
@Composable
internal fun FullScreenPage(
    onDismiss: () -> Unit,
    backClosesPage: Boolean = true,
    onBackStep: () -> Unit = {},
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val motion = remember { PageMotion() }
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val close: () -> Unit =
        remember(motion) {
            {
                if (!motion.closing) {
                    motion.closing = true
                    scope.launch {
                        motion.shown.animateTo(0f, tween(PAGE_EXIT_MILLIS, easing = FastOutLinearInEasing))
                        dismiss()
                    }
                }
            }
        }
    Dialog(
        onDismissRequest = { if (backClosesPage) close() else onBackStep() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, scrimAlpha = 0f),
    ) {
        FullScreenPageWindow()
        LaunchedEffect(motion) { motion.shown.animateTo(1f, tween(PAGE_ENTER_MILLIS, easing = LinearOutSlowInEasing)) }
        PredictiveBackHandler(enabled = backClosesPage && !motion.closing) { events ->
            try {
                events.collect { event ->
                    motion.back = event.progress
                    motion.fromLeftEdge = event.swipeEdge == BackEventCompat.EDGE_LEFT
                }
                close()
            } catch (cancelled: CancellationException) {
                scope.launch { Animatable(motion.back).animateTo(0f, tween(PAGE_BACK_CANCEL_MILLIS)) { motion.back = value } }
                throw cancelled
            }
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val shown = motion.shown.value
                val back = motion.back
                val scale = pageBackScale(back)
                alpha = shown
                translationY = (1f - shown) * PAGE_RISE_DP.dp.toPx()
                scaleX = scale
                scaleY = scale
                translationX = pageBackShift(back, size.width, PAGE_BACK_MARGIN_DP.dp.toPx(), motion.fromLeftEdge)
                if (back > 0f) {
                    shape = RoundedCornerShape(PAGE_BACK_CORNER_DP.dp * pageBackCornerShare(back))
                    clip = true
                }
            },
        ) {
            content(close)
        }
    }
}

@Stable
private class PageMotion {
    val shown = Animatable(0f)
    var back by mutableFloatStateOf(0f)
    var fromLeftEdge by mutableStateOf(true)
    var closing by mutableStateOf(false)
}

/** No platform dialog animation (the page moves itself) and system bar icons that suit the page's colors. */
@Composable
private fun FullScreenPageWindow() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    val lightPage = MaterialTheme.colorScheme.background.luminance() > LIGHT_PAGE_LUMINANCE
    LaunchedEffect(window, lightPage) {
        window ?: return@LaunchedEffect
        window.setWindowAnimations(0)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightPage
            isAppearanceLightNavigationBars = lightPage
        }
    }
}

/** Material's predictive back for a full page: it shrinks to 90 % as the swipe goes on. */
internal fun pageBackScale(progress: Float): Float = 1f - PAGE_BACK_SHRINK * progress.coerceIn(0f, 1f)

/** The shrinking page leans away from the edge the swipe started at, up to [marginPx] short of the screen's side. */
internal fun pageBackShift(
    progress: Float,
    widthPx: Float,
    marginPx: Float,
    fromLeftEdge: Boolean,
): Float {
    val room = (widthPx * PAGE_BACK_SHRINK / 2f - marginPx).coerceAtLeast(0f)
    val shift = room * progress.coerceIn(0f, 1f)
    return if (fromLeftEdge) shift else -shift
}

/** Corners round fully within the first quarter of the swipe. */
internal fun pageBackCornerShare(progress: Float): Float = (progress * PAGE_BACK_CORNER_RAMP).coerceIn(0f, 1f)

internal const val PAGE_ENTER_MILLIS = 260
internal const val PAGE_EXIT_MILLIS = 160
private const val PAGE_BACK_CANCEL_MILLIS = 180
private const val PAGE_RISE_DP = 40
private const val PAGE_BACK_SHRINK = 0.1f
private const val PAGE_BACK_MARGIN_DP = 8
private const val PAGE_BACK_CORNER_DP = 28
private const val PAGE_BACK_CORNER_RAMP = 4f
private const val LIGHT_PAGE_LUMINANCE = 0.5f
