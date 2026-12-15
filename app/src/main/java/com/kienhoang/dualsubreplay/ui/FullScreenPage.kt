package com.kienhoang.dualsubreplay.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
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
 *
 * With [swipeToClose], a right-to-left swipe on the page (while Back would close it) drags the page with the finger
 * and closes it once let go far or fast enough; otherwise it springs back (owner request 2026-12-15, Messages box).
 * Swipes that something inside the page takes first, such as a message row's swipe to delete, don't move the page.
 */
@Composable
internal fun FullScreenPage(
    onDismiss: () -> Unit,
    backClosesPage: Boolean = true,
    onBackStep: () -> Unit = {},
    swipeToClose: Boolean = false,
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
        val swipeModifier =
            if (swipeToClose && backClosesPage) {
                Modifier.pointerInput(motion) { swipeToClosePage(motion, onClosed = { dismiss() }) }
            } else {
                Modifier
            }
        Box(
            Modifier.fillMaxSize().then(swipeModifier).graphicsLayer {
                val shown = motion.shown.value
                val back = motion.back
                val scale = pageBackScale(back)
                val swiped = swipeCloseShare(motion.swipe.value, size.width)
                alpha = shown * (1f - SWIPE_FADE * swiped)
                translationY = (1f - shown) * PAGE_RISE_DP.dp.toPx()
                scaleX = scale
                scaleY = scale
                translationX =
                    pageBackShift(back, size.width, PAGE_BACK_MARGIN_DP.dp.toPx(), motion.fromLeftEdge) + motion.swipe.value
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

    /** How far the page is dragged left by a swipe to close, in px (0 or less). */
    val swipe = Animatable(0f)
}

/** Follows a right-to-left drag, then closes the page or springs it back when the finger lifts. */
private suspend fun PointerInputScope.swipeToClosePage(
    motion: PageMotion,
    onClosed: () -> Unit,
) {
    val tracker = VelocityTracker()
    var dragged = 0f
    coroutineScope {
        fun springBack() {
            dragged = 0f
            launch { motion.swipe.animateTo(0f, Motion.move()) }
        }
        detectHorizontalDragGestures(
            onDragStart = {
                tracker.resetTracking()
                dragged = motion.swipe.value
            },
            onDragEnd = {
                val width = size.width.toFloat()
                if (!motion.closing && swipeClosePasses(dragged, width, tracker.calculateVelocity().x, density)) {
                    motion.closing = true
                    launch {
                        motion.swipe.animateTo(-width, tween(PAGE_EXIT_MILLIS, easing = FastOutLinearInEasing))
                        onClosed()
                    }
                } else if (!motion.closing) {
                    springBack()
                }
            },
            onDragCancel = { if (!motion.closing) springBack() },
        ) { change, dragAmount ->
            if (!motion.closing) {
                tracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                dragged = (dragged + dragAmount).coerceAtMost(0f)
                val target = dragged
                launch { motion.swipe.snapTo(target) }
            }
        }
    }
}

/** Share of the page's width dragged away, 0 to 1. */
internal fun swipeCloseShare(
    swipePx: Float,
    widthPx: Float,
): Float = if (widthPx <= 0f) 0f else (-swipePx / widthPx).coerceIn(0f, 1f)

/**
 * Whether a let-go swipe closes the page: dragged past [SWIPE_CLOSE_SHARE] of the width, or flung left fast
 * ([SWIPE_CLOSE_FLING_DP] dp a second) after moving at least a little. A fling back to the right keeps it open.
 */
internal fun swipeClosePasses(
    swipePx: Float,
    widthPx: Float,
    velocityXPx: Float,
    density: Float,
): Boolean {
    val share = swipeCloseShare(swipePx, widthPx)
    val fastLeft = velocityXPx < -SWIPE_CLOSE_FLING_DP * density && share > SWIPE_FLING_MIN_SHARE
    val fastRight = velocityXPx > SWIPE_CLOSE_FLING_DP * density
    return !fastRight && (share >= SWIPE_CLOSE_SHARE || fastLeft)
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
internal const val SWIPE_CLOSE_SHARE = 0.35f
internal const val SWIPE_CLOSE_FLING_DP = 1000f
private const val SWIPE_FLING_MIN_SHARE = 0.05f
private const val SWIPE_FADE = 0.4f
