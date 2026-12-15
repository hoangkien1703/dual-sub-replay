package com.kienhoang.dualsubreplay.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.sqrt

/*
 * Android 12+: the app-open animation moves the system's own splash view (AppOpenMotion.kt). The system hands it over
 * when the app's first frame is drawn; it then stays on top, still, while the first page loads underneath, so the
 * logo is never redrawn in another shape or size and never animates while the app is busy starting. The cyan behind
 * it is then swapped for a drawn cover of the same colour that slides down off the screen.
 */

/** The system splash icon view's visible middle: 2/3 of it (a 240 dp icon masked to 160 dp). */
private const val SPLASH_ICON_VISIBLE_SHARE = 2f / 3f

/** If the system never hands the splash over (some launches show none), the welcome intro still starts. */
private const val NO_SPLASH_GRACE_MS = 1_500L

private val SlideInterpolator = PathInterpolator(0.3f, 0f, 0.1f, 1f)
private val SweepInterpolator = PathInterpolator(0.45f, 0f, 0.55f, 1f)

/** The cover's soft edge is drawn as this many see-through bands, and its curve from this many straight pieces. */
private const val COVER_FEATHER_BANDS = 6
private const val COVER_CURVE_PIECES = 24

/** Plays [style] on the system splash view of this cold start. Call in onCreate, before the content is set. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun ComponentActivity.playAppOpenOnSplash(style: AppOpenStyle) {
    var handedOver = false
    splashScreen.setOnExitAnimationListener { splash ->
        handedOver = true
        lifecycleScope.launch {
            try {
                awaitAppReady()
                if (style == AppOpenStyle.HOP_AND_SLIDE_DOWN) hopSplashLogo(splash)
                slideSplashDown(splash)
            } finally {
                splash.remove()
                AppOpenMotion.end()
            }
        }
    }
    lifecycleScope.launch {
        delay(APP_OPEN_MAX_WAIT_MS + NO_SPLASH_GRACE_MS)
        if (!handedOver) AppOpenMotion.end()
    }
}

/** "Slide down": the app comes down over the cyan from the top, the logo fading as the cover goes. */
@RequiresApi(Build.VERSION_CODES.S)
private suspend fun slideSplashDown(splash: SplashScreenView) {
    val icon = splash.iconView
    val cover = SlideCover(SplashColor.toArgb())
    splash.background = cover
    AppOpenMotion.contentDrop = 1f
    animateFraction(SLIDE_MS, SlideInterpolator) { p ->
        cover.progress = p
        icon?.alpha = slideLogoAlpha(p)
        icon?.scaleX = slideLogoScale(p)
        icon?.scaleY = slideLogoScale(p)
        AppOpenMotion.contentDrop = slideContentDrop(p)
    }
}

/** The weekly hop: the logo grows a little and back while one light passes over it. */
@RequiresApi(Build.VERSION_CODES.S)
private suspend fun hopSplashLogo(splash: SplashScreenView) {
    val icon = splash.iconView ?: return
    val logo = visibleLogoBounds(splash, icon)
    val sweep =
        logo?.let {
            SweepView(splash.context, it).apply {
                pivotX = it.centerX()
                pivotY = it.centerY()
            }
        }
    sweep?.let { splash.addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
    animateFraction(LOGO_SWEEP_MS, LinearInterpolator()) { t ->
        val scale = hopScale(hopShare(t))
        icon.scaleX = scale
        icon.scaleY = scale
        sweep?.scaleX = scale
        sweep?.scaleY = scale
        sweep?.progress = SweepInterpolator.getInterpolation(t)
    }
    sweep?.let { splash.removeView(it) }
}

/** The logo's visible square inside [splash], from the icon view's place and size. */
private fun visibleLogoBounds(
    splash: View,
    icon: View,
): RectF? {
    if (icon.width == 0 || icon.height == 0) return null
    val splashAt = IntArray(2).also { splash.getLocationInWindow(it) }
    val iconAt = IntArray(2).also { icon.getLocationInWindow(it) }
    val cx = iconAt[0] - splashAt[0] + icon.width / 2f
    val cy = iconAt[1] - splashAt[1] + icon.height / 2f
    val half = minOf(icon.width, icon.height) * SPLASH_ICON_VISIBLE_SHARE / 2f
    return RectF(cx - half, cy - half, cx + half, cy + half)
}

/** Runs [onFrame] with 0 to 1 over [durationMs] (instant when the system's animations are off). */
private suspend fun animateFraction(
    durationMs: Long,
    interpolator: TimeInterpolator,
    onFrame: (Float) -> Unit,
) = suspendCancellableCoroutine { continuation ->
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = durationMs
    animator.interpolator = interpolator
    animator.addUpdateListener { onFrame(it.animatedValue as Float) }
    animator.addListener(
        object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                onFrame(1f)
                if (continuation.isActive) continuation.resume(Unit)
            }
        },
    )
    continuation.invokeOnCancellation { animator.cancel() }
    animator.start()
}

/** A band of light crossing [logo] once, clipped to its rounded square. */
private class SweepView(
    context: Context,
    private val logo: RectF,
) : View(context) {
    var progress = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip =
        Path().apply {
            val corner = logo.width() * LOGO_CORNER_SHARE
            addRoundRect(logo, corner, corner, Path.Direction.CW)
        }

    override fun onDraw(canvas: Canvas) {
        if (progress <= 0f || progress >= 1f) return
        val diagonal = sqrt(logo.width() * logo.width() + logo.height() * logo.height())
        val dx = logo.width() / diagonal
        val dy = logo.height() / diagonal
        val along = sweepBandCenter(diagonal, progress)
        val half = diagonal * SWEEP_BAND_SHARE
        val mx = logo.centerX() + dx * along
        val my = logo.centerY() + dy * along
        val light = android.graphics.Color.argb((SWEEP_LIGHT_ALPHA * 255).toInt(), 255, 255, 255)
        paint.shader =
            LinearGradient(
                mx - dx * half,
                my - dy * half,
                mx + dx * half,
                my + dy * half,
                intArrayOf(android.graphics.Color.TRANSPARENT, light, android.graphics.Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(logo, paint)
        canvas.restore()
    }
}

/** The splash's cyan as a cover whose curved, soft top edge slides from above the screen to below it. */
private class SlideCover(
    color: Int,
) : Drawable() {
    var progress = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    private val paint = Paint().apply { this.color = color }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        drawSlideCover(canvas, bounds.width().toFloat(), bounds.height().toFloat(), progress, paint, path)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Draws the slide's cover ([paint]'s colour) on a [width] x [height] canvas for [progress] 0 to 1: solid below its
 * curved top edge, fading out over the soft edge in a few see-through bands. Used by the system splash (Android 12+)
 * and by the app's own overlay on older phones.
 */
internal fun drawSlideCover(
    canvas: Canvas,
    width: Float,
    height: Float,
    progress: Float,
    paint: Paint,
    path: Path,
) {
    val edge = slideCoverEdge(height, progress)
    val feather = height * SLIDE_FEATHER_SHARE
    val alpha = paint.alpha
    coverBand(path, width, height, edge, top = feather / 2f, bottom = null)
    canvas.drawPath(path, paint)
    val band = feather / COVER_FEATHER_BANDS
    for (k in 0 until COVER_FEATHER_BANDS) {
        val top = -feather / 2f + k * band
        paint.alpha = (alpha * (k + 0.5f) / COVER_FEATHER_BANDS).toInt()
        coverBand(path, width, height, edge, top = top, bottom = top + band)
        canvas.drawPath(path, paint)
    }
    paint.alpha = alpha
}

/** The part of the screen between the curve moved down by [top] and by [bottom] (to the bottom of the screen if null). */
private fun coverBand(
    path: Path,
    width: Float,
    height: Float,
    edge: Float,
    top: Float,
    bottom: Float?,
) {
    path.reset()
    for (i in 0..COVER_CURVE_PIECES) {
        val x = width * i / COVER_CURVE_PIECES
        val y = slideCoverBoundary(x, width, height, edge) + top
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (bottom == null) {
        path.lineTo(width, height + 1f)
        path.lineTo(0f, height + 1f)
    } else {
        for (i in COVER_CURVE_PIECES downTo 0) {
            val x = width * i / COVER_CURVE_PIECES
            path.lineTo(x, slideCoverBoundary(x, width, height, edge) + bottom)
        }
    }
    path.close()
}
