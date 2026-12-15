package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ReviewRating
import com.kienhoang.dualsubreplay.ui.theme.Button

/*
 * Practice's review session (spec docs/specs/2026-12-07-motion-and-practice-polish.md): a thin progress bar
 * with "3 / 12", answer buttons in the colors learners know from Anki, each card sliding in, and a finish
 * screen with the session's numbers instead of a paragraph.
 */

/** Where the session is: the bar fills smoothly as each answer lands. */
@Composable
internal fun PracticeProgress(
    answered: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val fraction by animateFloatAsState(
        practiceProgressFraction(answered, total),
        tween(PRACTICE_PROGRESS_MILLIS),
        label = "practice_progress",
    )
    Row(modifier.testTag("practice_progress"), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.weight(1f).height(6.dp),
            drawStopIndicator = {},
        )
        Text(
            stringResource(R.string.practice_progress_count, (answered + 1).coerceAtMost(total), total),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** Share of the session already answered, for the progress bar. */
internal fun practiceProgressFraction(
    answered: Int,
    total: Int,
): Float = if (total <= 0) 0f else (answered.toFloat() / total).coerceIn(0f, 1f)

/**
 * The four answers in two rows, each with the wait it sets under its name. Again is red and Hard amber;
 * Good, the usual answer, is the one solid button.
 */
@Composable
internal fun PracticeAnswerButtons(
    enabled: Boolean,
    label: @Composable (ReviewRating) -> String,
    interval: @Composable (ReviewRating) -> String,
    onAnswer: (ReviewRating) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReviewRating.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { rating ->
                    Button(
                        enabled = enabled,
                        colors = answerColors(rating),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("review_${rating.name.lowercase()}"),
                        onClick = {
                            haptics.performHapticFeedback(answerHaptic(rating))
                            onAnswer(rating)
                        },
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label(rating), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                            Text(interval(rating), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun answerColors(rating: ReviewRating): ButtonColors {
    val colors = MaterialTheme.colorScheme
    return when (rating) {
        ReviewRating.AGAIN -> ButtonDefaults.buttonColors(colors.errorContainer, colors.onErrorContainer)
        ReviewRating.HARD -> ButtonDefaults.buttonColors(colors.tertiaryContainer, colors.onTertiaryContainer)
        ReviewRating.GOOD -> ButtonDefaults.buttonColors(colors.primary, colors.onPrimary)
        ReviewRating.EASY -> ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer)
    }
}

/** A firm tick for a word remembered, a softer one for Again. */
internal fun answerHaptic(rating: ReviewRating): HapticFeedbackType =
    if (rating == ReviewRating.AGAIN) HapticFeedbackType.Reject else HapticFeedbackType.Confirm

/** A session's answers so far, for the finish screen. */
internal data class PracticeTally(
    val total: Int = 0,
    val again: Int = 0,
) {
    val remembered: Int get() = (total - again).coerceAtLeast(0)

    fun answered(rating: ReviewRating): PracticeTally = copy(again = again + if (rating == ReviewRating.AGAIN) 1 else 0)
}

/** The end of a session: a check, how many words, and how they went; a short burst of confetti once. */
@Composable
internal fun PracticeSessionDone(
    tally: PracticeTally,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 400f)) }
    Box(modifier.fillMaxWidth()) {
        if (tally.total > 0) ConfettiBurst(count = PRACTICE_CONFETTI, seed = tally.total, modifier = Modifier.matchParentSize())
        Column(
            Modifier.fillMaxSize().padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier.size(88.dp).graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                    },
            )
            Spacer(Modifier.height(16.dp))
            Text(
                pluralStringResource(R.plurals.practice_session_reviewed, tally.total, tally.total),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("practice_complete"),
            )
            if (tally.total > 0) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SessionNumber(tally.remembered, stringResource(R.string.practice_session_remembered))
                    SessionNumber(tally.again, stringResource(R.string.practice_rating_again))
                }
            }
            Spacer(Modifier.height(28.dp))
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().testTag("practice_done")) { Text(backLabel) }
        }
    }
}

@Composable
private fun SessionNumber(
    value: Int,
    label: String,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value.toString(), style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Slides the card in from the side when [card] changes (the next word) and fades it in when only [side]
 * changes (the meaning shown). Drawn in the layer, so the card's text does not recompose per frame.
 */
@Composable
internal fun Modifier.practiceCardEnter(
    card: Any?,
    side: Any?,
    enabled: Boolean,
): Modifier {
    if (!enabled) return this
    val shownCard = remember { arrayOfNulls<Any>(1) }
    val slides = remember(card, side) { (shownCard[0] != card).also { shownCard[0] = card } }
    val enter = remember(card, side) { Animatable(0f) }
    LaunchedEffect(card, side) { enter.animateTo(1f, tween(PRACTICE_CARD_MILLIS, easing = LinearOutSlowInEasing)) }
    return graphicsLayer {
        alpha = enter.value
        translationX = if (slides) (1f - enter.value) * PRACTICE_CARD_SHIFT_DP.dp.toPx() else 0f
    }
}

private const val PRACTICE_PROGRESS_MILLIS = 300
private const val PRACTICE_CARD_MILLIS = 220
private const val PRACTICE_CARD_SHIFT_DP = 32
private const val PRACTICE_CONFETTI = 36
