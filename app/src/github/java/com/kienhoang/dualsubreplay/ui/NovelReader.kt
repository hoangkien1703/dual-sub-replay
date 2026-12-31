package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.KnownWordsRepository
import com.kienhoang.dualsubreplay.data.knownWordLanguage
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import kotlinx.coroutines.launch

@Composable
internal fun NovelReader(
    page: NovelPage,
    study: NovelStudy,
    title: String,
    start: Int,
    rememberRow: (Int) -> Unit,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    close: () -> Unit,
) {
    val rows = page.book.rows
    val list = rememberLazyListState(start.coerceIn(rows.indices))
    val context = LocalContext.current
    val known by remember(study) { KnownWordsRepository.get(context).words(knownWordLanguage(study.from) ?: "en") }.collectAsState()
    val spoken = spokenPart(study, rows, list, context)
    val scope = rememberCoroutineScope()
    val options = study.options
    val colors = MaterialTheme.colorScheme
    val dark = remember { dualSubColorScheme("") }
    val (paper, ink) =
        when (options.paper) {
            Paper.THEME -> colors.surface to colors.onSurface
            Paper.SEPIA -> lerp(Color.White, dark.onTertiaryContainer, .46f) to dark.surface
            Paper.NIGHT -> dark.surface to dark.onSurface
        }
    val index by remember { derivedStateOf { list.firstVisibleItemIndex.coerceAtMost(rows.lastIndex) } }
    DisposableEffect(list) { onDispose { rememberRow(index) } }
    val prevRow = page.book.chapters.lastOrNull { it < index }
    val nextRow = page.book.chapters.firstOrNull { it > index }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = previous != null || prevRow != null, onClick = {
                study.speaking = null
                if (prevRow != null) scope.launch { list.scrollToItem(prevRow) } else previous?.invoke()
            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.novel_previous)) }
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text("${index + 1} / ${rows.size}    ${study.from} → ${study.to}", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(enabled = next != null || nextRow != null, onClick = {
                study.speaking = null
                if (nextRow != null) scope.launch { list.scrollToItem(nextRow) } else next?.invoke()
            }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.dictation_next)) }
            NovelTools(study, index, rows[index])
            CloseIconButton(close)
        }
        NovelModes(study)
        if (study.problem != 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(study.problem), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    study.problem = 0
                    study.retry++
                }) { Text(stringResource(R.string.ai_problem_retry)) }
            }
        }
        if (study.aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Box(Modifier.fillMaxWidth().weight(1f).background(paper)) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("novel_text"),
                state = list,
                contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
            ) {
                items(rows.size) { i ->
                    if (i == 0 && page.bitmap != null) NovelImage(page, study)
                    Box(Modifier.padding(horizontal = 20.dp)) { NovelPassage(i, rows[i], study, known, spoken, ink) }
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { TranslateBubble(study) }
        }
        if (study.hasTranslation && !study.hasAiAnswer) TranslationCredit(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    }
}

@Composable
private fun NovelModes(study: NovelStudy) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (mode in NovelMode.entries) {
            FilterChip(
                selected = mode == study.options.mode,
                onClick = { study.switch(mode) },
                label = { Text(stringResource(mode.label)) },
                modifier = Modifier.testTag("novel_${mode.name}"),
            )
        }
    }
}

@Composable
private fun TranslateBubble(study: NovelStudy) {
    val label =
        stringResource(
            study.options.mode
                .flip()
                .label,
        )
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = 4.dp) {
        Box(
            Modifier
                .size(54.dp)
                .testTag("novel_toggle")
                .semantics { contentDescription = label }
                .readerGesture(
                    tap = { study.switch(study.options.mode.flip()) },
                    hold = { study.peek = it },
                    doubleTap = { study.switch(NovelMode.BOTH) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Translate, null)
        }
    }
}

@Composable
private fun NovelTools(
    study: NovelStudy,
    index: Int,
    text: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val options = study.options
    var open by remember { mutableStateOf(false) }
    val allowAi =
        LocalAiAssistant.current
            ?.controller
            ?.state
            ?.collectAsState()
            ?.value
            ?.settings
            ?.enabled == true
    var glossary by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.ai_menu_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(272.dp)) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (study.speaking ==
                                null
                            ) {
                                R.string.study_card_read_aloud_title
                            } else {
                                R.string.novel_stop
                            },
                        ),
                    )
                },
                onClick = {
                    study.speaking = if (study.speaking == null) index else null
                    open = false
                },
            )
            if (allowAi) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.novel_ai)) },
                    enabled = !study.aiBusy,
                    onClick = {
                        open = false
                        scope.launch { study.ai(context, index, text) }
                    },
                )
                DropdownMenuItem(text = { Text(stringResource(R.string.novel_glossary)) }, onClick = {
                    open = false
                    glossary = true
                })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(options.paper.label)) }, onClick = {
                val papers = Paper.entries
                options.paper = papers[(options.paper.ordinal + 1) % papers.size]
            })
            DropdownMenuItem(text = { Text(stringResource(if (options.serif) R.string.novel_serif else R.string.novel_sans)) }, onClick = {
                options.serif =
                    !options.serif
            })
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.novel_size))
                Slider(options.size, { options.size = it }, modifier = Modifier.arrowsLeave(), valueRange = 14f..34f)
                Text(stringResource(R.string.novel_spacing))
                Slider(options.spacing, { options.spacing = it }, modifier = Modifier.arrowsLeave(), valueRange = 1.2f..2.3f)
            }
        }
    }
    if (glossary) {
        AlertDialog(
            onDismissRequest = { glossary = false },
            title = { DialogTitle(stringResource(R.string.novel_glossary), { glossary = false }) },
            text = {
                OutlinedTextField(
                    options.glossary,
                    { options.glossary = it.take(1200) },
                    Modifier.arrowsLeave(),
                    minLines = 4,
                    maxLines = 8,
                )
            },
            confirmButton = {},
        )
    }
}
