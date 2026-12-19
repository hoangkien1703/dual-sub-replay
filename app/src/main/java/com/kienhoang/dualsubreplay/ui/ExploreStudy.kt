package com.kienhoang.dualsubreplay.ui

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
internal class ExploreStudy {
    var mode by mutableStateOf(StudyPlayMode.NORMAL)
    var repeats by mutableIntStateOf(2)
    var hidden by mutableStateOf(false)
    var scale by mutableFloatStateOf(1f)
    var selection by mutableStateOf<SubtitleSegment?>(null)
    var panel by mutableStateOf(true)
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

/** Use YouTube's line-boundary and repeat logic. Only drive the currently visible player. */
@Composable
internal fun StudyPlaybackEffect(
    study: ExploreStudy,
    lines: List<SubtitleSegment>,
    time: Long,
    paused: Boolean,
    seek: (Long) -> Unit,
    pause: () -> Unit,
    resume: () -> Unit,
) {
    if (study.mode == StudyPlayMode.NORMAL || lines.isEmpty()) return
    val driver = remember(study.mode, study.repeats, lines.first().originalText) { StudyPlaybackDriver() }
    val scope = rememberCoroutineScope()
    var shadow by remember(driver) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(driver) { onDispose { shadow?.cancel() } }
    LaunchedEffect(driver, time, paused) {
        if (!paused) shadow?.cancel()
        val tick = StudyTick("explore", time, "explore", paused, lines, StudySettings(playMode = study.mode, repeatCount = study.repeats))
        when (val action = driver.tick(tick)) {
            StudyAction.Pause -> pause()
            is StudyAction.PlayFrom -> seek(action.ms)
            is StudyAction.Shadow -> {
                pause()
                shadow =
                    scope.launch {
                        delay(action.lineMs.coerceIn(800L, 15000L))
                        resume()
                    }
            }
            else -> Unit
        }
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
