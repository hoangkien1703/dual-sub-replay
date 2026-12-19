package com.kienhoang.dualsubreplay.ui

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.LocalTranscriptSource
import com.kienhoang.dualsubreplay.data.LocalVideo
import com.kienhoang.dualsubreplay.data.LocalVideoStore
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.data.resumePosition
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay

/** How often the playing line follows the video. */
private const val PLAYER_TICK_MS = 200L

/** How often the stopping point is saved while the video plays. */
private const val SAVE_POSITION_EVERY_MS = 5_000L

/** A line stays on the video this long after its end, so short gaps don't blink. */
private const val LINE_HOLD_MS = 400L

/** The playing local video, its subtitle tools and its lines. */
@Composable
internal fun ColumnScope.ExploreVideo(
    state: DualSubUiState,
    actions: ExploreActions,
    store: LocalVideoStore,
    video: LocalVideo,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onPosition: (positionMs: Long, durationMs: Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val learner = state.sourcePreference.takeIf { it != AUTO_LIVE_LANGUAGE && TranslationLanguages.isSupported(it) }
    val session =
        remember(video.id) {
            ExploreSession(context, video, store, actions, scope, learner, state.targetLanguage)
        }
    LaunchedEffect(session) { session.load() }
    var player by remember { mutableStateOf<VideoView?>(null) }
    var positionMs by remember(video.id) { mutableLongStateOf(resumePosition(video)) }
    val segments = remember(session.transcript, session.translations) { session.segments() }
    val active = activeLine(segments, shiftedPositionMs(positionMs, session.subtitleOffsetMs))
    LocalVideoPlayer(
        video = video,
        line = segments.getOrNull(active),
        fullscreen = fullscreen,
        modifier = if (fullscreen) Modifier.weight(1f) else Modifier.aspectRatio(VIDEO_ASPECT),
        onPlayer = { player = it },
        onTick = { position, duration ->
            positionMs = position
            session.positionMs = position
            if (duration > 0) session.durationMs = duration
        },
        onSave = onPosition,
        onToggleFullscreen = onToggleFullscreen,
    )
    if (!fullscreen) {
        ExploreTools(session)
        ExploreLines(
            state = state,
            session = session,
            segments = segments,
            active = active,
            onSeek = { time ->
                val targetMs = (time - session.subtitleOffsetMs).coerceAtLeast(0L)
                player?.seekTo(targetMs.toInt())
                player?.start()
            },
            onWord = { tap ->
                val source = session.spoken ?: return@ExploreLines
                player?.pause()
                actions.selectWord(learningSelection(tap, TranslationLanguages.normalize(source), session.target, videoId = null))
            },
        )
    }
}

private const val VIDEO_ASPECT = 16f / 9f

/** The line playing at [positionMs], or -1. */
internal fun activeLine(
    segments: List<SubtitleSegment>,
    positionMs: Long,
): Int =
    segments.indexOfLast { it.startMs <= positionMs }.takeIf { index ->
        index >= 0 && positionMs <= segments[index].endMs + LINE_HOLD_MS
    } ?: -1

@Composable
private fun LocalVideoPlayer(
    video: LocalVideo,
    line: SubtitleSegment?,
    fullscreen: Boolean,
    modifier: Modifier,
    onPlayer: (VideoView) -> Unit,
    onTick: (positionMs: Long, durationMs: Long) -> Unit,
    onSave: (positionMs: Long, durationMs: Long) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val context = LocalContext.current
    var failed by remember(video.id) { mutableStateOf(false) }
    var prepared by remember(video.id) { mutableStateOf(false) }
    var controlsShowing by remember(video.id) { mutableStateOf(false) }
    val save by rememberUpdatedState(onSave)
    val controller = remember(video.id) { MediaController(context) }
    val view =
        remember(video.id) {
            VideoView(context).apply {
                setMediaController(controller)
                setOnErrorListener { _, _, _ ->
                    failed = true
                    true
                }
                setOnPreparedListener {
                    resumePosition(video).takeIf { it > 0 }?.let { seekTo(it.toInt()) }
                    prepared = true
                    start()
                }
                setVideoURI(Uri.parse(video.uri))
            }
        }
    val saveNow = {
        if (prepared) save(view.currentPosition.toLong(), view.duration.toLong())
    }
    LifecycleResumeEffect(view) {
        onPauseOrDispose {
            saveNow()
            view.pause()
        }
    }
    DisposableEffect(view) {
        onPlayer(view)
        onDispose {
            saveNow()
            view.stopPlayback()
        }
    }
    LaunchedEffect(view, prepared) {
        if (!prepared) return@LaunchedEffect
        var lastSaved = 0L
        while (true) {
            val position = view.currentPosition.toLong()
            onTick(position, view.duration.toLong())
            controlsShowing = controller.isShowing
            if (view.isPlaying && kotlin.math.abs(position - lastSaved) >= SAVE_POSITION_EVERY_MS) {
                lastSaved = position
                saveNow()
            }
            delay(PLAYER_TICK_MS)
        }
    }
    Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.scrim), contentAlignment = Alignment.Center) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (failed) {
            Text(
                stringResource(R.string.explore_error),
                Modifier.padding(24.dp).testTag("explore_error"),
                // The video area is black in both themes, so the message is always white.
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
        if (line != null) {
            // The play controls cover the bottom of the video while they show, so the line moves up above them.
            val lift = if (controlsShowing) CONTROLS_HEIGHT else 0.dp
            VideoLine(line = line, compact = !fullscreen, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = lift))
        }
        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).testTag("explore_fullscreen"),
        ) {
            Icon(
                Icons.Default.Fullscreen,
                stringResource(R.string.explore_fullscreen),
                tint = if (fullscreen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
    }
}

/** About the height of the framework's play controls, which show over the bottom of the video. */
private val CONTROLS_HEIGHT = 96.dp

/** The playing line and its translation over the bottom of the video; [compact] on the small video, so it covers less. */
@Composable
private fun VideoLine(
    line: SubtitleSegment,
    compact: Boolean,
    modifier: Modifier,
) {
    val lines = if (compact) 2 else 3
    Column(
        modifier
            .padding(8.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            line.originalText,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
        line.translatedText?.let {
            Text(
                it,
                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Add a subtitle file, AI subtitles, timing sync, and the two languages. */
@Composable
private fun ExploreTools(session: ExploreSession) {
    val context = LocalContext.current
    val transcript = session.transcript
    var askRemove by remember { mutableStateOf(false) }
    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) session.useSubtitleFile(uri, displayName(context, uri))
        }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val progress = session.aiProgress
            if (progress != null) {
                Text(
                    stringResource(R.string.ai_subtitles_progress, clockTime(progress.doneMs), clockTime(progress.totalMs)),
                    Modifier.align(Alignment.CenterVertically).testTag("explore_ai_progress"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = session::stopAi) { Text(stringResource(R.string.whole_transcript_export_cancel)) }
            } else {
                OutlinedButton(
                    onClick = { pickFile.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream", "*/*")) },
                    modifier = Modifier.testTag("explore_add_subtitles"),
                ) { Text(stringResource(R.string.explore_add_subtitles)) }
                val unfinishedAi = transcript?.source == LocalTranscriptSource.AI && !transcript.complete
                if (transcript == null || unfinishedAi) {
                    Button(onClick = session::makeWithAi, modifier = Modifier.testTag("explore_make_ai")) {
                        Text(stringResource(if (unfinishedAi) R.string.explore_ai_continue else R.string.ai_subtitles_make))
                    }
                }
                if (transcript != null) {
                    TextButton(onClick = { askRemove = true }, modifier = Modifier.testTag("explore_remove_subtitles")) {
                        Text(stringResource(R.string.explore_remove_subtitles))
                    }
                }
            }
        }
        if (askRemove && transcript != null) {
            RemoveSubtitlesDialog(
                ai = transcript.source == LocalTranscriptSource.AI,
                onRemove = {
                    askRemove = false
                    session.removeSubtitles()
                },
                onKeep = { askRemove = false },
            )
        }
        if (transcript != null && session.aiProgress == null) {
            SubtitleSyncRow(
                offsetMs = session.subtitleOffsetMs,
                onShift = session::shiftSubtitleOffset,
                onReset = session::resetSubtitleOffset,
                testTagPrefix = "explore_sync",
            )
        }
        if (transcript == null && session.aiProgress == null) {
            Text(stringResource(R.string.explore_ai_note), style = MaterialTheme.typography.bodySmall)
        }
        session.problem?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        ExploreLanguages(session)
    }
}

@Composable
private fun ExploreLanguages(session: ExploreSession) {
    val locale = currentInterfaceLocale()
    var picking by remember { mutableStateOf<String?>(null) }
    FlowRow {
        val spoken = session.spoken
        TextButton(onClick = { picking = SPOKEN }, modifier = Modifier.testTag("explore_spoken")) {
            Text(
                if (spoken == null) {
                    stringResource(R.string.explore_spoken_unknown)
                } else {
                    stringResource(R.string.explore_spoken, languageDisplayName(spoken, locale))
                },
            )
        }
        TextButton(onClick = { picking = TARGET }, modifier = Modifier.testTag("explore_target")) {
            Text(stringResource(R.string.ai_action_target_language, languageDisplayName(session.target, locale)))
        }
    }
    val which = picking ?: return
    var query by remember(which) { mutableStateOf("") }
    val title =
        if (which == SPOKEN) {
            stringResource(R.string.explore_spoken_unknown)
        } else {
            stringResource(R.string.ai_action_target_language, languageDisplayName(session.target, locale))
        }
    val choices = remember(which) { TranslationLanguages.choices().map { LanguageChoice(it.code, it.name) } }
    LanguagePickerDialog(
        title = title,
        choices = choices,
        selectedCode = (if (which == SPOKEN) session.spoken else session.target).orEmpty(),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onChoice = { choice ->
            if (which == SPOKEN) session.chooseSpoken(choice.code) else session.chooseTarget(choice.code)
            picking = null
        },
        onDismiss = { picking = null },
        testTagPrefix = "explore_$which",
    )
}

/** Asked before a video's subtitles go, since AI subtitles take a while to make again. */
@Composable
private fun RemoveSubtitlesDialog(
    ai: Boolean,
    onRemove: () -> Unit,
    onKeep: () -> Unit,
) {
    val note = if (ai) R.string.explore_remove_subtitles_ai else null
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.explore_remove_subtitles_ask)) },
        text = note?.let { body -> { Text(stringResource(body)) } },
        confirmButton = {
            TextButton(onClick = onRemove, modifier = Modifier.testTag("explore_remove_subtitles_yes")) {
                Text(stringResource(R.string.my_transcript_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeep, modifier = Modifier.testTag("explore_remove_subtitles_keep")) {
                Text(stringResource(R.string.ai_action_cancel))
            }
        },
    )
}

private const val SPOKEN = "spoken"
private const val TARGET = "target"

/** The video's lines; the playing one stays in view, and a tap plays from a line. */
@Composable
private fun ColumnScope.ExploreLines(
    state: DualSubUiState,
    session: ExploreSession,
    segments: List<SubtitleSegment>,
    active: Int,
    onSeek: (Long) -> Unit,
    onWord: (WordTap) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(active) {
        if (active >= 0 && !list.isScrollInProgress) list.animateScrollToItem((active - 1).coerceAtLeast(0))
    }
    if (segments.isEmpty()) {
        Text(
            stringResource(R.string.explore_no_subtitles),
            Modifier.padding(16.dp).testTag("explore_no_subtitles"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val source = session.spoken?.let(TranslationLanguages::normalize)
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth().testTag("explore_lines"),
        state = list,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    ) {
        itemsIndexed(segments, key = { index, _ -> index }) { index, segment ->
            CompactSubtitleCard(
                segment = segment,
                active = index == active,
                fontScale = state.fontScale,
                onReplay = { onSeek(segment.startMs) },
                wordLearningEnabled = state.wordLearningEnabled && source != null,
                wordLearningTarget = state.wordLearningTarget,
                tapToLearnEnabled = state.tapToLearnEnabled && source != null,
                resolvedSourceLanguage = source,
                targetLanguage = session.target,
                onWordClick = onWord,
                translationPosition = state.translationPosition,
            )
        }
    }
}
