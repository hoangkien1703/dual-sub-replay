package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R

/** The goal choices on the guide's last page; 45 and 60 minutes stay in Progress's goal dialog. */
internal val FIRST_RUN_GOAL_CHOICES = listOf(5, 10, 15, 20, 30)

/** How many minutes fill the clock ring all the way round. */
private const val CLOCK_MINUTES = 60f
private const val FULL_TURN_DEGREES = 360f
private const val TWELVE_O_CLOCK_DEGREES = -90f
private const val RING_STROKE_FRACTION = 0.07f

/**
 * The guide's last page: a clock ring that fills to the chosen minutes (15 min is a quarter turn), and
 * one row of choices.
 */
@Composable
internal fun DailyGoalPage(
    minutes: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // A TV screen is short: the ring shrinks to the space left, so the buttons stay on screen.
        GoalClock(
            minutes = minutes,
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .sizeIn(maxWidth = 200.dp, maxHeight = 200.dp)
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .testTag("daily_goal_clock"),
        )
        Spacer(Modifier.height(28.dp))
        Text(
            stringResource(R.string.onboarding_goal_setup_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.onboarding_goal_setup_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FIRST_RUN_GOAL_CHOICES.forEach { choice ->
                GoalChoice(
                    minutes = choice,
                    selected = choice == minutes,
                    onClick = { onSelect(choice) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GoalClock(
    minutes: Int,
    modifier: Modifier = Modifier,
) {
    val sweep by animateFloatAsState(
        targetValue = (minutes / CLOCK_MINUTES).coerceIn(0f, 1f) * FULL_TURN_DEGREES,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "goal_clock",
    )
    val track = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val label = dailyGoalLabel(minutes)
    Box(modifier.clearAndSetSemantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * RING_STROKE_FRACTION
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(track, 0f, FULL_TURN_DEGREES, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
            drawArc(
                accent,
                TWELVE_O_CLOCK_DEGREES,
                sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                minutes.toString(),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                stringResource(R.string.onboarding_goal_per_day),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GoalChoice(
    minutes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, label = "goal_choice_fill")
    val textColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "goal_choice_text",
    )
    val label = dailyGoalLabel(minutes)
    Box(
        modifier =
            modifier
                .height(48.dp)
                .tvFocusRing(shape)
                .clip(shape)
                .background(fill)
                .border(1.dp, if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant, shape)
                .semantics { contentDescription = label }
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .testTag("daily_goal_$minutes"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            minutes.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
