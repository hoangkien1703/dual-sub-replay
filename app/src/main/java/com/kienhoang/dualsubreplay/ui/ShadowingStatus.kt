package com.kienhoang.dualsubreplay.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kienhoang.dualsubreplay.R

internal val LocalShadowing = staticCompositionLocalOf<ShadowingVoice?> { null }

/** Shadowing works in the subtitle panel's transcript; live subtitles have no line ends to wait at. */
internal fun DualSubUiState.shadowingInPanel(): Boolean = studyPlayMode == StudyPlayMode.SHADOWING && !liveFallback

/**
 * The microphone is allowed, checked again each time the app comes back (the permission dialog and
 * the system's app settings both leave and resume it).
 */
@Composable
internal fun rememberMicrophoneAllowed(voice: ShadowingVoice): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    return remember(voice, lifecycleState) { voice.permitted() }
}

/**
 * Asks for the microphone; when Android no longer shows its dialog (refused twice), opens the app's
 * system settings, where it can be allowed.
 */
@Composable
internal fun rememberMicrophoneRequest(onResult: (Boolean) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val activity = context.findActivity()
            if (!granted && activity != null && !activity.shouldShowRequestPermissionRationale(SHADOWING_PERMISSION)) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            onResult(granted)
        }
    return { launcher.launch(SHADOWING_PERMISSION) }
}

/**
 * The row under the transcript while Shadowing listens or plays the learner's voice back, or when
 * the microphone is not allowed. Nothing shows between turns.
 */
@Composable
internal fun ShadowingStatusBar(
    voice: ShadowingVoice,
    modifier: Modifier = Modifier,
) {
    ShadowingStatusContent(
        phase = voice.phase,
        allowed = rememberMicrophoneAllowed(voice),
        onAllow = rememberMicrophoneRequest(),
        onDone = voice::finishListening,
        modifier = modifier,
    )
}

/** [ShadowingStatusBar]'s look, for a [phase] and whether the microphone is [allowed]. */
@Composable
internal fun ShadowingStatusContent(
    phase: ShadowingPhase,
    allowed: Boolean,
    onAllow: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (allowed && phase == ShadowingPhase.IDLE) return
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("shadowing_status"),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when {
            !allowed ->
                ShadowingStatusRow(Icons.Default.MicOff, stringResource(R.string.shadowing_microphone_needed)) {
                    TextButton(onClick = onAllow, modifier = Modifier.testTag("shadowing_allow")) {
                        Text(stringResource(R.string.shadowing_allow))
                    }
                }
            phase == ShadowingPhase.LISTENING ->
                ShadowingStatusRow(Icons.Default.Mic, stringResource(R.string.shadowing_your_turn), MaterialTheme.colorScheme.primary) {
                    TextButton(onClick = onDone, modifier = Modifier.testTag("shadowing_done")) {
                        Text(stringResource(R.string.shadowing_done))
                    }
                }
            else -> ShadowingStatusRow(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.shadowing_your_voice))
        }
    }
}

@Composable
private fun ShadowingStatusRow(
    icon: ImageVector,
    text: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    action: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("shadowing_status_text"))
        action()
    }
}
