package com.kienhoang.dualsubreplay.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Stable
internal class ExploreStudy {
    var mode by mutableStateOf(StudyPlayMode.NORMAL)
    var repeats by mutableIntStateOf(2)
    var hidden by mutableStateOf(false)
    var scale by mutableFloatStateOf(1f)
    var selection by mutableStateOf<SubtitleSegment?>(null)
    var panel by mutableStateOf(true)

    /** The line the loop button repeats. */
    val loop = LineLoop()

    /** Told where a line the learner tapped starts, while a play mode or the loop runs. */
    var onLearnerSeek: ((Long) -> Unit)? = null

    fun learnerSeek(targetMs: Long) {
        onLearnerSeek?.invoke(targetMs)
    }

    /** Loops the line playing at [timeMs] (between two lines, the next one), or stops the loop. */
    fun toggleLoop(
        lines: List<SubtitleSegment>,
        timeMs: Long,
    ) {
        loop.lineId = if (loop.lineId == null) loopLineAt(lines, timeMs)?.id else null
    }
}

@Composable
internal fun StudyControls(
    study: ExploreStudy,
    lines: List<SubtitleSegment>,
    active: Int,
    onSeek: (Long) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        IconButton(enabled = active > 0, onClick = { lines.getOrNull(active - 1)?.let { onSeek(it.startMs) } }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.study_overlay_previous_line))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            TextButton(onClick = { expanded = true }) {
                Text(stringResource(if (study.mode == StudyPlayMode.NORMAL) R.string.explore_study else study.mode.titleRes), maxLines = 1)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (study.panel && active in lines.indices) {
                    TextButton(onClick = {
                        study.selection = lines[active]
                        expanded = false
                    }) { Text(stringResource(R.string.practice_phrase)) }
                }
                val modes = listOf(StudyPlayMode.NORMAL, StudyPlayMode.PAUSE_AFTER_LINE, StudyPlayMode.REPEAT_LINE, StudyPlayMode.SHADOWING)
                modes.forEach { mode ->
                    val times = if (mode == StudyPlayMode.REPEAT_LINE) listOf(2, 3) else listOf(1)
                    times.forEach { count ->
                        TextButton(onClick = {
                            study.mode = mode
                            study.repeats = count
                            expanded = false
                        }) {
                            Text(stringResource(mode.titleRes) + if (count > 1) " ×$count" else "")
                        }
                    }
                }
                TextButton(onClick = {
                    study.hidden = !study.hidden
                    expanded = false
                }) {
                    Text(stringResource(if (study.hidden) R.string.practice_translate else R.string.explore_hide))
                }
                androidx.compose.material3.Slider(value = study.scale, onValueChange = {
                    study.scale = it
                }, valueRange = .75f..1.6f, modifier = Modifier.width(210.dp).padding(horizontal = 12.dp))
            }
        }
        IconButton(enabled = active + 1 in lines.indices, onClick = { lines.getOrNull(active + 1)?.let { onSeek(it.startMs) } }) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.study_overlay_next_line))
        }
    }
}

/** The player the study tools steer: a local video or the video on a web page. */
@Stable
internal class StudyTransport(
    val pause: () -> Unit,
    val play: () -> Unit,
    val isPlaying: () -> Boolean,
)

/**
 * Use YouTube's line-boundary, loop and repeat logic. Only drive the currently visible player.
 * While [held] (a word card, the tap bar or the AI panel is open) the video is the learner's: no
 * play mode moves it, and Shadowing's turn waits until they are done.
 */
@Composable
internal fun StudyPlaybackEffect(
    study: ExploreStudy,
    lines: List<SubtitleSegment>,
    time: Long,
    paused: Boolean,
    held: Boolean,
    transport: StudyTransport,
    seek: (Long) -> Unit,
) {
    if ((study.mode == StudyPlayMode.NORMAL && study.loop.lineId == null) || lines.isEmpty()) return
    val driver = remember(study.mode, study.repeats, lines.first().originalText) { StudyPlaybackDriver() }
    val spotter = remember(driver) { SeekSpotter() }
    val scope = rememberCoroutineScope()
    val turn = remember(driver) { ShadowTurn() }
    val nowHeld by rememberUpdatedState(held)
    DisposableEffect(driver) {
        val onSeek: (Long) -> Unit = { target ->
            turn.cancel()
            driver.learnerSeek(target)
        }
        study.onLearnerSeek = onSeek
        onDispose {
            turn.cancel()
            if (study.onLearnerSeek === onSeek) study.onLearnerSeek = null
        }
    }
    LaunchedEffect(driver, time, paused, held) {
        turn.onPaused(paused)
        val session = spotter.session(time, SystemClock.elapsedRealtime(), paused)
        if (held) return@LaunchedEffect
        val settings = StudySettings(playMode = study.mode, repeatCount = study.repeats)
        val action = driver.tick(StudyTick("explore", time, session, paused, lines, settings, loopLineId = study.loop.lineId))
        driver.takeLoopMove()?.let(study.loop::follow)
        when (action) {
            StudyAction.Pause -> transport.pause()
            is StudyAction.PlayFrom -> seek(action.ms)
            is StudyAction.Shadow -> {
                transport.pause()
                turn.start(
                    scope.launch {
                        delay(action.lineMs.coerceIn(800L, 15000L))
                        snapshotFlow { nowHeld }.first { !it }
                        transport.play()
                    },
                )
            }
            else -> Unit
        }
    }
}

/** Shadowing's wait after a line. The learner's own Play ends it; a tick from before its pause took hold does not. */
private class ShadowTurn {
    private var job: Job? = null
    private var sawPause = false

    fun start(wait: Job) {
        cancel()
        job = wait
    }

    fun onPaused(paused: Boolean) {
        if (paused) {
            sawPause = true
        } else if (sawPause) {
            cancel()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        sawPause = false
    }
}

@Composable
internal fun thirdStudyLines(
    state: DualSubUiState,
    source: String?,
    target: String,
    lines: List<SubtitleSegment>,
    active: Int,
    actions: ExploreActions,
): Map<String, String> {
    val third = state.thirdLanguage ?: return emptyMap()
    if (!state.thirdLineEnabled || source == null || third == source || third == target || lines.isEmpty()) return emptyMap()
    var translated by remember(source, third) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(source, third, active.coerceAtLeast(0) / 12, lines.size) {
        val texts =
            lines
                .drop((active - 6).coerceAtLeast(0))
                .take(24)
                .map { it.originalText }
                .distinct()
                .filterNot(translated::containsKey)
        if (texts.isEmpty()) return@LaunchedEffect
        val done =
            try {
                actions.translate(source, third, texts)
            } catch (
                cancel: CancellationException,
            ) {
                throw cancel
            } catch (_: Exception) {
                null
            }
        if (done != null) {
            translated =
                (
                    translated.entries
                        .toList()
                        .takeLast(120)
                        .associate { it.toPair() } +
                        texts.mapIndexedNotNull { i, text -> done.getOrNull(i)?.let { text to it } }
                )
        }
    }
    return translated
}

@Composable
internal fun StudySelection(
    line: SubtitleSegment,
    source: String?,
    target: String,
    onWord: (WordTap) -> Unit,
    dismiss: () -> Unit,
) {
    val text = line.originalText
    var value by remember(line) { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.practice_phrase)) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(value = value, onValueChange = { value = it }, readOnly = true)
                if (source != null) {
                    val tap = WordTap(AnalyzedToken(text, 0, text.length, PartOfSpeech.OTHER), line, false)
                    val selection =
                        com.kienhoang.dualsubreplay.data
                            .learningSelection(tap, source, target, null)
                    askAiAboutLine(selection, dismiss)?.let { ask ->
                        TextButton(onClick = ask) { Text(stringResource(R.string.ai_explain_grammar_button)) }
                    }
                }
            }
        },
        confirmButton = {
            val start = value.selection.min
            val end = value.selection.max
            val phrase = text.substring(start, end)
            TextButton(enabled = phrase.isNotBlank(), onClick = {
                dismiss()
                onWord(WordTap(AnalyzedToken(phrase, start, end, PartOfSpeech.OTHER), line, false))
            }) { Text(stringResource(R.string.reader_selection)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.practice_cancel)) } },
    )
}

@Composable
internal fun RetrySubtitles(retry: () -> Unit) {
    TextButton(onClick = retry) { Text(stringResource(R.string.player_retry_translation)) }
}
