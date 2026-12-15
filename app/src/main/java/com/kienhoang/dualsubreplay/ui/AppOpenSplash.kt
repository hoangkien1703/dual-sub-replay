package com.kienhoang.dualsubreplay.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import com.kienhoang.dualsubreplay.ui.theme.BRAND_SAPPHIRE
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.sqrt

/*
 * Android 12+: the app-open animation moves the system's own splash view (AppOpenMotion.kt). The system hands it over
 * when the app's first frame is drawn; it then stays on top, still, while the first page loads underneath, so the
 * logo is never redrawn in another shape or size and never animates while the app is busy starting. The cyan behind
 * it is swapped for a drawn cover of the same colour, where the logo's sapphire grows out of the bottom-left corner
 * while the first page loads; the cover then slides down off the screen.
 */

/** The system splash icon view's visible middle: 2/3 of it (a 240 dp icon masked to 160 dp). */
private const val SPLASH_ICON_VISIBLE_SHARE = 2f / 3f

/** If the system never hands the splash over (some launches show none), the welcome intro still starts. */
private const val NO_SPLASH_GRACE_MS = 1_500L

private val SlideInterpolator = PathInterpolator(0.3f, 0f, 0.1f, 1f)
private val BloomInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
private val SweepInterpolator = PathInterpolator(0.45f, 0f, 0.55f, 1f)

/** The cover's soft edges are drawn as this many see-through bands, and its curve from this many straight pieces. */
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
                val cover = AppOpenCover(SplashColor.toArgb())
                splash.background = cover
                // The sapphire grows while the first page loads, so it seldom adds to the wait.
                coroutineScope {
                    val bloom = async { animateFraction(BLOOM_MS, BloomInterpolator) { cover.bloom = it } }
                    awaitAppReady()
                    bloom.await()
                }
                if (style == AppOpenStyle.HOP_AND_SLIDE_DOWN) hopSplashLogo(splash)
                slideSplashDown(splash, cover)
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

/** "Slide down": the app comes down over the logo's colours from the top, the logo fading as the cover goes. */
@RequiresApi(Build.VERSION_CODES.S)
private suspend fun slideSplashDown(
    splash: SplashScreenView,
    cover: AppOpenCover,
) {
    val icon = splash.iconView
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

/** The splash's colours as a drawable: see [AppOpenCoverPainter]. */
private class AppOpenCover(
    cyan: Int,
) : Drawable() {
    var bloom = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    var progress = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    private val painter = AppOpenCoverPainter(cyan)

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        painter.draw(canvas, bounds.width().toFloat(), bounds.height().toFloat(), bloom, progress)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = painter.setAlpha(alpha)

    override fun setColorFilter(colorFilter: ColorFilter?) = painter.setColorFilter(colorFilter)

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Draws the app-open cover: the splash's [cyan] with the logo's sapphire growing out of the bottom-left corner as
 * [bloom][draw] goes 0 to 1 (the logo's own two corners, stretched over the screen), then the whole cover sliding down
 * off the screen as its progress goes 0 to 1. Used by the system splash (Android 12+) and by the app's own overlay on
 * older phones.
 */
internal class AppOpenCoverPainter(
    cyan: Int,
) {
    private val flat = Paint().apply { color = cyan }
    private val ramp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val matrix = Matrix()
    private val rampColors =
        intArrayOf(
            BRAND_SAPPHIRE.toArgb(),
            lerp(BRAND_SAPPHIRE, SplashColor, COVER_RAMP_MID_MIX).toArgb(),
            cyan,
        )
    private var rampWidth = -1f
    private var rampHeight = -1f

    fun setAlpha(alpha: Int) {
        flat.alpha = alpha
        ramp.alpha = alpha
    }

    fun setColorFilter(colorFilter: ColorFilter?) {
        flat.colorFilter = colorFilter
        ramp.colorFilter = colorFilter
    }

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        bloom: Float,
        progress: Float,
    ) {
        if (width <= 0f || height <= 0f) return
        sizeRamp(width, height)
        if (bloom >= 1f) {
            drawSlideCover(canvas, width, height, progress, ramp, path)
            return
        }
        drawSlideCover(canvas, width, height, progress, flat, path)
        if (bloom > 0f) drawBloom(canvas, width, height, bloom)
    }

    /** The logo's ramp over the screen: sapphire at the bottom-left corner, cyan towards the top right. */
    private fun sizeRamp(
        width: Float,
        height: Float,
    ) {
        if (width == rampWidth && height == rampHeight) return
        rampWidth = width
        rampHeight = height
        val shader =
            RadialGradient(0f, 0f, COVER_RAMP_REACH, rampColors, floatArrayOf(0f, COVER_RAMP_MID, 1f), Shader.TileMode.CLAMP)
        matrix.setScale(width, height)
        matrix.postTranslate(0f, height)
        shader.setLocalMatrix(matrix)
        ramp.shader = shader
    }

    /** The ramp inside a circle around the bottom-left corner, solid to its soft edge, which fades in a few bands. */
    private fun drawBloom(
        canvas: Canvas,
        width: Float,
        height: Float,
        bloom: Float,
    ) {
        val diagonal = hypot(width, height)
        val outer = bloomRadius(diagonal, bloom)
        val inner = bloomSolidRadius(diagonal, bloom)
        val alpha = ramp.alpha
        if (inner > 0f) canvas.drawCircle(0f, height, inner, ramp)
        val band = (outer - inner) / COVER_FEATHER_BANDS
        for (k in 0 until COVER_FEATHER_BANDS) {
            val from = inner + k * band
            if (from + band <= 0f) continue
            path.reset()
            path.fillType = Path.FillType.EVEN_ODD
            path.addCircle(0f, height, from + band, Path.Direction.CW)
            if (from > 0f) path.addCircle(0f, height, from, Path.Direction.CW)
            ramp.alpha = (alpha * (1f - (k + 0.5f) / COVER_FEATHER_BANDS)).toInt()
            canvas.drawPath(path, ramp)
        }
        ramp.alpha = alpha
        path.fillType = Path.FillType.WINDING
    }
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
