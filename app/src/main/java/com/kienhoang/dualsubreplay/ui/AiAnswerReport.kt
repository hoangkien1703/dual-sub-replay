package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.formatAiReply
import com.kienhoang.dualsubreplay.data.PROBLEM_REPORT_EMAIL
import com.kienhoang.dualsubreplay.data.aiAnswerReportBody
import com.kienhoang.dualsubreplay.data.aiAnswerReportEmailUri
import com.kienhoang.dualsubreplay.data.aiAnswerReportSubject
import kotlinx.coroutines.launch

/**
 * Why the person reports an AI answer. [english] goes into the email, which is for the project;
 * the dialog shows [label] in the app's language.
 */
internal enum class AiAnswerReportReason(
    val english: String,
    @StringRes val label: Int,
) {
    OFFENSIVE("Offensive or harmful", R.string.ai_report_offensive),
    WRONG("Wrong or misleading", R.string.ai_report_wrong),
    OTHER("Something else", R.string.ai_report_other),
}

/**
 * Under an AI answer: Copy, then Report (Google Play's rules for apps that make AI content, owner pick
 * 2026-11-21, docs/specs/2026-11-21-google-play-build.md). Both are small icons so answers sit close
 * together (owner request 2026-11-28); a long press shows the name. The app has no server, so a report
 * goes by email to the project's inbox: the person picks a reason and their mail app opens with the
 * answer filled in. Nothing is sent until they send it.
 */
@Composable
internal fun AiAnswerTools(answer: String) {
    val clipboard = LocalClipboard.current
    val clipLabel = stringResource(R.string.app_name)
    val scope = rememberCoroutineScope()
    var copied by remember(answer) { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 2.dp)) {
        AiAnswerToolButton(
            icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
            label = stringResource(if (copied) R.string.practice_copied else R.string.practice_copy),
            tag = "ai_copy_answer",
        ) {
            val text = formatAiReply(answer).text
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipLabel, text))) }
            copied = true
        }
        AiAnswerToolButton(Icons.Outlined.Flag, stringResource(R.string.ai_report_answer), "ai_report_answer") { reporting = true }
    }
    if (reporting) AiReportAnswerDialog(answer, onClose = { reporting = false })
}

/** A muted 18 dp icon in a 32 dp tap area, named by [label] for screen readers and a long-press tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiAnswerToolButton(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .testTag(tag),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AiReportAnswerDialog(
    answer: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var reason by remember { mutableStateOf(AiAnswerReportReason.OFFENSIVE) }
    var noEmailApp by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { DialogTitle(stringResource(R.string.ai_report_title), onClose = onClose) },
        text = {
            Column {
                Text(stringResource(R.string.ai_report_intro), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.selectableGroup()) {
                    AiAnswerReportReason.entries.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = option == reason, role = Role.RadioButton, onClick = { reason = option })
                                .padding(vertical = 2.dp)
                                .testTag("ai_report_reason_${option.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == reason, onClick = null, modifier = Modifier.padding(end = 8.dp))
                            Text(stringResource(option.label), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (noEmailApp) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.ai_report_no_email, PROBLEM_REPORT_EMAIL),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("ai_report_no_email"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (sendAiAnswerReport(context, reason, answer)) onClose() else noEmailApp = true
                },
                modifier = Modifier.testTag("ai_report_send"),
            ) { Text(stringResource(R.string.report_problem_email)) }
        },
    )
}

/** The phone's mail app with the project's address, subject and report filled in; false when there is none. */
private fun sendAiAnswerReport(
    context: Context,
    reason: AiAnswerReportReason,
    answer: String,
): Boolean {
    val body = aiAnswerReportBody(reason.english, answer, BuildConfig.VERSION_NAME)
    val email =
        Intent(Intent.ACTION_SENDTO, aiAnswerReportEmailUri(body, BuildConfig.VERSION_NAME).toUri())
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(PROBLEM_REPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, aiAnswerReportSubject(BuildConfig.VERSION_NAME))
            .putExtra(Intent.EXTRA_TEXT, body)
    return try {
        context.startActivity(email)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
