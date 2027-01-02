package com.kienhoang.dualsubreplay.ui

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.TextButton

internal val LocalShadowing = staticCompositionLocalOf<ShadowingTurn?> { null }

/** Shadowing works in the subtitle panel's transcript; live subtitles have no line ends to wait at. */
internal fun DualSubUiState.shadowingInPanel(): Boolean = studyPlayMode == StudyPlayMode.SHADOWING && !liveFallback

/** The row under the transcript while Shadowing waits for the learner to say the line. */
@Composable
internal fun ShadowingStatusBar(
    turn: ShadowingTurn,
    modifier: Modifier = Modifier,
) {
    ShadowingStatusContent(waiting = turn.waiting, onDone = turn::finish, modifier = modifier, onPractice = turn::openPractice)
    if (turn.practice) SpeakingDialog(turn.target, turn::finish, turn::cancel)
}

/** [ShadowingStatusBar]'s look: nothing between turns. */
@Composable
internal fun ShadowingStatusContent(
    waiting: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onPractice: () -> Unit,
) {
    if (!waiting) return
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("shadowing_status"),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ShadowingStatusRow(Icons.Default.RecordVoiceOver, stringResource(R.string.shadowing_your_turn), MaterialTheme.colorScheme.primary) {
            VoiceButton(R.string.voice_practice, onPractice)
            TextButton(onClick = onDone, modifier = Modifier.testTag("shadowing_done")) {
                Text(stringResource(R.string.shadowing_done))
            }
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
