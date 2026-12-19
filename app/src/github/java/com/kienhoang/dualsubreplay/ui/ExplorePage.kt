package com.kienhoang.dualsubreplay.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

@Composable
internal fun ExplorePage(
    state: DualSubUiState,
    onWord: (LearningWordSelection) -> Unit,
    translate: suspend (LiveAudioSentence, String) -> String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var file by remember { mutableStateOf<Uri?>(null) }
    var streaming by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(state.targetLanguage) }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content") file = uri
        }
    val home = file == null && !streaming
    val back = {
        if (fullscreen) {
            fullscreen = false
        } else {
            file = null
            streaming = false
        }
    }
    FullScreenPage(onDismiss, backClosesPage = home, onBackStep = back) { close ->
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                if (!fullscreen) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val title =
                            when {
                                home -> R.string.explore_title
                                streaming -> R.string.explore_stream
                                else -> R.string.explore_file
                            }
                        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        CloseIconButton(if (home) close else back)
                    }
                }
                if (home) {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ExploreCard(Icons.Default.OndemandVideo, R.string.explore_file, "explore_file") {
                            pick.launch(arrayOf("video/*"))
                        }
                        ExploreCard(Icons.Default.Public, R.string.explore_stream, "explore_stream") { streaming = true }
                    }
                } else {
                    DisposableEffect(Unit) {
                        onDispose {
                            ExploreCapture.stop(context)
                            ExploreCapture.captions.stop()
                        }
                    }
                    var player by remember { mutableStateOf<VideoView?>(null) }
                    val rows = rememberTranslations(target, translate)
                    val display by ExploreCapture.display.collectAsState()
                    file?.let {
                        LocalPlayer(
                            it,
                            display,
                            Modifier.weight(if (fullscreen) 1f else 0.45f),
                            { player = it },
                        ) { fullscreen = !fullscreen }
                    }
                    if (!fullscreen) {
                        Column(Modifier.weight(if (streaming) 1f else 0.55f).verticalScroll(rememberScrollState())) {
                            if (streaming && display.isNotBlank()) Text(display, style = MaterialTheme.typography.titleLarge)
                            CaptureControls(streaming, target) { target = it }
                            ExploreHistory(state, target, rows, player, onWord)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreCard(
    icon: ImageVector,
    title: Int,
    tag: String,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.live_audio_choice), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LocalPlayer(
    uri: Uri,
    display: String,
    modifier: Modifier,
    attach: (VideoView) -> Unit,
    toggle: () -> Unit,
) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val video =
        remember(uri) {
            VideoView(context).apply {
                setMediaController(MediaController(context))
                setOnErrorListener { _, _, _ ->
                    failed = true
                    ExploreCapture.stop(context)
                    true
                }
                setOnCompletionListener { ExploreCapture.stop(context) }
                setVideoURI(uri)
                start()
            }
        }
    val request by ExploreCapture.captions.request.collectAsState()
    LaunchedEffect(request) {
        if (request != null) video.start()
    }
    LifecycleResumeEffect(video) {
        onPauseOrDispose { video.pause() }
    }
    DisposableEffect(video) {
        attach(video)
        onDispose { video.stopPlayback() }
    }
    LaunchedEffect(video) {
        while (true) {
            ExploreCapture.playing.value = video.isPlaying
            ExploreCapture.position = video.currentPosition.toLong()
            delay(120)
        }
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AndroidView(factory = { video }, modifier = Modifier.fillMaxSize())
        if (failed) Text(stringResource(R.string.explore_error))
        if (display.isNotBlank()) {
            Text(
                display,
                Modifier
                    .align(Alignment.BottomCenter)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                    .padding(8.dp),
                textAlign = TextAlign.Center,
                maxLines = 5,
            )
        }
        IconButton(onClick = toggle, modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.surface)) {
            Icon(Icons.Default.Fullscreen, stringResource(R.string.explore_fullscreen))
        }
    }
}

@Composable
private fun CaptureControls(
    streaming: Boolean,
    target: String,
    choose: (String) -> Unit,
) {
    val context = LocalContext.current
    val status by ExploreCapture.captions.status.collectAsState()
    val active = status?.phase == LiveAudioPhase.LISTENING
    if (Build.VERSION.SDK_INT < 29) {
        Text(stringResource(R.string.explore_version))
        return
    }
    var overlay by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val grant =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.let { ExploreCapture.start(context, it, !streaming, overlay) }
            }
        }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            error = !allowed
            if (allowed) grant.launch(context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
        }
    if (active) {
        Button(onClick = { ExploreCapture.stop(context) }) { Text(stringResource(R.string.whole_transcript_export_cancel)) }
        if (streaming && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            TextButton(onClick = { context.startActivity(Intent(context, FloatingCaptionsActivity::class.java)) }) {
                Text(stringResource(R.string.explore_float))
            }
        }
    } else {
        TargetChoice(target, choose)
        if (streaming) {
            Text(stringResource(R.string.explore_warning))
            val access =
                rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    overlay = Settings.canDrawOverlays(context)
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(overlay, onCheckedChange = {
                    if (it && !Settings.canDrawOverlays(context)) {
                        access.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else {
                        overlay = it
                    }
                })
                Text(stringResource(R.string.explore_overlay))
            }
        }
        Text(stringResource(R.string.live_audio_note), style = MaterialTheme.typography.bodySmall)
        Button(onClick = { permission.launch(Manifest.permission.RECORD_AUDIO) }) {
            Text(stringResource(R.string.live_audio_listen))
        }
        if (error) Text(stringResource(R.string.explore_denied))
        status?.problem?.let {
            Text(stringResource(if (it == AiSubtitleProblem.NO_KEY) R.string.live_audio_needs_key else liveAudioProblemText(it)))
        }
    }
}

@Composable
private fun TargetChoice(
    target: String,
    choose: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.ai_action_target_language, languageDisplayName(target, currentInterfaceLocale()))
    TextButton(onClick = { open = true }) { Text(title) }
    if (open) {
        var query by remember { mutableStateOf("") }
        LanguagePickerDialog(
            title,
            remember { TranslationLanguages.all.map { LanguageChoice(it.code, it.name) } },
            target,
            query,
            { query = it },
            {
                choose(it.code)
                open = false
            },
            { open = false },
            "explore_target",
        )
    }
}

@Composable
private fun rememberTranslations(
    target: String,
    translate: suspend (LiveAudioSentence, String) -> String,
): List<LiveSentenceLine> {
    val captions = ExploreCapture.captions
    val translations = remember(target) { MutableStateFlow<Map<Long, String>>(emptyMap()) }
    val listening = stringResource(R.string.live_audio_listening)
    val retrying = stringResource(R.string.live_audio_retrying)
    // Keep producing text for PiP and the service even when the host activity stops drawing frames.
    LaunchedEffect(target) {
        captions.request.collectLatest { request ->
            if (request == null) return@collectLatest
            captions.sentences.collect { batch ->
                val keep = batch.map { it.number }.toSet()
                translations.update { it.filterKeys(keep::contains) }
                for (sentence in batch.asReversed()) {
                    if (sentence.number in translations.value) continue
                    val text =
                        try {
                            translate(sentence, target)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            ""
                        }
                    translations.update { it + (sentence.number to text) }
                }
            }
        }
    }
    val rows =
        remember(target) {
            combine(captions.sentences, translations) { batch, results ->
                batch.map { LiveSentenceLine(it.number, it.text, results[it.number], it.mediaTimeMs) }
            }
        }
    LaunchedEffect(rows, listening, retrying) {
        combine(captions.status, captions.line, rows) { status, line, history ->
            when {
                status?.phase != LiveAudioPhase.LISTENING -> ""
                status.retrying -> retrying
                line == null -> listening
                else -> listOfNotNull(line.text, lineTranslation(line.text, history)).joinToString("\n")
            }
        }.collect { ExploreCapture.display.value = it }
    }
    return rows.collectAsState(emptyList()).value
}

@Composable
private fun ExploreHistory(
    state: DualSubUiState,
    target: String,
    rows: List<LiveSentenceLine>,
    player: VideoView?,
    onWord: (LearningWordSelection) -> Unit,
) {
    val batch by ExploreCapture.captions.sentences.collectAsState()
    val languages = remember(batch) { batch.associate { it.number to it.language } }
    rows.asReversed().forEach { row ->
        key(row.number) {
            val source = languages[row.number]
            LiveSentenceRow(
                state.copy(resolvedSourceLanguage = source, targetLanguage = target),
                row,
                onWordClick = { tap ->
                    if (source != null) {
                        player?.pause()
                        onWord(learningSelection(tap, source, target, videoId = null))
                    }
                },
                onSeekMs =
                    player?.let { video ->
                        { time ->
                            // Live transcripts are stamped when recognized, slightly after the speech.
                            video.seekTo((time - 2500L).coerceAtLeast(0).toInt())
                            video.start()
                        }
                    },
            )
        }
    }
}
