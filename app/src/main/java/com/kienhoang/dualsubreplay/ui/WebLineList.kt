package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.ui.theme.IconButton

private const val SMALLEST_LIST_SHARE = 0.25f
private const val LARGEST_LIST_SHARE = 0.75f

/**
 * A web video's subtitles as a list to scroll, like the YouTube player's panel (owner request 2026-12-30):
 * the playing line stays in view and a tap on a line plays it again. A page that shows its subtitles one
 * at a time fills the list as it plays.
 */
@Composable
internal fun ColumnScope.WebLineList(
    panel: WebPanel,
    session: WebBrowserSession,
    state: DualSubUiState,
    onSeek: (Long) -> Unit,
    transport: StudyTransport,
    onWord: (WordTap) -> Unit,
    pageHeight: Int,
) {
    val source = session.resolvedSourceCode()
    val target = session.targetLanguage
    val lines by remember(session) { derivedStateOf(session::trackSegments) }
    val active = session.currentLineIndex()
    val seek: (Long) -> Unit = { ms -> onSeek(session.videoMsOf(ms)) }
    val learnerSeek: (Long) -> Unit = { ms ->
        panel.study.learnerSeek(ms)
        seek(ms)
    }
    WebListHandle(panel, pageHeight)
    WebListHeader(panel, source, target)
    if (session.timedLines) {
        val held = panel.tools || rememberPhraseSelection().selection != null || state.selectedLearningWord != null
        val time = shiftedPositionMs(session.videoPositionMs, session.subtitleOffsetMs)
        StudyPlaybackEffect(panel.study, lines, time, session.videoPaused, held, transport, seek)
        StudyControls(panel.study, lines, active, learnerSeek)
    }
    if (lines.isEmpty()) {
        Text(
            stringResource(R.string.web_browser_subs_none),
            Modifier.padding(16.dp).testTag("web_list_empty"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    ExploreLines(
        state,
        source,
        target,
        panel.study,
        session.actions,
        lines,
        active,
        learnerSeek,
        onWord,
        showOriginal = state.originalVisibility.visible(session.videoPaused),
        showTranslation = state.translatedVisibility.visible(session.videoPaused),
    )
}

/** Drag up or down to give the list or the page more room. */
@Composable
private fun WebListHandle(
    panel: WebPanel,
    pageHeight: Int,
) {
    val page by rememberUpdatedState(pageHeight)
    Box(
        Modifier.fillMaxWidth().height(20.dp).testTag("web_list_handle").pointerInput(panel) {
            detectVerticalDragGestures { change, dy ->
                change.consume()
                val whole = page / (1f - panel.listShare)
                if (whole > 0f) panel.listShare = (panel.listShare - dy / whole).coerceIn(SMALLEST_LIST_SHARE, LARGEST_LIST_SHARE)
            }
        },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(44.dp, 4.dp).background(MaterialTheme.colorScheme.outline, CircleShape)) }
}

@Composable
private fun WebListHeader(
    panel: WebPanel,
    source: String,
    target: String,
) {
    val locale = currentInterfaceLocale()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.ClosedCaption, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.player_source_to_target, languageDisplayName(source, locale), languageDisplayName(target, locale)),
            Modifier.weight(1f).padding(horizontal = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = { panel.tools = true }, modifier = Modifier.size(48.dp).testTag("web_list_settings")) {
            Icon(Icons.Default.Settings, stringResource(R.string.player_subtitle_settings))
        }
        IconButton(onClick = { panel.layout = WebLayout.FLOATING }, modifier = Modifier.size(48.dp).testTag("web_list_close")) {
            Icon(Icons.Default.Close, stringResource(R.string.dialog_close))
        }
    }
}
