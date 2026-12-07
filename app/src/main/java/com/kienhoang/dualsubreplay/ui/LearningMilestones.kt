package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.MilestoneTier
import com.kienhoang.dualsubreplay.data.PROJECT_SITE_URL
import com.kienhoang.dualsubreplay.data.milestoneTier
import com.kienhoang.dualsubreplay.data.nextMilestone
import com.kienhoang.dualsubreplay.data.reachedMilestones
import com.kienhoang.dualsubreplay.ui.theme.brandBackground
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.sin
import kotlin.random.Random

/** How long the confetti falls through the card. */
internal const val CONFETTI_MS = 2_800

private val MilestoneTier.icon: ImageVector
    get() =
        when (this) {
            MilestoneTier.GOOD -> Icons.Default.Celebration
            MilestoneTier.GREAT -> Icons.Default.EmojiEvents
            MilestoneTier.AMAZING -> Icons.Default.MilitaryTech
            MilestoneTier.LEGENDARY -> Icons.Default.Diamond
        }

private val MilestoneTier.titleRes: Int
    get() =
        when (this) {
            MilestoneTier.GOOD -> R.string.milestone_title_good
            MilestoneTier.GREAT -> R.string.milestone_title_great
            MilestoneTier.AMAZING -> R.string.milestone_title_amazing
            MilestoneTier.LEGENDARY -> R.string.milestone_title_legendary
        }

private val MilestoneTier.messageRes: Int
    get() =
        when (this) {
            MilestoneTier.GOOD -> R.string.milestone_message_good
            MilestoneTier.GREAT -> R.string.milestone_message_great
            MilestoneTier.AMAZING -> R.string.milestone_message_amazing
            MilestoneTier.LEGENDARY -> R.string.milestone_message_legendary
        }

internal fun milestoneHoursText(
    hours: Int,
    locale: Locale,
): String = NumberFormat.getIntegerInstance(locale).format(hours)

/** The Android share sheet with "I just reached N hours …" and the website link. */
internal fun shareMilestone(
    context: Context,
    hours: Int,
) {
    val locale = context.resources.configuration.locales[0]
    val text = context.getString(R.string.milestone_share_text, milestoneHoursText(hours, locale), PROJECT_SITE_URL)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.star_prompt_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        // Nothing on this phone can share text; the card closes anyway.
    }
}

/**
 * A watched-hours milestone (owner request 2026-11-29): the words, the icon and the confetti grow more
 * excited from 10 hours to 10,000. Share tells a friend; Keep learning closes it.
 */
@Composable
internal fun MilestoneCard(
    hours: Int,
    learningSince: String?,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tier = milestoneTier(hours)
    val locale = LocalConfiguration.current.locales[0]
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.fillMaxWidth().testTag("milestone_card")) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 8.dp,
        ) {
            // Behind the words, so the confetti never covers what the card says.
            Box {
                ConfettiBurst(count = tier.confetti, seed = hours, modifier = Modifier.matchParentSize())
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(52.dp).brandBackground(brandColors(), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                tier.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(tier.titleRes, milestoneHoursText(hours, locale)),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("milestone_title"),
                            )
                            if (learningSince != null) {
                                Text(
                                    stringResource(R.string.star_prompt_since, learningSince),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(tier.messageRes), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(onClick = onShare, modifier = Modifier.weight(1f).testTag("milestone_share")) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.milestone_share), textAlign = TextAlign.Center)
                        }
                        TextButton(onClick = onClose, modifier = Modifier.testTag("milestone_close")) {
                            Text(stringResource(R.string.milestone_close), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The Progress screen's milestones (owner request 2026-11-29): a badge for each one reached, in its tier's
 * icon and the logo's colours, then the next one greyed out as the goal.
 */
@Composable
internal fun MilestoneBadges(
    totalMs: Long,
    modifier: Modifier = Modifier,
) {
    val reached = reachedMilestones(totalMs)
    val next = nextMilestone(totalMs)
    Column(modifier.testTag("progress_milestones"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.progress_milestones), style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            reached.forEach { hours -> MilestoneBadge(hours, reached = true) }
            next?.let { MilestoneBadge(it, reached = false) }
        }
    }
}

@Composable
private fun MilestoneBadge(
    hours: Int,
    reached: Boolean,
) {
    val label = immersionDurationText(hours * 3_600_000L)
    val description =
        stringResource(if (reached) R.string.progress_milestone_reached else R.string.progress_milestone_next, label)
    Column(
        Modifier.width(64.dp).semantics(mergeDescendants = true) { contentDescription = description }.testTag("milestone_badge_$hours"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val circle =
            if (reached) {
                Modifier.size(48.dp).brandBackground(brandColors(), CircleShape)
            } else {
                Modifier.size(48.dp).border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            }
        Box(circle, contentAlignment = Alignment.Center) {
            Icon(
                milestoneTier(hours).icon,
                contentDescription = null,
                tint = if (reached) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (reached) FontWeight.SemiBold else FontWeight.Normal,
            color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private class ConfettiPiece(
    val x: Float,
    val delay: Float,
    val fall: Float,
    val drift: Float,
    val spin: Float,
    val sizeDp: Float,
    val color: Color,
    val long: Boolean,
)

/** Confetti in the app's accent colours, falling once through the card; it draws nothing once it ends. */
@Composable
internal fun ConfettiBurst(
    count: Int,
    seed: Int,
    modifier: Modifier,
) {
    val pieces =
        remember(count, seed) {
            val colors = AppThemeAccentOption.entries.map { Color(it.argb) }
            val random = Random(seed)
            List(count) {
                ConfettiPiece(
                    x = random.nextFloat(),
                    delay = random.nextFloat() * 0.35f,
                    fall = 0.8f + random.nextFloat() * 0.5f,
                    drift = (random.nextFloat() - 0.5f) * 0.25f,
                    spin = random.nextFloat() * 900f - 450f,
                    sizeDp = 4f + random.nextFloat() * 4f,
                    color = colors[random.nextInt(colors.size)],
                    long = random.nextBoolean(),
                )
            }
        }
    val progress = remember(seed) { Animatable(0f) }
    LaunchedEffect(seed) { progress.animateTo(1f, tween(CONFETTI_MS, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    Canvas(modifier) {
        val t = progress.value
        pieces.forEach { piece ->
            val local = ((t - piece.delay) / (1f - piece.delay)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) return@forEach
            val width = piece.sizeDp.dp.toPx()
            val height = if (piece.long) width * 1.8f else width
            val x = (piece.x + piece.drift * local) * size.width + sin(local * 9f + piece.x * 6f) * 8.dp.toPx()
            val y = -height + local * piece.fall * (size.height + height * 2)
            val alpha = if (local > 0.75f) (1f - local) / 0.25f else 1f
            rotate(piece.spin * local, Offset(x, y)) {
                drawRect(piece.color.copy(alpha = alpha), topLeft = Offset(x - width / 2, y - height / 2), size = Size(width, height))
            }
        }
    }
}
