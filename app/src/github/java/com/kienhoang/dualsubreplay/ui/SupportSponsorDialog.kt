package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * The monthly tiers on github.com/sponsors/hoangkien1703 (ids read from the public Sponsors page,
 * 2026-12-20). If a tier is retired on GitHub its id changes: update it here or the link only opens
 * the Sponsors page.
 */
internal enum class SponsorTier(
    val amountUsd: Int,
    val tierId: Long,
    @StringRes val nameRes: Int,
    @StringRes val perkRes: Int,
) {
    SUPPORTER(3, 696682L, R.string.sponsor_tier_supporter, R.string.sponsor_tier_supporter_perk),
    LEARNER(5, 696683L, R.string.sponsor_tier_learner, R.string.sponsor_tier_learner_perk),
    CHAMPION(10, 696684L, R.string.sponsor_tier_champion, R.string.sponsor_tier_champion_perk),
}

internal val SPONSOR_TIERS_USD = SponsorTier.entries.map { it.amountUsd }

/** The tier that starts selected when the box opens. */
internal val DEFAULT_SPONSOR_TIER = SponsorTier.LEARNER

// Heartbloom Burst plays once at normal speed (1.5 s, owner pick 2026-12-20, was 4.3 s slow-mo),
// then rests on the calm sculpted heart crest with zero idle looping.
private const val HEARTBLOOM_ANIM_SECONDS = 1.50f
private const val HEARTBLOOM_SPEED = 1f
private const val HEARTBLOOM_DURATION_MS = (HEARTBLOOM_ANIM_SECONDS / HEARTBLOOM_SPEED * 1000f).toInt()
private const val HEARTBLOOM_DELAY_SEC = 0.14f
private const val HEARTBLOOM_STAGE_HEIGHT_DP = 116
private const val HEARTBLOOM_PARTICLE_COUNT = 16

private val HEART_ROSE_LIGHT = Color(0xFFFF7AA2)
private val HEART_ROSE_MID = Color(0xFFFF477E)
private val HEART_ROSE_DEEP = Color(0xFFC9184A)
private val HEART_BURST_ROSE = Color(0xFFFF5E8A)
private val HEART_BURST_GOLD = Color(0xFFFFD166)
private val HEART_BURST_PINK = Color(0xFFFF8FAB)
private val HEART_RIM_COLOR = Color(0x8CFFDCE8)

private enum class BurstParticleKind { HEART, STAR, DOT }

private data class BurstParticle(
    val angle: Float,
    val speedDp: Float,
    val kind: BurstParticleKind,
    val sizeDp: Float,
    val colorSlot: Int,
    val spinRad: Float,
    val delaySec: Float,
    val lifeSec: Float,
)

private data class HeartTransform(
    val scaleX: Float,
    val scaleY: Float,
    val alpha: Float,
)

private val HEARTBLOOM_PARTICLES: List<BurstParticle> =
    buildList(HEARTBLOOM_PARTICLE_COUNT) {
        var seed = 42L

        fun nextFloat(): Float {
            seed = (seed * 16807L) % 2147483647L
            return (seed - 1L).toFloat() / 2147483646f
        }
        for (i in 0 until HEARTBLOOM_PARTICLE_COUNT) {
            val angle = (i.toFloat() / HEARTBLOOM_PARTICLE_COUNT) * (2f * PI.toFloat()) + (nextFloat() - 0.5f) * 0.25f
            val speedDp = 52f + nextFloat() * 44f
            val kind =
                when (i % 3) {
                    0 -> BurstParticleKind.HEART
                    1 -> BurstParticleKind.STAR
                    else -> BurstParticleKind.DOT
                }
            val sizeDp =
                when (kind) {
                    BurstParticleKind.HEART -> 7f + nextFloat() * 5f
                    BurstParticleKind.STAR -> 6f + nextFloat() * 5f
                    BurstParticleKind.DOT -> 3f + nextFloat() * 3f
                }
            add(
                BurstParticle(
                    angle = angle,
                    speedDp = speedDp,
                    kind = kind,
                    sizeDp = sizeDp,
                    colorSlot = i % 4,
                    spinRad = (nextFloat() - 0.5f) * 4.5f,
                    delaySec = 0.16f + nextFloat() * 0.08f,
                    lifeSec = 0.72f + nextFloat() * 0.35f,
                ),
            )
        }
    }

/**
 * Builds the GitHub Sponsors link, reusing [sponsorUrl]: with a [tier], GitHub's own checkout link for
 * that tier (the same link as the tier's Select button on the Sponsors page); without one, the page itself.
 */
internal fun sponsorTierUrl(tier: SponsorTier? = null): String? {
    val base = sponsorUrl ?: return null
    return if (tier == null) base else "$base/sponsorships?tier_id=${tier.tierId}"
}

/** The Sponsors page with its One-time tab open, for people who would rather give once. */
internal fun sponsorOneTimeUrl(): String? = sponsorUrl?.let { "$it?frequency=one-time" }

/**
 * GitHub-only dialog shown when the user taps the Sponsors heart in the side menu.
 * Never opens automatically; respects system "Remove animations" via [systemAnimationsOff].
 * A tier chip only selects; the main button opens GitHub for the selected tier.
 */
@Composable
internal fun SupportSponsorDialog(
    onDismiss: () -> Unit,
    onOpenSponsor: (String) -> Unit,
) {
    val context = LocalContext.current
    val animateHearts = remember(context) { !systemAnimationsOff(context) }
    var selectedName by rememberSaveable { mutableStateOf(DEFAULT_SPONSOR_TIER.name) }
    val selected = SponsorTier.entries.firstOrNull { it.name == selectedName } ?: DEFAULT_SPONSOR_TIER
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("support_sponsor_dialog"),
        // No X: "Maybe later", Back and a tap outside already close it, and the title keeps one line.
        title = { Text(stringResource(R.string.sponsor_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                HeartbloomCrest(
                    animate = animateHearts,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.sponsor_dialog_message),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(16.dp))
                SponsorTierPicker(selected = selected, onSelect = { selectedName = it.name })
                TextButton(
                    onClick = { sponsorOneTimeUrl()?.let(onOpenSponsor) },
                    modifier = Modifier.offset(x = (-12).dp).testTag("sponsor_dialog_one_time"),
                ) {
                    Text(stringResource(R.string.sponsor_dialog_one_time))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("sponsor_dialog_later"),
            ) {
                Text(stringResource(R.string.sponsor_dialog_later))
            }
        },
        confirmButton = {
            Button(
                onClick = { sponsorTierUrl(selected)?.let(onOpenSponsor) },
                modifier = Modifier.testTag("sponsor_dialog_open"),
            ) {
                Text(stringResource(R.string.sponsor_dialog_open_tier, selected.amountUsd))
            }
        },
    )
}

/** Three tier chips in one row; a tap only selects. The selected tier's name and perk show underneath. */
@Composable
private fun SponsorTierPicker(
    selected: SponsorTier,
    onSelect: (SponsorTier) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SponsorTier.entries.forEach { tier ->
                val monthly = stringResource(R.string.sponsor_tier_monthly, tier.amountUsd)
                FilterChip(
                    selected = tier == selected,
                    onClick = { onSelect(tier) },
                    label = {
                        Text(
                            text = stringResource(R.string.sponsor_tier_amount, tier.amountUsd),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    },
                    modifier =
                        Modifier
                            .weight(1f)
                            .semantics { contentDescription = monthly }
                            .testTag("sponsor_tier_${tier.amountUsd}"),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text =
                stringResource(
                    R.string.sponsor_tier_perk_line,
                    stringResource(selected.nameRes),
                    stringResource(selected.perkRes),
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("sponsor_tier_perk"),
        )
    }
}

@Composable
private fun HeartbloomCrest(
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val elapsedSec = remember(animate) { Animatable(if (animate) 0f else HEARTBLOOM_ANIM_SECONDS) }
    LaunchedEffect(animate) {
        if (animate) {
            elapsedSec.animateTo(
                targetValue = HEARTBLOOM_ANIM_SECONDS,
                animationSpec = tween(durationMillis = HEARTBLOOM_DURATION_MS, easing = LinearEasing),
            )
        }
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val heroPath = remember { Path() }
    val particlePath = remember { Path() }

    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HEARTBLOOM_STAGE_HEIGHT_DP.dp)
                .clearAndSetSemantics {},
    ) {
        val center = Offset(size.width / 2f, size.height * 0.52f)
        val local = if (animate) (elapsedSec.value - HEARTBLOOM_DELAY_SEC).coerceAtLeast(0f) else 2f

        if (animate) {
            drawHeartbloomRings(center = center, local = local, secondaryRingColor = primaryColor)
            drawHeartbloomParticles(
                center = center,
                local = local,
                primaryColor = primaryColor,
                reusablePath = particlePath,
            )
        }

        val transform = if (animate) heartbloomTransform(local) else HeartTransform(1f, 1f, 1f)
        if (transform.alpha > 0.001f) {
            drawSculptedHeart(
                center = center,
                transform = transform,
                primaryColor = primaryColor,
                isDark = isDark,
                reusablePath = heroPath,
            )
        }
    }
}

private fun heartbloomTransform(local: Float): HeartTransform =
    when {
        local < 0.08f -> {
            val p = (local / 0.08f).coerceIn(0f, 1f)
            HeartTransform(scaleX = 0.2f + 0.65f * p, scaleY = 0.2f + 0.45f * p, alpha = p)
        }
        local < 0.46f -> {
            val p = ((local - 0.08f) / 0.38f).coerceIn(0f, 1f)
            val wave = (sin(p * PI * 2.5) * exp(-p * 4.5)).toFloat()
            val overshoot = easeOutBack((p * 1.4f).coerceIn(0f, 1f))
            val base = 0.85f + 0.15f * overshoot
            HeartTransform(
                scaleX = (1f + 0.26f * wave) * base,
                scaleY = (1f - 0.22f * wave) * base,
                alpha = 1f,
            )
        }
        else -> HeartTransform(scaleX = 1f, scaleY = 1f, alpha = 1f)
    }

private fun DrawScope.drawHeartbloomRings(
    center: Offset,
    local: Float,
    secondaryRingColor: Color,
) {
    if (local <= 0.12f || local >= 0.95f) return
    val offsets = floatArrayOf(0f, 0.10f)
    val maxGrowthDp = floatArrayOf(44f, 34f)
    val colors = arrayOf(HEART_BURST_ROSE, secondaryRingColor)
    for (idx in offsets.indices) {
        val rp = ((local - 0.12f - offsets[idx]) / 0.68f).coerceIn(0f, 1f)
        if (rp > 0f && rp < 1f) {
            val radius = (18f + easeOutCubic(rp) * maxGrowthDp[idx]).dp.toPx()
            drawCircle(
                color = colors[idx].copy(alpha = (1f - rp) * 0.55f),
                radius = radius,
                center = center,
                style = Stroke(width = ((1f - rp) * 2.4f + 0.5f).dp.toPx()),
            )
        }
    }
}

private fun DrawScope.drawHeartbloomParticles(
    center: Offset,
    local: Float,
    primaryColor: Color,
    reusablePath: Path,
) {
    HEARTBLOOM_PARTICLES.forEach { particle ->
        val pp = (local - particle.delaySec) / particle.lifeSec
        if (pp <= 0f || pp >= 1f) return@forEach
        val distPx = easeOutCubic(pp) * particle.speedDp.dp.toPx()
        val px = center.x + cos(particle.angle) * distPx
        val py = center.y + sin(particle.angle) * distPx + pp * pp * 16.dp.toPx()
        val alpha =
            if (pp < 0.15f) {
                pp / 0.15f
            } else {
                (1f - (pp - 0.15f) / 0.85f).coerceIn(0f, 1f).pow(1.4f)
            }
        val scale = 0.6f + 0.5f * sin(pp * PI).toFloat()
        val color = particleColor(particle.colorSlot, primaryColor).copy(alpha = alpha)
        val sizePx = particle.sizeDp.dp.toPx()

        withTransform({
            translate(left = px, top = py)
            rotate(degrees = particle.spinRad * pp * (180f / PI.toFloat()), pivot = Offset.Zero)
            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        }) {
            when (particle.kind) {
                BurstParticleKind.HEART -> {
                    buildHeartPath(reusablePath, cx = 0f, cy = 0f, size = sizePx * 1.4f)
                    drawPath(path = reusablePath, color = color)
                }
                BurstParticleKind.STAR -> {
                    buildFourStarPath(reusablePath, cx = 0f, cy = 0f, radius = sizePx * 0.8f)
                    drawPath(path = reusablePath, color = color)
                }
                BurstParticleKind.DOT -> {
                    drawCircle(color = color, radius = sizePx * 0.6f, center = Offset.Zero)
                }
            }
        }
    }
}

private fun DrawScope.drawSculptedHeart(
    center: Offset,
    transform: HeartTransform,
    primaryColor: Color,
    isDark: Boolean,
    reusablePath: Path,
) {
    val heartSizePx = 46.dp.toPx()
    val glowRadiusPx = 44.dp.toPx()
    val cyOffsetPx = 2.dp.toPx()

    withTransform({
        translate(left = center.x, top = center.y)
        scale(scaleX = transform.scaleX, scaleY = transform.scaleY, pivot = Offset.Zero)
    }) {
        val glowBrush =
            Brush.radialGradient(
                colorStops =
                    arrayOf(
                        0.0f to HEART_BURST_ROSE.copy(alpha = (if (isDark) 0.38f else 0.22f) * transform.alpha),
                        0.6f to primaryColor.copy(alpha = (if (isDark) 0.14f else 0.08f) * transform.alpha),
                        1.0f to Color.Transparent,
                    ),
                center = Offset.Zero,
                radius = glowRadiusPx,
            )
        drawCircle(brush = glowBrush, radius = glowRadiusPx, center = Offset.Zero)

        buildHeartPath(reusablePath, cx = 0f, cy = cyOffsetPx, size = heartSizePx)
        val fillBrush =
            Brush.linearGradient(
                colorStops =
                    arrayOf(
                        0.0f to HEART_ROSE_LIGHT,
                        0.55f to HEART_ROSE_MID,
                        1.0f to HEART_ROSE_DEEP,
                    ),
                start = Offset(-22.dp.toPx(), -26.dp.toPx()),
                end = Offset(24.dp.toPx(), 26.dp.toPx()),
            )
        drawPath(path = reusablePath, brush = fillBrush, alpha = transform.alpha)

        clipPath(reusablePath) {
            val ovalCenter = Offset(-10.dp.toPx(), -10.dp.toPx())
            val ovalSize = Size(18.dp.toPx(), 10.dp.toPx())
            withTransform({
                rotate(degrees = -31.5f, pivot = ovalCenter)
            }) {
                drawOval(
                    color = Color.White.copy(alpha = 0.30f * transform.alpha),
                    topLeft = Offset(ovalCenter.x - ovalSize.width / 2f, ovalCenter.y - ovalSize.height / 2f),
                    size = ovalSize,
                )
            }
        }

        drawPath(
            path = reusablePath,
            color = HEART_RIM_COLOR.copy(alpha = HEART_RIM_COLOR.alpha * transform.alpha),
            style = Stroke(width = 1.2.dp.toPx()),
        )
    }
}

private fun particleColor(
    slot: Int,
    primaryColor: Color,
): Color =
    when (slot) {
        0 -> HEART_BURST_ROSE
        1 -> primaryColor
        2 -> HEART_BURST_GOLD
        else -> HEART_BURST_PINK
    }

private fun buildHeartPath(
    path: Path,
    cx: Float,
    cy: Float,
    size: Float,
) {
    path.reset()
    path.moveTo(cx, cy + size * 0.36f)
    path.cubicTo(
        cx - size * 0.55f,
        cy - size * 0.02f,
        cx - size * 0.56f,
        cy - size * 0.58f,
        cx,
        cy - size * 0.24f,
    )
    path.cubicTo(
        cx + size * 0.56f,
        cy - size * 0.58f,
        cx + size * 0.55f,
        cy - size * 0.02f,
        cx,
        cy + size * 0.36f,
    )
    path.close()
}

private fun buildFourStarPath(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
) {
    path.reset()
    for (i in 0 until 8) {
        val angle = i * (PI.toFloat() / 4f)
        val r = if (i % 2 == 0) radius else radius * 0.26f
        val x = cx + cos(angle) * r
        val y = cy + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun easeOutBack(t: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val shifted = t.coerceIn(0f, 1f) - 1f
    return 1f + c3 * shifted * shifted * shifted + c1 * shifted * shifted
}

/**
 * Shows a single soft thank-you snackbar when the user returns to the app after opening GitHub Sponsors.
 * Clears [pending] immediately so rotation or later app switches never repeat it.
 */
@Composable
internal fun SponsorReturnThankYouHost(
    pending: Boolean,
    onConsumed: () -> Unit,
) {
    val snackbars = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val thankYouText = stringResource(R.string.sponsor_return_thank_you)
    val isPending by rememberUpdatedState(pending)
    val consume by rememberUpdatedState(onConsumed)
    val message by rememberUpdatedState(thankYouText)
    DisposableEffect(lifecycleOwner) {
        // Skip the immediate ON_RESUME replay when attaching to an already-resumed lifecycle.
        var ready = lifecycleOwner.lifecycle.currentState != Lifecycle.State.RESUMED
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (!ready) {
                        ready = true
                    } else if (isPending) {
                        consume()
                        scope.launch { snackbars.showSnackbar(message) }
                    }
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (snackbars.currentSnackbarData != null) {
        Box(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            SnackbarHost(snackbars)
        }
    }
}
