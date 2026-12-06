package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.DEFAULT_KEY_WORDS_LIMIT
import com.kienhoang.dualsubreplay.data.KEY_WORD_SCAN_ROWS
import com.kienhoang.dualsubreplay.data.KeyWordsAccumulator
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.VideoKeyWord
import com.kienhoang.dualsubreplay.data.WordTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Inputs for the Key words tab inside [WholeTranscriptSheet]; null hides the tab switcher. */
internal class KeyWordsAccess(
    val languageCode: String?,
    val knownWords: Set<String> = emptySet(),
    val onSelectWord: (WordTap) -> Unit,
    val onMarkKnown: ((String) -> Unit)? = null,
)

/** Two-tab switcher at the top of [WholeTranscriptSheet]: full Transcript vs Key words preview. */
@Composable
internal fun WholeTranscriptTabs(
    showKeyWords: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = !showKeyWords,
            onClick = { onSelect(false) },
            label = { Text(stringResource(R.string.whole_transcript_tab_transcript)) },
            modifier = Modifier.testTag("whole_transcript_tab_transcript"),
        )
        FilterChip(
            selected = showKeyWords,
            onClick = { onSelect(true) },
            label = { Text(stringResource(R.string.whole_transcript_tab_key_words)) },
            modifier = Modifier.testTag("whole_transcript_tab_key_words"),
        )
    }
}

/**
 * Offline pre-watch "Key words in this video" list. Streams [transcript] in bounded batches on
 * [Dispatchers.IO] without loading all lines into memory; tapping a word opens the existing
 * [WordLearningDialog] via [KeyWordsAccess.onSelectWord], and tapping its timestamp jumps the video.
 */
@Composable
internal fun VideoKeyWordsTab(
    transcript: WholeTranscript,
    access: KeyWordsAccess,
    onJump: (SubtitleSegment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyWords by produceState<List<VideoKeyWord>?>(null, transcript, access.languageCode, access.knownWords) {
        value = null
        value =
            withContext(Dispatchers.IO) {
                val accumulator = KeyWordsAccumulator(access.languageCode, access.knownWords)
                val ok = transcript.forEachBatch(KEY_WORD_SCAN_ROWS) { batch -> accumulator.addBatch(batch) }
                if (ok) accumulator.top(DEFAULT_KEY_WORDS_LIMIT) else emptyList()
            }
    }
    val items = keyWords
    when {
        items == null ->
            Column(
                modifier = modifier.fillMaxWidth().padding(16.dp).testTag("whole_transcript_key_words_loading"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.whole_transcript_key_words_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        items.isEmpty() ->
            Text(
                stringResource(R.string.whole_transcript_key_words_empty),
                modifier = modifier.padding(16.dp).testTag("whole_transcript_key_words_empty"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        else -> {
            val onLight = MaterialTheme.colorScheme.onBackground.luminance() < DARK_TEXT_LUMINANCE
            LazyColumn(
                modifier = modifier.fillMaxWidth().testTag("whole_transcript_key_words_list"),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                item(key = "summary") {
                    Text(
                        stringResource(R.string.whole_transcript_key_words_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                items(items, key = { it.key }) { item ->
                    KeyWordRow(
                        item = item,
                        onLight = onLight,
                        onOpenWord = { access.onSelectWord(WordTap(item.sampleToken, item.sampleSegment, translated = false)) },
                        onJump = { onJump(item.sampleSegment) },
                        onMarkKnown = access.onMarkKnown?.let { mark -> { mark(item.key) } },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun KeyWordRow(
    item: VideoKeyWord,
    onLight: Boolean,
    onOpenWord: () -> Unit,
    onJump: () -> Unit,
    onMarkKnown: (() -> Unit)?,
) {
    val wordColor =
        if (item.partOfSpeech == PartOfSpeech.OTHER) {
            MaterialTheme.colorScheme.onSurface
        } else {
            partOfSpeechColor(item.partOfSpeech, onLight = onLight)
        }
    val timeText = clockTime(item.sampleSegment.startMs)
    val jumpDescription = stringResource(R.string.whole_transcript_key_words_jump, timeText)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenWord)
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                .testTag("key_word_row_${item.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = item.word,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = wordColor,
                )
                item.level?.let { level ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = level,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = pluralStringResource(R.plurals.whole_transcript_key_words_occurrences, item.count, item.count),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = item.sampleSegment.originalText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(4.dp))
        TextButton(
            onClick = onJump,
            modifier =
                Modifier
                    .semantics { contentDescription = jumpDescription }
                    .testTag("key_word_jump_${item.key}"),
        ) {
            Text(timeText)
        }
        if (onMarkKnown != null) {
            IconButton(
                onClick = onMarkKnown,
                modifier = Modifier.testTag("key_word_mark_known_${item.key}"),
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = stringResource(R.string.whole_transcript_key_words_mark_known),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
