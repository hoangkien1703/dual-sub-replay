package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * How one kind of firework blooms: [lifeMs] from the burst to the last spark, how hard its sparks fall ([gravity], in
 * the area's shorter side), how long their streaks are ([trail], in the burst's progress) and whether they glitter
 * as they fade.
 */
internal enum class FireworkShape(
    val lifeMs: Long,
    val gravity: Float,
    val trail: Float,
    val twinkles: Boolean,
) {
    /** A round ball of sparks in two colors. */
    PEONY(lifeMs = 1_300L, gravity = 0.07f, trail = 0.16f, twinkles = false),

    /** A fuller ball with long streaks that glitter at the end. */
    CHRYSANTHEMUM(lifeMs = 1_500L, gravity = 0.09f, trail = 0.3f, twinkles = true),

    /** One clean ring. */
    RING(lifeMs = 1_200L, gravity = 0.05f, trail = 0.1f, twinkles = false),

    /** Gold streaks that droop down like willow branches. */
    WILLOW(lifeMs = 1_900L, gravity = 0.22f, trail = 0.4f, twinkles = true),
}

/** One spark of a burst: its direction and how far it flies, as a fraction of the burst's radius. */
internal data class FireworkSpark(
    val angle: Float,
    val speed: Float,
    /** Drawn in the firework's second color. */
    val second: Boolean,
)

/**
 * One firework: a rocket leaves the bottom at [startX] at [launchMs], climbs for [riseMs] while slowing down, then
 * bursts at ([x], [y]) into [sparks]. Places are fractions of the area; [radius] is a fraction of its shorter side.
 */
internal data class Firework(
    val launchMs: Long,
    val riseMs: Long,
    val startX: Float,
    val x: Float,
    val y: Float,
    val shape: FireworkShape,
    val colorIndex: Int,
    val secondColorIndex: Int,
    val radius: Float,
    val sparks: List<FireworkSpark>,
) {
    val burstMs: Long get() = launchMs + riseMs
    val endMs: Long get() = burstMs + shape.lifeMs
}

private class Launch(
    val atMs: Long,
    val shape: FireworkShape,
    val x: Float? = null,
    val y: Float? = null,
)

/** The big show: bursts of every shape, ending with three at once (a gold willow in the middle). */
private val BIG_LAUNCHES =
    listOf(
        Launch(0L, FireworkShape.PEONY),
        Launch(250L, FireworkShape.CHRYSANTHEMUM),
        Launch(600L, FireworkShape.RING),
        Launch(900L, FireworkShape.PEONY),
        Launch(1_300L, FireworkShape.WILLOW),
        Launch(1_600L, FireworkShape.CHRYSANTHEMUM),
        Launch(2_000L, FireworkShape.PEONY),
        Launch(2_300L, FireworkShape.RING),
        Launch(2_700L, FireworkShape.CHRYSANTHEMUM),
        Launch(3_050L, FireworkShape.WILLOW, x = 0.5f, y = 0.2f),
        Launch(3_100L, FireworkShape.PEONY, x = 0.25f, y = 0.3f),
        Launch(3_150L, FireworkShape.PEONY, x = 0.75f, y = 0.3f),
    )

private val SMALL_LAUNCHES =
    listOf(
        Launch(0L, FireworkShape.PEONY),
        Launch(300L, FireworkShape.CHRYSANTHEMUM),
        Launch(600L, FireworkShape.RING),
    )

/** The same fireworks every time: the big show has more, larger and fuller bursts than the small show of later opens. */
internal fun fireworkShow(big: Boolean): List<Firework> {
    val random = Random(if (big) BIG_SEED else SMALL_SEED)
    val launches = if (big) BIG_LAUNCHES else SMALL_LAUNCHES
    return launches.mapIndexed { index, launch ->
        val x = launch.x ?: (0.15f + random.nextFloat() * 0.7f)
        val y = launch.y ?: (0.12f + random.nextFloat() * 0.28f)
        val colorIndex = if (launch.shape == FireworkShape.WILLOW) GOLD else 1 + index % (FIREWORK_COLORS - 1)
        Firework(
            launchMs = launch.atMs,
            riseMs = if (big) BIG_RISE_MS else SMALL_RISE_MS,
            startX = (x + (random.nextFloat() - 0.5f) * 0.16f).coerceIn(0.05f, 0.95f),
            x = x,
            y = y,
            shape = launch.shape,
            colorIndex = colorIndex,
            secondColorIndex = (colorIndex + 3) % FIREWORK_COLORS,
            radius = fireworkRadius(random, launch.shape, big),
            sparks = fireworkSparks(random, launch.shape, big),
        )
    }
}

private fun fireworkRadius(
    random: Random,
    shape: FireworkShape,
    big: Boolean,
): Float =
    when {
        !big -> 0.14f + random.nextFloat() * 0.05f
        shape == FireworkShape.WILLOW -> 0.24f + random.nextFloat() * 0.06f
        else -> 0.2f + random.nextFloat() * 0.08f
    }

private fun fireworkSparks(
    random: Random,
    shape: FireworkShape,
    big: Boolean,
): List<FireworkSpark> {
    val count =
        when (shape) {
            FireworkShape.PEONY -> if (big) 64 else 44
            FireworkShape.CHRYSANTHEMUM -> if (big) 80 else 52
            FireworkShape.RING -> if (big) 48 else 36
            FireworkShape.WILLOW -> 60
        }
    val step = 2 * PI.toFloat() / count
    return List(count) { index ->
        val jitter = if (shape == FireworkShape.RING) 0f else (random.nextFloat() - 0.5f) * step
        val speed =
            when (shape) {
                FireworkShape.PEONY -> 0.5f + random.nextFloat() * 0.5f
                FireworkShape.CHRYSANTHEMUM -> 0.85f + random.nextFloat() * 0.15f
                FireworkShape.RING -> 1f
                FireworkShape.WILLOW -> 0.55f + random.nextFloat() * 0.4f
            }
        val second =
            when (shape) {
                FireworkShape.PEONY -> random.nextFloat() < 0.35f
                FireworkShape.RING -> index % 2 == 1
                else -> false
            }
        FireworkSpark(angle = index * step + jitter, speed = speed, second = second)
    }
}

/** Fireworks colors, from the theme: [GOLD] (the theme's amber) first, then the others. */
internal fun fireworkColors(
    gold: Color,
    others: List<Color>,
): List<Color> = (listOf(gold) + others).let { colors -> List(FIREWORK_COLORS) { colors[it % colors.size] } }

internal const val GOLD = 0
private const val FIREWORK_COLORS = 6
private const val BIG_RISE_MS = 750L
private const val SMALL_RISE_MS = 650L
private const val BIG_SEED = 2027
private const val SMALL_SEED = 101

/** Draws the fireworks at [time]: the rising rockets with their sparkling trails, then the bursts. */
internal fun DrawScope.drawFireworks(
    fireworks: List<Firework>,
    time: Long,
    colors: List<Color>,
    flash: Color,
) {
    val side = min(size.width, size.height)
    val dot = 2.2.dp.toPx()
    fireworks.forEach { firework ->
        if (time < firework.launchMs || time >= firework.endMs) return@forEach
        if (time < firework.burstMs) {
            val climb = (time - firework.launchMs).toFloat() / firework.riseMs
            drawRocket(firework, climb, time, colors, flash, dot)
        } else {
            drawBloom(firework, time, colors, flash, dot, side)
        }
    }
}

private fun DrawScope.rocketAt(
    firework: Firework,
    progress: Float,
): Offset {
    // It slows down as it climbs, like a real shell.
    val eased = 1f - (1f - progress) * (1f - progress)
    val x = firework.startX + (firework.x - firework.startX) * eased
    val y = 1.02f + (firework.y - 1.02f) * eased
    return Offset(x * size.width, y * size.height)
}

private fun DrawScope.drawRocket(
    firework: Firework,
    progress: Float,
    time: Long,
    colors: List<Color>,
    flash: Color,
    dot: Float,
) {
    val color = colors[firework.colorIndex]
    // A glowing streak behind the shell, then loose sparks that flicker and drift as they fall behind.
    var from = rocketAt(firework, progress)
    for (segment in 1..ROCKET_STREAK_SEGMENTS) {
        val to = rocketAt(firework, (progress - segment * ROCKET_STREAK_STEP).coerceAtLeast(0f))
        val fade = 1f - (segment - 1f) / ROCKET_STREAK_SEGMENTS
        drawLine(color.copy(alpha = 0.7f * fade), from, to, strokeWidth = dot * 0.9f * fade + dot * 0.2f)
        from = to
    }
    repeat(ROCKET_TRAIL_DOTS) { step ->
        val back = progress - (step + 2) * ROCKET_TRAIL_STEP
        if (back < 0f) return@repeat
        val fade = 1f - step.toFloat() / ROCKET_TRAIL_DOTS
        val sparkle = 0.5f + 0.5f * sin(time / 25f + step * 1.9f + firework.launchMs)
        val wobble = sin(step * 2.3f + time / 40f) * dot * (0.5f + step * 0.25f)
        val at = rocketAt(firework, back)
        drawCircle(color.copy(alpha = 0.9f * fade * sparkle), dot * 0.45f * fade + dot * 0.15f, Offset(at.x + wobble, at.y))
    }
    val head = rocketAt(firework, progress)
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.6f), color.copy(alpha = 0f)), head, dot * 3f), dot * 3f, head)
    drawCircle(flash, dot * 0.9f, head)
}

private fun DrawScope.drawBloom(
    firework: Firework,
    time: Long,
    colors: List<Color>,
    flash: Color,
    dot: Float,
    side: Float,
) {
    val shape = firework.shape
    val progress = (time - firework.burstMs).toFloat() / shape.lifeMs
    val center = Offset(firework.x * size.width, firework.y * size.height)
    val reach = firework.radius * side
    if (progress < FLASH) {
        val left = 1f - progress / FLASH
        val glow = colors[firework.colorIndex]
        val glowRadius = reach * 0.6f
        val glowBrush = Brush.radialGradient(listOf(glow.copy(alpha = 0.55f * left), glow.copy(alpha = 0f)), center, glowRadius)
        drawCircle(glowBrush, glowRadius, center)
        drawCircle(flash.copy(alpha = 0.95f * left), side * 0.02f * (1f + progress * 5f), center)
    }
    // Sparks keep full brightness for a while, then fade; a willow hangs on longer.
    val holdUntil = if (shape == FireworkShape.WILLOW) 0.55f else 0.45f
    val fade = if (progress < holdUntil) 1f else 1f - (progress - holdUntil) / (1f - holdUntil)
    val segments = if (shape.trail > 0.12f) 3 else 2
    firework.sparks.forEachIndexed { index, spark ->
        val color = colors[if (spark.second) firework.secondColorIndex else firework.colorIndex]
        val head = sparkAt(center, spark, reach, side, shape, progress)
        val glitter = shape.twinkles && progress > 0.55f && (time / 70 + index) % 3 == 0L
        val alpha = fade * if (glitter) 0.2f else 1f
        var from = head
        for (segment in 1..segments) {
            val to = sparkAt(center, spark, reach, side, shape, (progress - shape.trail * segment / segments).coerceAtLeast(0f))
            drawLine(color.copy(alpha = alpha * 0.5f * (1f - (segment - 1f) / segments)), from, to, strokeWidth = dot * 0.7f)
            from = to
        }
        drawCircle(color.copy(alpha = alpha), dot * (1f - 0.45f * progress), head)
    }
}

/** Where [spark] is at [progress] of its burst: thrown out fast, slowed by the air, pulled down by gravity. */
private fun sparkAt(
    center: Offset,
    spark: FireworkSpark,
    reach: Float,
    side: Float,
    shape: FireworkShape,
    progress: Float,
): Offset {
    val out = 1f - (1f - progress) * (1f - progress) * (1f - progress)
    val distance = reach * spark.speed * out
    val drop = side * shape.gravity * progress * progress
    return Offset(center.x + cos(spark.angle) * distance, center.y + sin(spark.angle) * distance + drop)
}

private const val ROCKET_STREAK_SEGMENTS = 4
private const val ROCKET_STREAK_STEP = 0.03f
private const val ROCKET_TRAIL_DOTS = 12
private const val ROCKET_TRAIL_STEP = 0.03f
private const val FLASH = 0.12f
