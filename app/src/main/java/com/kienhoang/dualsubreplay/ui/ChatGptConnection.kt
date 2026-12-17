package com.kienhoang.dualsubreplay.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantController
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiErrorKind
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun AiAssistantUiState.planLabel(id: String): String =
    if (usingPlan) planState.models.firstOrNull { it.id == id }?.displayName ?: id else id

@Composable
internal fun PlanModelPicker(
    state: AiAssistantUiState,
    controller: AiAssistantController,
) {
    var open by remember { mutableStateOf(false) }
    val current = state.settings.modelFor(AiProvider.CHATGPT)
    Column {
        OutlinedButton(onClick = { open = true }, enabled = state.planState.ready) {
            Text(state.planLabel(current))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.planState.models.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model.displayName) },
                    onClick = {
                        open = false
                        controller.setModel(AiProvider.CHATGPT, model.id)
                    },
                )
            }
        }
    }
}

@Composable
internal fun ChatGptConnection(
    state: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val account = controller.plan ?: return
    val plan = state.planState
    val returnMessage = stringResource(R.string.ai_plan_return)
    var login by remember { mutableStateOf<Job?>(null) }
    Column(Modifier.fillMaxWidth().testTag("chatgpt_account"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (plan.busy) {
            CircularProgressIndicator()
            if (login?.isActive == true) {
                TextButton(onClick = { login?.cancel() }) { Text(stringResource(android.R.string.cancel)) }
            }
            return@Column
        }
        plan.error?.let { Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error) }
        if (!plan.ready) {
            Text(stringResource(R.string.ai_plan_consent), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = {
                    login =
                        scope.launch {
                            account.connect(
                                returnMessage,
                                open = { check(openInBrowser(context, it)) },
                                foreground = { lifecycle.withResumed { Unit } },
                            )
                        }
                },
                modifier = Modifier.fillMaxWidth().testTag("chatgpt_login"),
            ) {
                val label =
                    when {
                        !plan.signedIn || plan.error == AiErrorKind.PLAN_AUTH -> R.string.ai_plan_login
                        plan.error != null -> R.string.ai_retry
                        else -> R.string.ai_plan_enable
                    }
                Text(stringResource(label))
            }
        } else if (!state.keyChecked) {
            Text(stringResource(R.string.ai_error_unknown_model))
            PlanModelPicker(state, controller)
        }
        Row {
            TextButton(onClick = { openInBrowser(context, "https://chatgpt.com/settings/usage") }) {
                Text(stringResource(R.string.ai_plan_usage))
            }
            if (plan.signedIn || plan.error == AiErrorKind.KEY_UNREADABLE) {
                TextButton(onClick = {
                    controller.disconnectPlan { revoked ->
                        if (!revoked) Toast.makeText(context, R.string.ai_plan_revoke, Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.ai_plan_logout)) }
            }
        }
    }
}
