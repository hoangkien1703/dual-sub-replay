package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.launch

internal val SPONSOR_TIERS_USD = listOf(3, 5, 10)

private const val HEART_ANIMATION_MS = 1000
private const val HEART_HEADER_HEIGHT_DP = 44

private data class FloatingHeart(
    val startXFraction: Float,
    val driftDp: Float,
    val riseDp: Float,
    val sizeDp: Float,
    val delayFraction: Float,
)

private val FLOATING_HEARTS =
    listOf(
        FloatingHeart(startXFraction = -0.32f, driftDp = -8f, riseDp = 26f, sizeDp = 16f, delayFraction = 0.00f),
        FloatingHeart(startXFraction = -0.14f, driftDp = 6f, riseDp = 32f, sizeDp = 20f, delayFraction = 0.08f),
        FloatingHeart(startXFraction = 0.00f, driftDp = -4f, riseDp = 34f, sizeDp = 22f, delayFraction = 0.04f),
        FloatingHeart(startXFraction = 0.16f, driftDp = 8f, riseDp = 30f, sizeDp = 18f, delayFraction = 0.12f),
        FloatingHeart(startXFraction = 0.32f, driftDp = -6f, riseDp = 24f, sizeDp = 15f, delayFraction = 0.16f),
    )

/** Builds the GitHub Sponsors URL for an optional monthly [amountUsd], reusing [sponsorUrl]. */
internal fun sponsorTierUrl(amountUsd: Int? = null): String? {
    val base = sponsorUrl ?: return null
    return if (amountUsd == null) base else "$base?frequency=recurring&amount=$amountUsd"
}

/**
 * GitHub-only dialog shown when the user taps the Sponsors heart in the side menu.
 * Never opens automatically; respects system "Remove animations" via [systemAnimationsOff].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SupportSponsorDialog(
    onDismiss: () -> Unit,
    onOpenSponsor: (String) -> Unit,
) {
    val context = LocalContext.current
    val animateHearts = remember(context) { !systemAnimationsOff(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("support_sponsor_dialog"),
        title = { DialogTitle(stringResource(R.string.sponsor_dialog_title), onClose = onDismiss) },
        text = {
            Box {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.sponsor_dialog_message),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SPONSOR_TIERS_USD.forEach { amount ->
                            FilterChip(
                                selected = false,
                                onClick = { sponsorTierUrl(amount)?.let(onOpenSponsor) },
                                label = { Text(stringResource(R.string.sponsor_tier_monthly, amount)) },
                                modifier = Modifier.testTag("sponsor_tier_$amount"),
                            )
                        }
                    }
                }
                if (animateHearts) {
                    FloatingHeartsOverlay(Modifier.align(Alignment.TopCenter))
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
                onClick = { sponsorTierUrl()?.let(onOpenSponsor) },
                modifier = Modifier.testTag("sponsor_dialog_open"),
            ) {
                Text(stringResource(R.string.navigation_sponsor))
            }
        },
    )
}

@Composable
private fun FloatingHeartsOverlay(modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = HEART_ANIMATION_MS, easing = FastOutSlowInEasing),
        )
    }
    val density = LocalDensity.current
    val tint = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HEART_HEADER_HEIGHT_DP.dp)
                .clearAndSetSemantics {},
        contentAlignment = Alignment.BottomCenter,
    ) {
        FLOATING_HEARTS.forEach { heart ->
            Icon(
                painter = painterResource(R.drawable.ic_sponsor),
                contentDescription = null,
                tint = tint,
                modifier =
                    Modifier
                        .size(heart.sizeDp.dp)
                        .graphicsLayer {
                            val local =
                                ((progress.value - heart.delayFraction) / (1f - heart.delayFraction))
                                    .coerceIn(0f, 1f)
                            val fadeIn = (local / 0.25f).coerceIn(0f, 1f)
                            val fadeOut = ((1f - local) / 0.35f).coerceIn(0f, 1f)
                            alpha = fadeIn * fadeOut
                            translationX =
                                with(density) { (heart.startXFraction * 180f + heart.driftDp * local).dp.toPx() }
                            translationY = with(density) { -(heart.riseDp * local).dp.toPx() }
                            val scale = 0.75f + 0.25f * fadeIn
                            scaleX = scale
                            scaleY = scale
                        },
            )
        }
    }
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
