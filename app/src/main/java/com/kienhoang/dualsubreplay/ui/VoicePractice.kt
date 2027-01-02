package com.kienhoang.dualsubreplay.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.speakingFeedback
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun VoiceButton(
    label: Int,
    onClick: () -> Unit,
) {
    val switches by RemoteSwitchState.switches.collectAsState()
    if (!switches.voiceOff) {
        IconButton(onClick = onClick, modifier = Modifier.testTag("voice_input")) {
            Icon(painterResource(R.drawable.ic_practice_mic), stringResource(label))
        }
    }
}

@Composable
internal fun VoiceDraftButton(append: (String) -> Unit) {
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    val recognizer =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data
                    ?.getStringArrayListExtra(
                        RecognizerIntent.EXTRA_RESULTS,
                    )?.firstOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(append)
            }
        }
    VoiceButton(R.string.voice_dictate) { explain = true }
    if (!explain) return
    val close = { explain = false }
    AlertDialog(
        onDismissRequest = close,
        title = { DialogTitle(stringResource(R.string.voice_dictate), close) },
        text = { Text(stringResource(R.string.voice_service)) },
        confirmButton = {
            TextButton(onClick = {
                close()
                val intent =
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                runCatching { recognizer.launch(intent) }.onFailure {
                    Toast.makeText(context, R.string.voice_error, Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.voice_dictate)) }
        },
    )
}

private enum class VoiceStep { READY, RECORDING, PLAYING, SENDING }

@Composable
internal fun SpeakingDialog(
    target: String,
    done: () -> Unit,
    cancel: () -> Unit,
) {
    val offersFeedback =
        LocalAiAssistant.current
            ?.controller
            ?.state
            ?.collectAsState()
            ?.value
            ?.settings
            ?.enabled == true
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var step by remember { mutableStateOf(VoiceStep.READY) }
    var take by remember { mutableStateOf<ShortArray?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableIntStateOf(0) }
    val stop = remember { AtomicBoolean(false) }
    DisposableEffect(lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    stop.set(true)
                    cancel()
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            stop.set(true)
            lifecycle.removeObserver(observer)
        }
    }

    fun runStep(
        next: VoiceStep,
        work: suspend () -> Unit,
    ) {
        if (step != VoiceStep.READY) return
        step = next
        error = 0
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = if (next == VoiceStep.SENDING) R.string.voice_ai_error else R.string.voice_error
            } finally {
                step = VoiceStep.READY
            }
        }
    }

    fun start() {
        runStep(VoiceStep.RECORDING) {
            stop.set(false)
            take = null
            feedback = null
            take = context.recordTurn(stop::get)
        }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) start() else error = R.string.voice_error
        }
    val record = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    AlertDialog(
        onDismissRequest = cancel,
        title = { DialogTitle(stringResource(R.string.voice_practice), cancel) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(target)
                Text(stringResource(if (offersFeedback) R.string.voice_note else R.string.voice_local))
                when (step) {
                    VoiceStep.RECORDING -> TextButton(onClick = { stop.set(true) }) { Text(stringResource(R.string.voice_stop)) }
                    VoiceStep.PLAYING -> Text(stringResource(R.string.voice_playing))
                    VoiceStep.SENDING -> Text(stringResource(R.string.voice_wait))
                    VoiceStep.READY -> {
                        TextButton(onClick = record) { Text(stringResource(R.string.voice_record)) }
                        take?.let { samples ->
                            TextButton(
                                onClick = { runStep(VoiceStep.PLAYING) { replayTurn(samples) } },
                            ) { Text(stringResource(R.string.voice_play)) }
                            if (offersFeedback) {
                                TextButton(onClick = {
                                    runStep(VoiceStep.SENDING) {
                                        feedback = context.speakingFeedback(target, samples)
                                        if (feedback == null) error = R.string.voice_key
                                    }
                                }) { Text(stringResource(R.string.voice_send)) }
                            }
                        }
                    }
                }
                if (error != 0) Text(stringResource(error))
                feedback?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = done, enabled = step == VoiceStep.READY) { Text(stringResource(R.string.shadowing_done)) }
        },
    )
}
