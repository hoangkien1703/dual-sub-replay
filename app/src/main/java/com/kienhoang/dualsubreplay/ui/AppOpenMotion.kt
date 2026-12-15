package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.math.hypot

/*
 * App-open animation (owner picks 2026-12-15, docs/specs/2026-12-15-motion-redesign.md). On a cold start the app takes
 * over from the system splash with the same icon in the same place, then:
 * - "Reveal from the logo" (prototype 2C) on the first open of each week, Monday to Sunday, but never on the very
 *   first open after install (the welcome page has its own logo intro then);
 * - "Play pop, zoom through" (prototype 2A) on every other cold start.
 * The app is composed underneath from the first frame and the overlay takes no touches, so it never makes anyone
 * wait. "Remove animations" skips it.
 */

internal enum class AppOpenStyle { ZOOM_THROUGH, LOGO_REVEAL }

/** The ISO week (Monday to Sunday) of the last cold start, like "2026-W51". */
internal const val APP_OPEN_WEEK_PREFERENCE = "app_open_week"

private const val APP_PREFERENCES = "dual_sub_preferences"

/** The splash icon's visible circle (Android 12+ splash: a 240 dp adaptive icon masked to 160 dp). */
private val SPLASH_ICON_SIZE = 160.dp

/** The system splash's background, set as the window background in themes.xml. */
private val SplashBackground = Color(0xFF061416)
private val RevealRing = Color(0xFF00C5E5)

private const val POP_SCALE = 1.18f
private const val POP_UP_MS = 140
private const val ZOOM_MS = 420
private const val REVEAL_MS = 800
private const val ZOOM_ICON_GROWTH = 1.6f
private const val REVEAL_ICON_GROWTH = 0.25f
private const val ICON_FADE_SPEED = 1.4f
private const val REVEAL_ICON_FADE_SPEED = 2.2f

/** False while the app-open animation runs, so the welcome logo intro can wait for it. */
internal object AppOpenMotion {
    var finished by mutableStateOf(true)
        internal set
}

internal fun isoWeek(date: LocalDate): String =
    "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

/** Which animation a cold start gets; [lastWeek] is the week of the previous cold start, if any. */
internal fun appOpenStyle(
    lastWeek: String?,
    thisWeek: String,
    setupDone: Boolean,
): AppOpenStyle = if (setupDone && lastWeek != thisWeek) AppOpenStyle.LOGO_REVEAL else AppOpenStyle.ZOOM_THROUGH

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
    val style =
        appOpenStyle(
            lastWeek = preferences.getString(APP_OPEN_WEEK_PREFERENCE, null),
            thisWeek = thisWeek,
            setupDone = preferences.getBoolean("onboarding_completed", false),
        )
    preferences.edit().putString(APP_OPEN_WEEK_PREFERENCE, thisWeek).apply()
    AppOpenMotion.finished = false
    return style
}

/** [content] with the app-open animation over it when [style] is set. */
@Composable
internal fun AppOpenHost(
    style: AppOpenStyle?,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        content()
        if (style != null) AppOpenOverlay(style)
    }
}

@Composable
private fun AppOpenOverlay(style: AppOpenStyle) {
    var done by remember { mutableStateOf(false) }
    val triangle = remember { Animatable(1f) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(style) {
        triangle.animateTo(POP_SCALE, tween(POP_UP_MS, easing = FastOutSlowInEasing))
        launch { triangle.animateTo(1f, Motion.pop()) }
        val duration = if (style == AppOpenStyle.LOGO_REVEAL) REVEAL_MS else ZOOM_MS
        progress.animateTo(1f, tween(duration, easing = Motion.BrandEasing))
        done = true
        AppOpenMotion.finished = true
    }
    if (done) return
    val iconSize = SPLASH_ICON_SIZE
    Box(Modifier.fillMaxSize().testTag("app_open_animation")) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val p = progress.value
            if (style == AppOpenStyle.LOGO_REVEAL) {
                drawRevealBackground(p)
            } else {
                drawRect(SplashBackground, alpha = 1f - p)
            }
        }
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                val p = progress.value
                val reveal = style == AppOpenStyle.LOGO_REVEAL
                val growth = if (reveal) REVEAL_ICON_GROWTH else ZOOM_ICON_GROWTH
                val fade = if (reveal) REVEAL_ICON_FADE_SPEED else ICON_FADE_SPEED
                scaleX = 1f + growth * p
                scaleY = 1f + growth * p
                alpha = (1f - fade * p).coerceIn(0f, 1f)
            },
        ) {
            val visible = iconSize.toPx()
            clipPath(Path().apply { addOval(Rect(center, visible / 2f)) }) {
                drawBrandIcon(center, visible, triangle.value)
            }
        }
    }
}

/** The splash background with a growing round hole from the logo, edged by a fading cyan ring. */
private fun DrawScope.drawRevealBackground(progress: Float) {
    val farthest = hypot(size.width / 2f, size.height / 2f)
    val radius = farthest * progress
    drawRect(SplashBackground)
    drawCircle(Color.Transparent, radius = radius, center = center, blendMode = BlendMode.Clear)
    if (radius > 0f) {
        drawCircle(
            RevealRing.copy(alpha = 0.9f * (1f - progress)),
            radius = radius,
            center = center,
            style = Stroke(width = 3.dp.toPx()),
        )
    }
}
