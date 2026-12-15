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
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
 * logo is never redrawn in another shape or size and never animates while the app is busy starting.
 */

/** The system splash icon view's visible middle: 2/3 of it (a 240 dp icon masked to 160 dp). */
private const val SPLASH_ICON_VISIBLE_SHARE = 2f / 3f

/** If the system never hands the splash over (some launches show none), the welcome intro still starts. */
private const val NO_SPLASH_GRACE_MS = 1_500L

private val BrandInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
private val SweepInterpolator = PathInterpolator(0.45f, 0f, 0.55f, 1f)

/** Plays [style] on the system splash view of this cold start. Call in onCreate, before the content is set. */
@RequiresApi(Build.VERSION_CODES.S)
internal fun ComponentActivity.playAppOpenOnSplash(style: AppOpenStyle) {
    var handedOver = false
    splashScreen.setOnExitAnimationListener { splash ->
        handedOver = true
        lifecycleScope.launch {
            try {
                awaitAppReady()
                when (style) {
                    AppOpenStyle.LIFT -> liftSplash(splash)
                    AppOpenStyle.SWEEP_REVEAL -> sweepAndRevealSplash(splash)
                }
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

/** "Hold, then lift": the logo grows a little while the splash fades and the app settles to full size. */
@RequiresApi(Build.VERSION_CODES.S)
private suspend fun liftSplash(splash: SplashScreenView) {
    val icon = splash.iconView
    AppOpenMotion.contentScale = LIFT_CONTENT_START_SCALE
    animateFraction(LIFT_MS, BrandInterpolator) { p ->
        icon?.scaleX = 1f + LIFT_GROWTH * p
        icon?.scaleY = 1f + LIFT_GROWTH * p
        splash.alpha = 1f - p
        AppOpenMotion.contentScale = liftContentScale(p)
    }
}

/** "Light sweep, then reveal": one light over the logo, then the app opens out from the logo's shape. */
@RequiresApi(Build.VERSION_CODES.S)
private suspend fun sweepAndRevealSplash(splash: SplashScreenView) {
    val icon = splash.iconView
    val logo = icon?.let { visibleLogoBounds(splash, it) }
    if (icon == null || logo == null) {
        liftSplash(splash)
        return
    }
    val sweep = SweepView(splash.context, logo)
    splash.addView(sweep, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    animateFraction(LOGO_SWEEP_MS, SweepInterpolator) { p -> sweep.progress = p }
    splash.removeView(sweep)
    val background = HoleBackground(SplashBackground.toArgb(), logo)
    splash.background = background
    AppOpenMotion.contentScale = REVEAL_CONTENT_START_SCALE
    animateFraction(REVEAL_MS, BrandInterpolator) { p ->
        background.progress = p
        icon.alpha = revealIconAlpha(p)
        AppOpenMotion.contentScale = revealContentScale(p)
    }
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

/** The splash's background with the reveal's growing hole cut out of it (see [revealHole]). */
private class HoleBackground(
    color: Int,
    private val logo: RectF,
) : Drawable() {
    var progress = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val box = bounds
        val hole =
            revealHole(
                Size(box.width().toFloat(), box.height().toFloat()),
                Offset(logo.centerX(), logo.centerY()),
                logo.width(),
                progress,
            )
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(RectF(box), Path.Direction.CW)
        val corner = hole.topLeftCornerRadius.x
        path.addRoundRect(RectF(hole.left, hole.top, hole.right, hole.bottom), corner, corner, Path.Direction.CW)
        canvas.drawPath(path, paint)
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
