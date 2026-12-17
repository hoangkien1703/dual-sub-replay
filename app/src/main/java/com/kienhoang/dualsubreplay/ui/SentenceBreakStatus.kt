package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.BreakFailure
import com.kienhoang.dualsubreplay.data.BreakProgress
import com.kienhoang.dualsubreplay.data.BreakStage
import com.kienhoang.dualsubreplay.ui.theme.TextButton

@Composable
internal fun SentenceBreakStatus(
    progress: BreakProgress?,
    onRetry: () -> Unit,
    enabled: Boolean = true,
) {
    if (!enabled || progress == null) return
    val message =
        when (progress.stage) {
            BreakStage.MANUAL -> R.string.break_manual
            BreakStage.LANGUAGE -> R.string.break_lang
            BreakStage.SHORT -> R.string.break_short
            BreakStage.PUNCTUATED -> R.string.break_already
            BreakStage.NO_MODEL -> R.string.break_model
            BreakStage.STOPPED -> R.string.break_stopped
            else -> null
        }
    val running = progress.stage == BreakStage.RUNNING || progress.stage == BreakStage.RELOADING
    val style = MaterialTheme.typography.bodySmall
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("break_progress")) {
        if (message != null) Text(stringResource(message), style = style)
        if (progress.total > 0) {
            val ready = progress.cached + progress.accepted
            val summary = stringResource(R.string.break_ready, ready, progress.total)
            val cache = stringResource(R.string.break_cache, progress.cached)
            Text("$summary · $cache", style = style)
            if (running && progress.part > 0) Text(stringResource(R.string.break_work, progress.part), style = style)
            if (progress.failure != null) {
                Text(
                    stringResource(R.string.break_failed, progress.failed, stringResource(progress.failure.label())),
                    style = style,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (running) {
            if (progress.total > 0) {
                LinearProgressIndicator(
                    progress = { (progress.cached + progress.accepted + progress.failed).toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        } else if (progress.total > 0 || progress.stage == BreakStage.NO_MODEL) {
            RetryBreaks(onRetry)
        }
    }
}

@Composable
private fun RetryBreaks(onRetry: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val label = stringResource(R.string.break_retry)
    TextButton(onClick = { confirm = true }, modifier = Modifier.testTag("break_retry")) { Text(label) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(label) },
            text = { Text(stringResource(R.string.break_confirm)) },
            confirmButton = {
                TextButton(modifier = Modifier.testTag("break_confirm_retry"), onClick = {
                    confirm = false
                    onRetry()
                }) { Text(label) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.ai_action_cancel)) }
            },
        )
    }
}

private fun BreakFailure.label() =
    when (this) {
        BreakFailure.NO_REPLY -> R.string.break_no_reply
        BreakFailure.MALFORMED -> R.string.break_json
        BreakFailure.WORD_MISMATCH -> R.string.break_words
        BreakFailure.NO_STOP -> R.string.break_stop
        BreakFailure.TIMEOUT -> R.string.break_timeout
        BreakFailure.SERVICE -> R.string.break_service
        BreakFailure.CACHE -> R.string.break_disk
    }
