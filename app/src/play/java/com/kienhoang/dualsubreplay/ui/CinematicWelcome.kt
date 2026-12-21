package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The first tap opens the merge disclosure. Only its explicit confirmation starts Credential Manager. */
@Composable
internal fun CinematicWelcome(
    working: Boolean,
    connected: Boolean,
    error: Int?,
    onConfirm: suspend () -> Boolean,
    onFinish: () -> Unit,
) {
    var consent by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val reviewing = consent || connected
    val enabled = !working && !leaving
    val motion = !systemAnimationsOff(LocalContext.current)
    val reveal = remember { Animatable(if (motion && !AppOpenMotion.finished) 0f else 1f) }
    val exit = remember { Animatable(0f) }
    val posterScroll = rememberScrollState()
    val consentScroll = rememberScrollState()
    val scroll = if (reviewing) consentScroll else posterScroll
    val finish = rememberUpdatedState(onFinish)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        snapshotFlow { AppOpenMotion.finished }.first { it }
        if (reveal.value < 1f) reveal.animateTo(1f, tween(360))
    }
    LaunchedEffect(leaving) {
        if (leaving) {
            if (motion) exit.animateTo(1f, tween(390))
            finish.value()
        }
    }
    BackHandler(enabled = reviewing && !leaving) {
        if (enabled) {
            if (connected) leaving = true else consent = false
        }
    }

    Surface(Modifier.fillMaxSize().testTag("cinematic_welcome"), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val height = maxHeight
            val poster = (height * .49f).coerceIn(216.dp, 440.dp)
            val center by animateDpAsState(
                if (reviewing) (height * .18f).coerceIn(72.dp, 144.dp) else poster * .56f,
                tween(if (motion) 340 else 0),
                label = "welcome_logo_center",
            )
            val diameter by animateDpAsState(if (reviewing) 76.dp else 96.dp, tween(if (motion) 340 else 0), label = "welcome_logo_size")
            val fade = Modifier.graphicsLayer { alpha = 1f - exit.value }
            WelcomePoster(
                Modifier.fillMaxWidth().height(minOf(poster * 1.36f, maxWidth * 1.25f)).graphicsLayer {
                    alpha = 1f - exit.value
                    translationY = -scroll.value.toFloat()
                },
            )
            AnimatedContent(
                targetState = reviewing,
                contentAlignment = Alignment.TopCenter,
                transitionSpec = {
                    val duration = if (motion) 300 else 0
                    (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 12 }) togetherWith
                        fadeOut(tween(duration / 2))
                },
                label = "welcome_consent",
            ) { showConsent ->
                Column(
                    Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .then(fade)
                        .verticalScroll(if (showConsent) consentScroll else posterScroll, enabled = !leaving)
                        .heightIn(min = height),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (showConsent) {
                        Spacer(Modifier.height((height * .34f).coerceIn(146.dp, 254.dp)))
                        Spacer(Modifier.weight(1f))
                        ConsentPanel(
                            working = working,
                            connected = connected,
                            error = error,
                            enabled = enabled && reviewing,
                            onConfirm = { scope.launch { if (onConfirm()) leaving = true } },
                            onClose = { consent = false },
                            onContinue = { leaving = true },
                        )
                    } else {
                        Viewfinder(Modifier.fillMaxWidth().height(poster), reveal)
                        WelcomeActions(enabled && !reviewing, onGoogle = { consent = true }, onGuest = { leaving = true })
                    }
                }
            }
            // Match LanguageSetupScreen's 32 dp inset and 64 dp tile, including after scrolling.
            BrandLogoTile(
                Modifier.size(96.dp).graphicsLayer {
                    val progress = exit.value
                    val start = center.toPx() - scroll.value
                    translationY = start + (64.dp.toPx() - start) * progress - size.height / 2f
                    scaleX = (diameter.value + (64f - diameter.value) * progress) / 96f
                    scaleY = scaleX
                    alpha = reveal.value
                },
            )
        }
    }
}

@Composable
private fun WelcomePoster(modifier: Modifier) {
    val surface = MaterialTheme.colorScheme.background
    Box(modifier) {
        Image(
            painterResource(R.drawable.welcome_star_whale),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to surface.copy(alpha = .15f),
                    .48f to Color.Transparent,
                    .76f to surface.copy(alpha = .93f),
                    1f to surface,
                ),
            ),
        )
    }
}

@Composable
private fun Viewfinder(
    modifier: Modifier,
    reveal: Animatable<Float, *>,
) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val white = Color.White.copy(alpha = reveal.value * .82f)
        val sizeY = size.height * .56f
        for (x in listOf(-1, 1)) {
            for (y in listOf(-1, 1)) {
                val start = Offset(center.x + x * 82.dp.toPx(), sizeY + y * 70.dp.toPx())
                drawLine(white, start, start - Offset(x * 18.dp.toPx(), 0f), 1.5.dp.toPx())
                drawLine(white, start, start - Offset(0f, y * 18.dp.toPx()), 1.5.dp.toPx())
            }
        }
        // A short film cue, without a fake timestamp or a draggable thumb.
        val from = Offset(size.width * .12f, size.height - 22.dp.toPx())
        val track = Offset(size.width * .76f, 0f)
        drawLine(white.copy(alpha = .36f), from, from + track, 2.dp.toPx())
        drawLine(accent, from, from + track * (.34f * reveal.value), 2.dp.toPx())
    }
}

@Composable
private fun ColumnScope.WelcomeActions(
    enabled: Boolean,
    onGoogle: () -> Unit,
    onGuest: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(R.string.cloud_product),
        modifier = Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.cloud_tagline),
        modifier = Modifier.widthIn(max = 254.dp).padding(horizontal = 24.dp, vertical = 12.dp),
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.weight(1f))
    Row(
        Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(R.drawable.ic_welcome_sync),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(colors.primary),
        )
        Text(stringResource(R.string.cloud_benefit), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
    Button(
        onClick = onGoogle,
        enabled = enabled,
        shape = CircleShape,
        modifier =
            Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .tvStartFocus()
                .tvButtonFocusRing()
                .testTag("welcome_google"),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
        border = BorderStroke(1.dp, colors.outline),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Image(painterResource(R.drawable.continue_google_g), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.cloud_continue_google), fontWeight = FontWeight.Medium, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
    TextButton(
        onClick = onGuest,
        enabled = enabled,
        modifier =
            Modifier
                .padding(top = 6.dp, bottom = 18.dp)
                .heightIn(min = 48.dp)
                .tvButtonFocusRing()
                .testTag("welcome_guest"),
    ) {
        Text(stringResource(R.string.cloud_guest), color = colors.onSurfaceVariant)
    }
}

@Composable
private fun ConsentPanel(
    working: Boolean,
    connected: Boolean,
    error: Int?,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    onContinue: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (connected || working) {
                Text(stringResource(R.string.cloud_account), style = MaterialTheme.typography.titleLarge)
            } else {
                DialogTitle(stringResource(R.string.cloud_account), onClose)
            }
            Text(stringResource(R.string.cloud_consent), style = MaterialTheme.typography.bodyMedium)
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = onConfirm,
                enabled = enabled,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .tvStartFocus()
                        .tvButtonFocusRing()
                        .testTag("welcome_confirm"),
            ) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    stringResource(
                        when {
                            connected -> R.string.cloud_sync
                            working -> R.string.cloud_signing_in
                            else -> R.string.cloud_google
                        },
                    ),
                )
            }
            TextButton(
                onClick = onContinue,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().tvButtonFocusRing().testTag("welcome_continue"),
            ) {
                Text(stringResource(if (connected) R.string.onboarding_language_continue else R.string.cloud_guest))
            }
        }
    }
}
