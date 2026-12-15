package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * App-open animation (owner pick 2026-12-15, third round "D, with F weekly"; docs/specs/2026-12-15-motion-redesign.md).
 * Like Duolingo: the phone's splash is the brand cyan with the logo in the middle. As soon as the app has drawn its
 * first frame, the logo's sapphire grows out of the bottom-left corner over the cyan (owner pick "use both colours":
 * the logo's two corners, big), while the first page loads underneath. The logo stays still until that page has drawn
 * (or 2.5 s at most) and the sapphire has filled in, and then:
 * - "Slide down" (prototype D) on every cold start: the app comes down over the cyan from the top behind a soft,
 *   curved edge, the logo fading and shrinking a little as it goes, the app settling down into place;
 * - "Hop, then slide down" (prototype F) on the first open of each week, Monday to Sunday, but never on the very
 *   first open after install (the welcome page has its own logo intro then): the logo hops once while a light passes
 *   over it, then the same slide.
 * On Android 12+ it moves the system's splash view itself (AppOpenSplash.kt), so the logo is the phone's own; older
 * phones have no splash icon, so [AppOpenHost] draws the cyan and the logo instead. "Remove animations" skips it.
 */

internal enum class AppOpenStyle { SLIDE_DOWN, HOP_AND_SLIDE_DOWN }

/** The ISO week (Monday to Sunday) of the last cold start, like "2026-W51". */
internal const val APP_OPEN_WEEK_PREFERENCE = "app_open_week"

private const val APP_PREFERENCES = "dual_sub_preferences"

/** The longest the logo waits for the first page before it moves anyway (slow or no internet). */
internal const val APP_OPEN_MAX_WAIT_MS = 2_500L

/** The sapphire's growth from the bottom-left corner; it runs while the first page loads. */
internal const val BLOOM_MS = 500L

/** At its end the sapphire's circle reaches this many screen diagonals, with a soft edge of [BLOOM_SOFT_SHARE] of one. */
internal const val BLOOM_REACH = 1.25f
internal const val BLOOM_SOFT_SHARE = 0.18f

/**
 * The cover's ramp, like the logo's: sapphire at the bottom-left corner, [COVER_RAMP_MID_MIX] of the way to cyan at
 * [COVER_RAMP_MID] of its reach, cyan at [COVER_RAMP_REACH] screen widths and heights from the corner.
 */
internal const val COVER_RAMP_REACH = 1.2f
internal const val COVER_RAMP_MID = 0.45f
internal const val COVER_RAMP_MID_MIX = 0.55f

/** The slide: how long it takes, and how far (dp) the app comes down into place during it. */
internal const val SLIDE_MS = 620L
internal const val SLIDE_CONTENT_DROP_DP = 36

/** The cover's curve (how much lower its middle is than its sides) and its soft edge, as shares of the screen height. */
internal const val SLIDE_CURVE_SHARE = 0.15f
internal const val SLIDE_FEATHER_SHARE = 0.09f

/** The logo is gone within this first share of the slide, shrinking by [SLIDE_LOGO_SHRINK] as it fades. */
internal const val SLIDE_LOGO_OUT_SHARE = 0.45f
internal const val SLIDE_LOGO_SHRINK = 0.1f

/** The weekly hop: the logo grows by [HOP_GROWTH] and back over [HOP_MS], while the light ([LOGO_SWEEP_MS]) passes. */
internal const val LOGO_SWEEP_MS = 700L
internal const val HOP_MS = 550L
internal const val HOP_GROWTH = 0.08f

/** The light band's peak opacity and its half-width as a share of the logo's diagonal. */
internal const val SWEEP_LIGHT_ALPHA = 0.34f
internal const val SWEEP_BAND_SHARE = 0.18f

/** The visible logo's corner, as a share of its size (a launcher tile). */
internal const val LOGO_CORNER_SHARE = 0.24f

/** Older phones: the logo tile drawn over the window background (no system splash icon before Android 12). */
private val FALLBACK_LOGO_SIZE = 112.dp

/** The splash's cyan (launcher_background, set as windowSplashScreenBackground in themes.xml). */
internal val SplashColor = Color(0xFF00C5E5)

/** A long, soft stop for the slide. */
internal val SlideEasing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/** A soft start and a long stop for the sapphire's growth. */
internal val BloomEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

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

    /** How much of its [SLIDE_CONTENT_DROP_DP] the app still has to come down, 1 to 0, while the cover slides. */
    var contentDrop by mutableFloatStateOf(0f)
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
        contentDrop = 0f
    }

    /** The first page drew (the YouTube page committed its first frame); called on the main thread. */
    fun markPageReady() {
        pageReady = true
    }

    internal fun end() {
        contentDrop = 0f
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
): AppOpenStyle = if (setupDone && lastWeek != thisWeek) AppOpenStyle.HOP_AND_SLIDE_DOWN else AppOpenStyle.SLIDE_DOWN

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
 * [content], coming down into place as the cover slides away. With [drawLogo] (phones before Android 12) the cyan and
 * the logo are drawn here; on newer phones the system splash view is moved instead (AppOpenSplash.kt).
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
                    translationY = -SLIDE_CONTENT_DROP_DP.dp.toPx() * AppOpenMotion.contentDrop
                },
            ) { content() }
            if (drawLogo) AppOpenOverlay(style)
        }
    }
}

@Composable
private fun AppOpenOverlay(style: AppOpenStyle) {
    var done by remember { mutableStateOf(false) }
    val bloom = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val slide = remember { Animatable(0f) }
    LaunchedEffect(style) {
        try {
            // The sapphire grows while the first page loads, so it seldom adds to the wait.
            coroutineScope {
                val growing = async { bloom.animateTo(1f, tween(BLOOM_MS.toInt(), easing = BloomEasing)) }
                awaitAppReady()
                growing.await()
            }
            if (style == AppOpenStyle.HOP_AND_SLIDE_DOWN) hop.animateTo(1f, tween(LOGO_SWEEP_MS.toInt(), easing = LinearEasing))
            AppOpenMotion.contentDrop = 1f
            slide.animateTo(1f, tween(SLIDE_MS.toInt(), easing = SlideEasing)) {
                AppOpenMotion.contentDrop = slideContentDrop(value)
            }
        } finally {
            done = true
            AppOpenMotion.end()
        }
    }
    if (done) return
    val cover = remember { AppOpenCoverPainter(SplashColor.toArgb()) }
    Box(Modifier.fillMaxSize().testTag("app_open_animation"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { cover.draw(it.nativeCanvas, size.width, size.height, bloom.value, slide.value) }
        }
        Canvas(
            Modifier.size(FALLBACK_LOGO_SIZE).graphicsLayer {
                val scale = slideLogoScale(slide.value) * hopScale(hopShare(hop.value))
                scaleX = scale
                scaleY = scale
                alpha = slideLogoAlpha(slide.value)
            },
        ) {
            val tile = RoundRect(Rect(Offset.Zero, size), CornerRadius(size.width * LOGO_CORNER_SHARE))
            clipPath(Path().apply { addRoundRect(tile) }) {
                drawBrandIcon(center, size.width)
                val light = LogoSweepEasing.transform(hop.value)
                if (light > 0f && light < 1f) drawLogoSweep(Rect(Offset.Zero, size), light)
            }
        }
    }
}

/** The outer edge of the sapphire's circle around the bottom-left corner, in px, for [bloom] 0 to 1. */
internal fun bloomRadius(
    diagonal: Float,
    bloom: Float,
): Float = diagonal * BLOOM_REACH * bloom.coerceIn(0f, 1f)

/** Inside this radius the sapphire's circle is solid; between it and [bloomRadius] it fades out. */
internal fun bloomSolidRadius(
    diagonal: Float,
    bloom: Float,
): Float = bloomRadius(diagonal, bloom) - diagonal * BLOOM_SOFT_SHARE

/** Where the cover's curved top edge is at its middle, in px, for [progress] 0 to 1: above the screen, then below it. */
internal fun slideCoverEdge(
    height: Float,
    progress: Float,
): Float {
    val curve = height * SLIDE_CURVE_SHARE
    val feather = height * SLIDE_FEATHER_SHARE
    return -feather + (height + curve + 2 * feather) * progress.coerceIn(0f, 1f)
}

/** The cover's top edge at [x]: lowest in the middle ([edge]), curving up towards both sides. */
internal fun slideCoverBoundary(
    x: Float,
    width: Float,
    height: Float,
    edge: Float,
): Float {
    val u = (x - width / 2f) / (width / 2f)
    return edge - height * SLIDE_CURVE_SHARE * u * u
}

/** How much of its drop the app still has to come down, 1 at the start of the slide and 0 at its end. */
internal fun slideContentDrop(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

/** The logo fades out over the first part of the slide. */
internal fun slideLogoAlpha(progress: Float): Float = (1f - progress / SLIDE_LOGO_OUT_SHARE).coerceIn(0f, 1f)

/** And shrinks a little as it fades. */
internal fun slideLogoScale(progress: Float): Float = 1f - SLIDE_LOGO_SHRINK * (progress / SLIDE_LOGO_OUT_SHARE).coerceIn(0f, 1f)

/** The hop's place, 0 to 1, for a share of the light's time (the hop is the shorter of the two and starts with it). */
internal fun hopShare(lightTime: Float): Float = (lightTime * LOGO_SWEEP_MS / HOP_MS).coerceIn(0f, 1f)

/** The logo's size during the hop: up by [HOP_GROWTH] and smoothly back. */
internal fun hopScale(progress: Float): Float = 1f + HOP_GROWTH * sin(PI * progress.coerceIn(0f, 1f)).toFloat()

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
