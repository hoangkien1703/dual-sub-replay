package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.KnownWordsRepository
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.knownWordLanguage
import com.kienhoang.dualsubreplay.data.learningSourceLanguage
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What the player needs to open the Whole transcript sheet; null in previews and tests without a video. */
internal class WholeTranscriptAccess(
    val transcript: StateFlow<WholeTranscript?>,
    val exporter: TranscriptExporter,
    val title: () -> String?,
)

internal val LocalWholeTranscript = staticCompositionLocalOf<WholeTranscriptAccess?> { null }

/** [open] while the playing video has a whole transcript to show; null with live subtitles or between videos. */
@Composable
internal fun rememberWholeTranscriptOpener(open: () -> Unit): (() -> Unit)? {
    val access = LocalWholeTranscript.current ?: return null
    val transcript by access.transcript.collectAsState()
    val enabled by rememberWholeTranscriptEnabled()
    return open.takeIf { enabled && transcript != null }
}

/** Settings → Playback → Whole transcript: the gear popup's Whole transcript link. Off by default (owner, 2026-11-17). */
internal const val WHOLE_TRANSCRIPT_PREFERENCE = "whole_transcript"

@Composable
internal fun rememberWholeTranscriptEnabled(): State<Boolean> =
    rememberStoredSetting(WHOLE_TRANSCRIPT_PREFERENCE) { it.getBoolean(WHOLE_TRANSCRIPT_PREFERENCE, false) }

/** The sheet for the playing video; closes itself when the video changes and its transcript goes. */
@Composable
internal fun PlayerWholeTranscript(
    state: DualSubUiState,
    onJump: (SubtitleSegment) -> Unit,
    onSelectWord: ((WordTap) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val access = LocalWholeTranscript.current
    val transcript = access?.transcript?.collectAsState()?.value
    if (access == null || transcript == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val practice = LocalLinePractice.current
    val videoId = state.activeVideoId
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val studySettings by rememberStudySettings()
    val sourceLang = learningSourceLanguage(state.resolvedSourceLanguage, state.sourcePreference)
    val knownLang = knownWordLanguage(sourceLang)
    val knownRepo = remember(context) { KnownWordsRepository.get(context) }
    val knownWords =
        if (studySettings.knownWords && knownLang != null) {
            knownRepo.words(knownLang).collectAsState().value
        } else {
            emptySet()
        }
    val ignoredWords =
        if (studySettings.knownWords && knownLang != null) {
            knownRepo.ignored(knownLang).collectAsState().value
        } else {
            emptySet()
        }
    val keyWords =
        onSelectWord?.let { select ->
            KeyWordsAccess(
                languageCode = sourceLang,
                knownWords = knownWords + ignoredWords,
                onSelectWord = select,
                onMarkKnown =
                    if (studySettings.knownWords && knownLang != null) {
                        { key -> scope.launch { knownRepo.setKnown(knownLang, listOf(key), known = true) } }
                    } else {
                        null
                    },
            )
        }
    WholeTranscriptSheet(
        transcript = transcript,
        currentStartMs = state.segments.getOrNull(currentPlaybackIndex(state))?.startMs,
        exporter = access.exporter,
        title = remember(transcript) { access.title() },
        onJump = onJump,
        onDismiss = onDismiss,
        picks =
            if (practice != null && videoId != null) {
                TranscriptPicks(
                    picked = practice.pickedLines(videoId).keys,
                    onToggle = { practice.toggle(videoId, it.toPracticeLine()) },
                    onClear = practice::clearPicks,
                    onPractice = {
                        practice.start(videoId)
                        onDismiss()
                    },
                )
            } else {
                null
            },
        keyWords = keyWords,
    )
}

/** Picking lines to practice in the sheet ([LinePractice]); null hides the pick button. */
internal class TranscriptPicks(
    val picked: Set<Long>,
    val onToggle: (SubtitleSegment) -> Unit,
    val onClear: () -> Unit,
    val onPractice: () -> Unit,
)

/** How long the list must rest before the rows on screen are translated, so a fast scroll asks nothing. */
private const val TRANSLATE_AFTER_SCROLL_MS = 600L

/** How long typing must pause before the transcript is searched. */
private const val SEARCH_AFTER_TYPING_MS = 300L

/**
 * The Whole transcript sheet, opened from the subtitle gear popup (25kiuo, Discussion #81,
 * 2026-11-17): every line of the video from start to end, a search box, a tap on a line to jump
 * there, Export, and an offline Key words tab. Rows come from [transcript] a page at a time;
 * translations show under a sentence's first row once the list rests on it.
 */
@Composable
internal fun WholeTranscriptSheet(
    transcript: WholeTranscript,
    currentStartMs: Long?,
    exporter: TranscriptExporter,
    title: String?,
    onJump: (SubtitleSegment) -> Unit,
    onDismiss: () -> Unit,
    picks: TranscriptPicks? = null,
    keyWords: KeyWordsAccess? = null,
) {
    var query by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var showKeyWords by remember { mutableStateOf(false) }
    // Never give the restored reading list a frame of the shorter, previous result set.
    val needle = query.trim()
    val matches by key(transcript, needle) {
        produceState<List<Int>?>(null) {
            if (needle.isEmpty()) return@produceState
            delay(SEARCH_AFTER_TYPING_MS)
            value = transcript.search(needle)
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(transcript) {
        // Opens at the playing line rather than at the start of a long video.
        val start = currentStartMs ?: return@LaunchedEffect
        val index = (0 until transcript.size).firstStartAfter(transcript, start)
        if (index > 0) listState.scrollToItem(index)
    }
    val translations = remember(transcript) { mutableStateMapOf<Int, String>() }
    // Registered here, not in the export dialog, which closes before Android's save screen answers.
    var pending by remember { mutableStateOf<Pair<TranscriptExportFormat, Boolean>?>(null) }
    val saveScreen =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val picked = pending
            pending = null
            if (uri != null && picked != null) exporter.start(transcript, uri, picked.first, picked.second, title)
        }
    TranslateRowsOnScreen(transcript, listState, translations, enabled = !showKeyWords && query.isBlank())

    FullScreenPage(onDismiss = onDismiss) { close ->
        Surface(
            modifier = Modifier.fillMaxSize().testTag("whole_transcript"),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                SheetHeader(
                    picking = picking.takeIf { picks != null && !showKeyWords },
                    onPick = { picking = !picking },
                    onExport = { exporting = true },
                    onDismiss = close,
                )
                if (keyWords != null) {
                    WholeTranscriptTabs(showKeyWords = showKeyWords, onSelect = { showKeyWords = it })
                }
                if (showKeyWords && keyWords != null) {
                    VideoKeyWordsTab(
                        transcript = transcript,
                        access = keyWords,
                        onJump = { row ->
                            onJump(row)
                            close()
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TranscriptTabBody(
                        transcript = transcript,
                        query = query,
                        onQueryChange = { query = it },
                        matches = matches,
                        listState = listState,
                        translations = translations,
                        currentStartMs = currentStartMs,
                        exporter = exporter,
                        picking = picking,
                        picks = picks,
                        onJump = { row ->
                            onJump(row)
                            close()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (exporting) {
        ExportDialog(onDismiss = { exporting = false }) { format, withTranslation ->
            exporting = false
            pending = format to withTranslation
            saveScreen.launch(exportFileName(title, format))
        }
    }
}

@Composable
private fun TranscriptTabBody(
    transcript: WholeTranscript,
    query: String,
    onQueryChange: (String) -> Unit,
    matches: List<Int>?,
    listState: LazyListState,
    translations: Map<Int, String>,
    currentStartMs: Long?,
    exporter: TranscriptExporter,
    picking: Boolean,
    picks: TranscriptPicks?,
    onJump: (SubtitleSegment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    Column(modifier = modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .arrowsLeave()
                    .testTag("whole_transcript_search"),
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.whole_transcript_search)) },
            shape = RoundedCornerShape(28.dp),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onQueryChange("")
                            focus.clearFocus()
                        },
                        modifier = Modifier.testTag("whole_transcript_search_clear"),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        ExportProgress(exporter)
        when {
            query.isNotBlank() && matches == null -> Unit
            query.isNotBlank() && matches.isNullOrEmpty() ->
                Text(
                    stringResource(R.string.whole_transcript_no_match),
                    modifier = Modifier.padding(16.dp).testTag("whole_transcript_no_match"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            else ->
                LazyColumn(
                    state = if (query.isBlank()) listState else rememberLazyListState(),
                    modifier = Modifier.weight(1f).testTag("whole_transcript_list"),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    val pick = picks?.takeIf { picking }
                    val tap: (SubtitleSegment) -> Unit = pick?.onToggle ?: onJump
                    if (matches == null) {
                        items(transcript.size, key = { it }) { index ->
                            TranscriptRow(transcript, index, translations[index], currentStartMs, tap, pick?.picked)
                        }
                    } else {
                        items(matches, key = { it }) { index ->
                            TranscriptRow(transcript, index, translations[index], currentStartMs, tap, pick?.picked, query.trim())
                        }
                    }
                }
        }
        if (picking && picks != null && picks.picked.isNotEmpty()) PracticeBar(picks)
    }
}

/** The first row starting at or after [startMs] minus one, by binary search over the rows on disk. */
private suspend fun IntRange.firstStartAfter(
    transcript: WholeTranscript,
    startMs: Long,
): Int {
    var low = first
    var high = last
    var found = first
    while (low <= high) {
        val middle = (low + high).ushr(1)
        val row = transcript.row(middle) ?: return first
        if (row.startMs <= startMs) {
            found = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return found
}

@Composable
private fun TranslateRowsOnScreen(
    transcript: WholeTranscript,
    listState: LazyListState,
    translations: MutableMap<Int, String>,
    enabled: Boolean,
) {
    LaunchedEffect(transcript, enabled) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }
            .distinctUntilChanged()
            .collectLatest { visible ->
                if (visible.isEmpty()) return@collectLatest
                delay(TRANSLATE_AFTER_SCROLL_MS)
                translations.putAll(transcript.translateStarts(visible.first()..visible.last()))
            }
    }
}

@Composable
private fun TranscriptRow(
    transcript: WholeTranscript,
    index: Int,
    translation: String?,
    currentStartMs: Long?,
    onClick: (SubtitleSegment) -> Unit,
    picked: Set<Long>? = null,
    needle: String = "",
) {
    val row by produceState<SubtitleSegment?>(null, transcript, index) { value = transcript.row(index) }
    val segment = row
    val playing = segment != null && currentStartMs == segment.startMs
    val colors = MaterialTheme.colorScheme
    val checked = segment != null && picked != null && segment.id in picked
    val action =
        if (picked == null) {
            Modifier.clickable(enabled = segment != null, role = Role.Button) { segment?.let(onClick) }
        } else {
            Modifier.toggleable(value = checked, enabled = segment != null, role = Role.Checkbox) { segment?.let(onClick) }
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (playing) Modifier.background(colors.surfaceContainerHigh) else Modifier)
                .then(action)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("whole_transcript_row_$index"),
    ) {
        if (picked != null) {
            // The row's tap picks it; the box only shows it.
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.padding(end = 12.dp).testTag("whole_transcript_pick_$index"),
            )
        }
        Text(
            segment?.let { clockTime(it.startMs) }.orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.widthIn(min = 56.dp).padding(top = 2.dp, end = 8.dp),
        )
        Column(Modifier.weight(1f)) {
            val text = segment?.originalText ?: "…"
            Text(
                remember(text, needle, colors) {
                    buildAnnotatedString {
                        append(text)
                        if (needle.isEmpty()) return@buildAnnotatedString
                        val hit = SpanStyle(background = colors.primary.copy(alpha = 0.30f), fontWeight = FontWeight.Bold)
                        var start = text.indexOf(needle, ignoreCase = true)
                        while (start >= 0) {
                            addStyle(hit, start, start + needle.length)
                            start = text.indexOf(needle, start + needle.length, ignoreCase = true)
                        }
                    }
                },
                style =
                    MaterialTheme.typography.bodyLarge
                        .inLineDirection()
                        .withSubtitleFont(),
                fontWeight = if (playing) FontWeight.Bold else null,
            )
            val shown = translation ?: segment?.takeIf(::startsSentence)?.let(transcript::knownTranslation)
            shown?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium.withSubtitleFont(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("whole_transcript_translation_$index"),
                )
            }
        }
    }
}

/** Title, then the pick button (when lines can be picked; [picking] null otherwise), Export and close. */
@Composable
private fun SheetHeader(
    picking: Boolean?,
    onPick: () -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.whole_transcript_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (picking != null) {
            IconButton(onClick = onPick, modifier = Modifier.testTag("whole_transcript_pick")) {
                Icon(
                    Icons.Default.Checklist,
                    contentDescription = stringResource(R.string.whole_transcript_pick_lines),
                    tint = if (picking) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
        }
        IconButton(onClick = onExport, modifier = Modifier.testTag("whole_transcript_export")) {
            Icon(Icons.Default.Download, contentDescription = stringResource(R.string.whole_transcript_export))
        }
        CloseIconButton(onDismiss)
    }
}

/** Under the list while lines are picked: clear them, or practice them. */
@Composable
private fun PracticeBar(picks: TranscriptPicks) {
    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("whole_transcript_practice_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = picks.onClear) { Text(stringResource(R.string.practice_clear_selection)) }
        Spacer(Modifier.weight(1f))
        Button(onClick = picks.onPractice, modifier = Modifier.testTag("whole_transcript_practice")) {
            Text(pluralStringResource(R.plurals.whole_transcript_practice_lines, picks.picked.size, picks.picked.size))
        }
    }
}

@Composable
private fun ExportProgress(exporter: TranscriptExporter) {
    val state by exporter.state.collectAsState()
    val export = state ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("whole_transcript_export_progress")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    when (export.result) {
                        TranscriptExportState.Result.RUNNING -> R.string.whole_transcript_exporting
                        TranscriptExportState.Result.SAVED -> R.string.whole_transcript_saved
                        TranscriptExportState.Result.FAILED -> R.string.whole_transcript_export_failed
                        TranscriptExportState.Result.CANCELLED -> R.string.whole_transcript_export_cancelled
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (export.result == TranscriptExportState.Result.RUNNING) {
                TextButton(onClick = exporter::cancel) { Text(stringResource(R.string.whole_transcript_export_cancel)) }
            } else {
                TextButton(onClick = exporter::dismiss) { Text(stringResource(R.string.whole_transcript_export_ok)) }
            }
        }
        if (export.result == TranscriptExportState.Result.RUNNING) {
            LinearProgressIndicator(
                progress = { if (export.total > 0) export.done.toFloat() / export.total else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Export: text or SRT, with or without the translation, then Android's own save screen picks the file. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportDialog(
    onDismiss: () -> Unit,
    onExport: (TranscriptExportFormat, Boolean) -> Unit,
) {
    var format by remember { mutableStateOf(TranscriptExportFormat.TEXT) }
    var withTranslation by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(stringResource(R.string.whole_transcript_export), onClose = onDismiss) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = format == TranscriptExportFormat.TEXT,
                        onClick = { format = TranscriptExportFormat.TEXT },
                        label = { Text(stringResource(R.string.whole_transcript_format_text)) },
                        modifier = Modifier.testTag("whole_transcript_format_text"),
                    )
                    FilterChip(
                        selected = format == TranscriptExportFormat.SRT,
                        onClick = { format = TranscriptExportFormat.SRT },
                        label = { Text(stringResource(R.string.whole_transcript_format_srt)) },
                        modifier = Modifier.testTag("whole_transcript_format_srt"),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Checkbox) { withTranslation = !withTranslation }
                            .testTag("whole_transcript_with_translation"),
                ) {
                    Checkbox(checked = withTranslation, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.whole_transcript_with_translation))
                }
                if (withTranslation) {
                    Text(
                        stringResource(R.string.whole_transcript_with_translation_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onExport(format, withTranslation) },
                modifier = Modifier.testTag("whole_transcript_export_save"),
            ) { Text(stringResource(R.string.whole_transcript_export_save)) }
        },
    )
}

/** The file name the save screen suggests: the video's title, made safe for a file name. */
internal fun exportFileName(
    title: String?,
    format: TranscriptExportFormat,
): String {
    val base =
        title
            ?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(80)
            ?.ifBlank { null }
            ?: "transcript"
    return "$base.${format.extension}"
}
