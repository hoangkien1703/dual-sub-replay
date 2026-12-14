package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.scriptLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// Start live captions (owner picks 2026-12-14, docs/specs/2026-12-14-live-captions-on-this-phone.md): one
// button. Gemini writes them with a Gemini key, the phone's own speech recognition without one, unless
// Settings → Live captions says otherwise. For the phone, a box asks which language is spoken and
// downloads Google's speech model for it once. GitHub build only.

/** Where the phone's speech recognition stands for the language picked in the box. */
private sealed interface DeviceSpeechPhase {
    data object Checking : DeviceSpeechPhase

    data object Ready : DeviceSpeechPhase

    data object NeedsDownload : DeviceSpeechPhase

    data class Downloading(
        val doneBytes: Long,
        val totalBytes: Long,
    ) : DeviceSpeechPhase

    data object DownloadFailed : DeviceSpeechPhase

    data object Unavailable : DeviceSpeechPhase
}

private fun phaseFor(status: Int): DeviceSpeechPhase =
    when (status) {
        FeatureStatus.AVAILABLE -> DeviceSpeechPhase.Ready
        FeatureStatus.DOWNLOADABLE -> DeviceSpeechPhase.NeedsDownload
        FeatureStatus.DOWNLOADING -> DeviceSpeechPhase.Downloading(0L, 0L)
        else -> DeviceSpeechPhase.Unavailable
    }

/** Who writes live captions now, from Settings → Live captions and whether the assistant has a Gemini key. */
@Composable
internal fun rememberLiveCaptionsEngine(assistant: StateFlow<AiAssistantUiState>?): LiveCaptionsEngine? {
    val choice by rememberStoredSetting(LIVE_CAPTIONS_ENGINE_PREFERENCE) {
        storedLiveCaptionsEngine(it.getString(LIVE_CAPTIONS_ENGINE_PREFERENCE, null))
    }
    val aiState = assistant?.collectAsState()?.value
    // The remote switch live_captions_on_device can turn the phone's recognition off without a release.
    val switchedOff =
        RemoteSwitchState.switches
            .collectAsState()
            .value.liveCaptionsDeviceOff
    return resolveLiveCaptionsEngine(choice, aiState?.let(::geminiReady) == true, deviceSpeechBuilt() && !switchedOff)
}

/**
 * Answers a Start live captions tap ([LiveAudioCaptionBridge.ask]): Gemini starts at once; this phone
 * starts at once only when the Original language names a language it already has, else the box asks.
 */
@Composable
internal fun LiveCaptionsSetupHost(
    assistant: StateFlow<AiAssistantUiState>?,
    start: (videoId: String, engine: LiveCaptionsEngine, deviceLocale: String?) -> Unit,
) {
    val ask by LiveAudioCaptionBridge.ask.collectAsState()
    val engine = rememberLiveCaptionsEngine(assistant)
    val current = ask ?: return
    if (engine == LiveCaptionsEngine.DEVICE) {
        val geminiKey = assistant?.collectAsState()?.value?.let(::geminiReady) == true
        DeviceSpeechSetup(current, geminiKey, start)
        return
    }
    LaunchedEffect(current) {
        LiveAudioCaptionBridge.clearAsk()
        // Without a key (and no recognition on this phone) Gemini's run stops at once with "add a key".
        start(current.videoId, LiveCaptionsEngine.GEMINI, null)
    }
}

@Composable
private fun DeviceSpeechSetup(
    ask: LiveCaptionsAsk,
    geminiKey: Boolean,
    start: (videoId: String, engine: LiveCaptionsEngine, deviceLocale: String?) -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val pinned = deviceSpeechLanguage(ask.language)
    var language by remember(ask) {
        mutableStateOf(
            suggestedDeviceSpeechLanguage(
                picked = ask.language,
                lastPicked = preferences.getString(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE, null),
                titleScript = ask.title?.let(::scriptLanguage),
            ),
        )
    }
    var phase by remember(ask) { mutableStateOf<DeviceSpeechPhase>(DeviceSpeechPhase.Checking) }
    var showBox by remember(ask) { mutableStateOf(pinned == null) }
    val scope = rememberCoroutineScope()
    var download by remember(ask) { mutableStateOf<Job?>(null) }
    val close = {
        download?.cancel()
        LiveAudioCaptionBridge.clearAsk()
    }
    val begin = {
        preferences.edit().putString(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE, language.code).apply()
        LiveAudioCaptionBridge.clearAsk()
        start(ask.videoId, LiveCaptionsEngine.DEVICE, language.tag)
    }
    LaunchedEffect(ask, language) {
        phase = DeviceSpeechPhase.Checking
        phase = phaseFor(deviceSpeechStatus(language.tag))
        // The Original language names a language the phone already hears: no box at all.
        if (!showBox && phase == DeviceSpeechPhase.Ready) begin() else showBox = true
    }
    if (!showBox) return
    val languageName = languageDisplayName(language.code, context.interfaceLocale())
    AlertDialog(
        onDismissRequest = close,
        modifier = Modifier.testTag("live_device_setup"),
        title = { DialogTitle(stringResource(R.string.live_device_title), onClose = close) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.live_device_language), style = MaterialTheme.typography.labelLarge)
                DeviceSpeechLanguageMenu(language, enabled = phase !is DeviceSpeechPhase.Downloading) { language = it }
                DeviceSpeechPhaseText(phase, languageName)
                if (phase == DeviceSpeechPhase.Unavailable && geminiKey) {
                    TextButton(
                        onClick = {
                            LiveAudioCaptionBridge.clearAsk()
                            start(ask.videoId, LiveCaptionsEngine.GEMINI, null)
                        },
                        modifier = Modifier.testTag("live_device_use_gemini"),
                    ) { Text(stringResource(R.string.live_device_use_gemini)) }
                }
            }
        },
        confirmButton = {
            val needsDownload = phase == DeviceSpeechPhase.NeedsDownload || phase == DeviceSpeechPhase.DownloadFailed
            Button(
                onClick = {
                    if (!needsDownload) {
                        begin()
                    } else {
                        download =
                            scope.launch {
                                phase = DeviceSpeechPhase.Downloading(0L, 0L)
                                phase =
                                    downloadSpeechModel(language.tag) { done, total -> phase = DeviceSpeechPhase.Downloading(done, total) }
                                if (phase == DeviceSpeechPhase.Ready) begin()
                            }
                    }
                },
                enabled = phase == DeviceSpeechPhase.Ready || needsDownload,
                modifier = Modifier.testTag("live_device_start"),
            ) {
                Text(stringResource(if (needsDownload) R.string.live_device_download_start else R.string.live_device_start))
            }
        },
    )
}

/** Downloads [tag]'s model, reporting bytes; [DeviceSpeechPhase.Ready] when done, else why not. */
private suspend fun downloadSpeechModel(
    tag: String,
    progress: (done: Long, total: Long) -> Unit,
): DeviceSpeechPhase {
    var total = 0L
    var result: DeviceSpeechPhase = DeviceSpeechPhase.DownloadFailed
    try {
        deviceSpeechRecognizer(tag).use { recognizer ->
            deviceSpeechDownload(recognizer).collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        total = status.bytesToDownload
                        progress(0L, total)
                    }
                    is DownloadStatus.DownloadProgress -> progress(status.totalBytesDownloaded, total)
                    is DownloadStatus.DownloadCompleted -> result = DeviceSpeechPhase.Ready
                    is DownloadStatus.DownloadFailed -> result = DeviceSpeechPhase.DownloadFailed
                }
            }
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        deviceSpeechFailed("download", error)
        result = DeviceSpeechPhase.DownloadFailed
    } catch (error: LinkageError) {
        deviceSpeechFailed("download", error)
        result = DeviceSpeechPhase.DownloadFailed
    }
    return result
}

@Composable
private fun DeviceSpeechPhaseText(
    phase: DeviceSpeechPhase,
    languageName: String,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (phase) {
        DeviceSpeechPhase.Checking ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.live_device_checking), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        DeviceSpeechPhase.Ready ->
            Text(
                stringResource(R.string.live_device_note),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        DeviceSpeechPhase.NeedsDownload ->
            Text(
                stringResource(R.string.live_device_download_note, languageName),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        is DeviceSpeechPhase.Downloading -> {
            if (phase.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { (phase.doneBytes.toFloat() / phase.totalBytes).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.live_device_downloading_size, megabytes(phase.doneBytes), megabytes(phase.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.live_device_downloading), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        DeviceSpeechPhase.DownloadFailed ->
            Text(
                stringResource(R.string.live_device_problem_download),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        DeviceSpeechPhase.Unavailable ->
            Text(
                stringResource(R.string.live_device_unavailable, languageName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("live_device_unavailable"),
            )
    }
}

/** Whole megabytes, at least 1 once anything came. */
private fun megabytes(bytes: Long): Long = if (bytes <= 0L) 0L else maxOf(1L, bytes / 1_000_000L)

/** The language the phone should hear, in one row; tapping it lists the languages it can hear. */
@Composable
private fun DeviceSpeechLanguageMenu(
    selected: DeviceSpeechLanguage,
    enabled: Boolean = true,
    onSelect: (DeviceSpeechLanguage) -> Unit,
) {
    val locale = LocalContext.current.interfaceLocale()
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("live_device_language"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(languageDisplayName(selected.code, locale), modifier = Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            DEVICE_SPEECH_LANGUAGES.forEach { option ->
                DropdownMenuItem(
                    text = { Text(languageDisplayName(option.code, locale)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                    trailingIcon = {
                        if (option ==
                            selected
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.testTag("live_device_language_${option.code}"),
                )
            }
        }
    }
}

/**
 * Settings → Live captions (owner ask 2026-12-14): who writes them (Automatic, On this phone, Gemini) and
 * the language the phone hears when the Original language is Auto.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveCaptionsSettingsSection() {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val choice by rememberStoredSetting(LIVE_CAPTIONS_ENGINE_PREFERENCE) {
        storedLiveCaptionsEngine(it.getString(LIVE_CAPTIONS_ENGINE_PREFERENCE, null))
    }
    val lastLanguage by rememberStoredSetting(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE) {
        deviceSpeechLanguage(it.getString(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE, null)) ?: DEVICE_SPEECH_LANGUAGES.first()
    }
    Column(Modifier.fillMaxWidth().settingAnchor(LIVE_CAPTIONS_ENGINE_PREFERENCE).padding(vertical = 6.dp)) {
        Text(stringResource(R.string.live_captions_engine_title))
        Text(
            stringResource(R.string.live_captions_engine_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiveCaptionsEngineChoice.entries.forEach { option ->
                FilterChip(
                    selected = choice == option,
                    onClick = { preferences.edit().putString(LIVE_CAPTIONS_ENGINE_PREFERENCE, option.key).apply() },
                    label = { Text(stringResource(option.labelRes)) },
                    modifier = Modifier.testTag("live_captions_engine_${option.key}"),
                )
            }
        }
        if (!deviceSpeechBuilt() && choice != LiveCaptionsEngineChoice.GEMINI) {
            SettingsHint(stringResource(R.string.live_device_needs_android_12))
        }
    }
    if (choice != LiveCaptionsEngineChoice.GEMINI && deviceSpeechBuilt()) {
        Column(Modifier.fillMaxWidth().settingAnchor(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE).padding(vertical = 6.dp)) {
            Text(stringResource(R.string.live_device_settings_language))
            Spacer(Modifier.width(4.dp))
            DeviceSpeechLanguageMenu(lastLanguage) {
                preferences.edit().putString(LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE, it.code).apply()
            }
        }
    }
}
