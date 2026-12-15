package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.math.max
import kotlin.math.sqrt

/*
 * App-open animation (owner picks 2026-12-15, docs/specs/2026-12-15-motion-redesign.md, second round). The logo stays
 * still, exactly as the phone's own splash screen shows it, until the first page has drawn (or 2.5 s at most), and
 * only then moves, so it never runs while the app is busy starting and never leaves a blank screen:
 * - "Hold, then lift" (prototype 5A) on every cold start: the logo grows a little and fades while the page settles in;
 * - "Light sweep, then reveal" (prototype 5B) on the first open of each week, Monday to Sunday, but never on the very
 *   first open after install (the welcome page has its own logo intro then): one light passes over the logo, then
 *   the page opens out from the logo's own shape.
 * On Android 12+ it moves the system's splash view itself (AppOpenSplash.kt), so the shape is the phone's own; older
 * phones have no splash icon, so [AppOpenHost] draws the logo as a rounded tile instead. "Remove animations" skips it.
 */

internal enum class AppOpenStyle { LIFT, SWEEP_REVEAL }

/** The ISO week (Monday to Sunday) of the last cold start, like "2026-W51". */
internal const val APP_OPEN_WEEK_PREFERENCE = "app_open_week"

private const val APP_PREFERENCES = "dual_sub_preferences"

/** The longest the logo waits for the first page before it moves anyway (slow or no internet). */
internal const val APP_OPEN_MAX_WAIT_MS = 2_500L

internal const val LIFT_MS = 340L
internal const val LIFT_GROWTH = 0.12f
internal const val LIFT_CONTENT_START_SCALE = 0.95f
internal const val LOGO_SWEEP_MS = 700L
internal const val REVEAL_MS = 480L
internal const val REVEAL_CONTENT_START_SCALE = 1.04f

/** The icon fades this many times faster than the reveal opens. */
internal const val REVEAL_ICON_FADE_SPEED = 2.6f

/** The light band's peak opacity and its half-width as a share of the logo's diagonal. */
internal const val SWEEP_LIGHT_ALPHA = 0.34f
internal const val SWEEP_BAND_SHARE = 0.18f

/** The visible logo's corner, as a share of its size (a launcher tile). */
internal const val LOGO_CORNER_SHARE = 0.24f

/** Older phones: the logo tile drawn over the window background (no system splash icon before Android 12). */
private val FALLBACK_LOGO_SIZE = 112.dp

/** The system splash's background, set as the window background in themes.xml. */
internal val SplashBackground = Color(0xFF061416)

/** A slow in-out for the light sweep. */
internal val LogoSweepEasing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

/** App-open state the activity, the first page and the welcome intro share. */
internal object AppOpenMotion {
    /** False while the app-open animation runs, so the welcome logo intro can wait for it. */
    var finished by mutableStateOf(true)
        internal set

    /** True once the first page has drawn something worth showing. */
    var pageReady by mutableStateOf(true)
        private set

    /** The app under the logo: it settles from a little smaller (lift) or larger (reveal) to full size. */
    var contentScale by mutableFloatStateOf(1f)
        internal set

    internal var startedAt = 0L
        private set

    internal fun begin(
        now: Long,
        readyNow: Boolean,
    ) {
        startedAt = now
        finished = false
        pageReady = readyNow
        contentScale = 1f
    }

    /** The first page drew (the YouTube page committed its first frame); called on the main thread. */
    fun markPageReady() {
        pageReady = true
    }

    internal fun end() {
        contentScale = 1f
        finished = true
    }
}

/** How much longer the logo may wait for the first page, in ms. */
internal fun appOpenWaitLeft(
    startedAt: Long,
    now: Long,
    maxWaitMs: Long = APP_OPEN_MAX_WAIT_MS,
): Long = max(0L, startedAt + maxWaitMs - now)

/** Waits until the first page is ready, or until the longest wait runs out. */
internal suspend fun awaitAppReady() {
    val left = appOpenWaitLeft(AppOpenMotion.startedAt, SystemClock.uptimeMillis())
    withTimeoutOrNull(left) { snapshotFlow { AppOpenMotion.pageReady }.first { it } }
}

internal fun isoWeek(date: LocalDate): String =
    "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

/** Which animation a cold start gets; [lastWeek] is the week of the previous cold start, if any. */
internal fun appOpenStyle(
    lastWeek: String?,
    thisWeek: String,
    setupDone: Boolean,
): AppOpenStyle = if (setupDone && lastWeek != thisWeek) AppOpenStyle.SWEEP_REVEAL else AppOpenStyle.LIFT

/**
 * The animation for this cold start, and notes the week. Null when animations are off. Call once per cold start
 * (not after a rotation), before the content is set.
 */
internal fun startAppOpen(
    context: Context,
    today: LocalDate = LocalDate.now(),
): AppOpenStyle? {
    if (systemAnimationsOff(context)) return null
    val preferences = context.getSharedPreferences(APP_PREFERENCES, Context.MODE_PRIVATE)
    val thisWeek = isoWeek(today)
    val setupDone = preferences.getBoolean("onboarding_completed", false)
    val style =
        appOpenStyle(
            lastWeek = preferences.getString(APP_OPEN_WEEK_PREFERENCE, null),
            thisWeek = thisWeek,
            setupDone = setupDone,
        )
    preferences.edit().putString(APP_OPEN_WEEK_PREFERENCE, thisWeek).apply()
    // Before setup the first page is the welcome page, drawn by the app itself: ready at once.
    AppOpenMotion.begin(SystemClock.uptimeMillis(), readyNow = !setupDone)
    return style
}

/**
 * [content], settling in under the logo while the app-open animation plays. With [drawLogo] (phones before
 * Android 12) the logo is drawn here; on newer phones the system splash view is moved instead (AppOpenSplash.kt).
 */
@Composable
internal fun AppOpenHost(
    style: AppOpenStyle?,
    drawLogo: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        if (style == null) {
            content()
        } else {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = AppOpenMotion.contentScale
                    scaleY = AppOpenMotion.contentScale
                },
            ) { content() }
            if (drawLogo) AppOpenOverlay(style)
        }
    }
}

@Composable
private fun AppOpenOverlay(style: AppOpenStyle) {
    var done by remember { mutableStateOf(false) }
    val sweep = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(style) {
        try {
            awaitAppReady()
            if (style == AppOpenStyle.SWEEP_REVEAL) {
                sweep.animateTo(1f, tween(LOGO_SWEEP_MS.toInt(), easing = LogoSweepEasing))
                AppOpenMotion.contentScale = REVEAL_CONTENT_START_SCALE
                exit.animateTo(1f, tween(REVEAL_MS.toInt(), easing = Motion.BrandEasing)) {
                    AppOpenMotion.contentScale = revealContentScale(value)
                }
            } else {
                AppOpenMotion.contentScale = LIFT_CONTENT_START_SCALE
                exit.animateTo(1f, tween(LIFT_MS.toInt(), easing = Motion.BrandEasing)) {
                    AppOpenMotion.contentScale = liftContentScale(value)
                }
            }
        } finally {
            done = true
            AppOpenMotion.end()
        }
    }
    if (done) return
    val reveal = style == AppOpenStyle.SWEEP_REVEAL
    Canvas(
        Modifier.fillMaxSize().testTag("app_open_animation").graphicsLayer {
            alpha = if (reveal) 1f else 1f - exit.value
        },
    ) {
        val logo = FALLBACK_LOGO_SIZE.toPx()
        val p = exit.value
        if (reveal) drawBackgroundWithHole(revealHole(size, center, logo, p)) else drawRect(SplashBackground)
        val iconAlpha = if (reveal) revealIconAlpha(p) else 1f
        val shown = logo * (if (reveal) 1f else 1f + LIFT_GROWTH * p)
        if (iconAlpha > 0f) {
            val tile = RoundRect(Rect(center, shown / 2f), CornerRadius(shown * LOGO_CORNER_SHARE))
            clipPath(Path().apply { addRoundRect(tile) }) {
                drawBrandIcon(center, shown)
                if (sweep.value > 0f && sweep.value < 1f) drawLogoSweep(Rect(center, shown / 2f), sweep.value)
                if (iconAlpha < 1f) drawRect(SplashBackground, alpha = 1f - iconAlpha)
            }
        }
    }
}

/** The lift: the app grows from 95 % to full size as the logo fades. */
internal fun liftContentScale(progress: Float): Float =
    LIFT_CONTENT_START_SCALE + (1f - LIFT_CONTENT_START_SCALE) * progress.coerceIn(0f, 1f)

/** The reveal: the app settles from 104 % to full size as it opens out. */
internal fun revealContentScale(progress: Float): Float =
    REVEAL_CONTENT_START_SCALE + (1f - REVEAL_CONTENT_START_SCALE) * progress.coerceIn(0f, 1f)

/** The logo is gone within the first part of the reveal. */
internal fun revealIconAlpha(progress: Float): Float = (1f - REVEAL_ICON_FADE_SPEED * progress).coerceIn(0f, 1f)

/**
 * The hole the app shows through: the logo's own rounded square at the start, growing past every corner of the
 * screen (its corners squaring off) at the end.
 */
internal fun revealHole(
    screen: Size,
    center: Offset,
    logoSize: Float,
    progress: Float,
): RoundRect {
    val p = progress.coerceIn(0f, 1f)
    val startHalf = logoSize / 2f
    val endHalfW = max(center.x, screen.width - center.x) * REVEAL_OVERSHOOT
    val endHalfH = max(center.y, screen.height - center.y) * REVEAL_OVERSHOOT
    val halfW = startHalf + (endHalfW - startHalf) * p
    val halfH = startHalf + (endHalfH - startHalf) * p
    return RoundRect(
        Rect(center.x - halfW, center.y - halfH, center.x + halfW, center.y + halfH),
        CornerRadius(logoSize * LOGO_CORNER_SHARE * (1f - p)),
    )
}

private const val REVEAL_OVERSHOOT = 1.5f

private fun DrawScope.drawBackgroundWithHole(hole: RoundRect) {
    val path =
        Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(hole)
        }
    drawPath(path, SplashBackground)
}

/**
 * Where the light band is along the logo's top-left to bottom-right diagonal, from its centre, for [progress] 0 to 1:
 * it starts just outside one corner and ends just outside the other.
 */
internal fun sweepBandCenter(
    diagonal: Float,
    progress: Float,
): Float {
    val band = diagonal * SWEEP_BAND_SHARE
    return -diagonal / 2f - band + (diagonal + 2 * band) * progress.coerceIn(0f, 1f)
}

/** One band of light crossing [area] from its top-left to its bottom-right as [progress] goes 0 to 1. */
private fun DrawScope.drawLogoSweep(
    area: Rect,
    progress: Float,
) {
    val diagonal = sqrt(area.width * area.width + area.height * area.height)
    val along = sweepBandCenter(diagonal, progress)
    val half = diagonal * SWEEP_BAND_SHARE
    val dir = Offset(area.width / diagonal, area.height / diagonal)
    val middle = area.center + dir * along
    val light = Color.White.copy(alpha = SWEEP_LIGHT_ALPHA)
    drawRect(
        Brush.linearGradient(listOf(Color.Transparent, light, Color.Transparent), start = middle - dir * half, end = middle + dir * half),
        topLeft = area.topLeft,
        size = area.size,
    )
}
