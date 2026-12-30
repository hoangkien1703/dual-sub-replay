package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import kotlinx.coroutines.delay

/** Subtitles often load a few seconds after their video, so the dot waits before it says there are none. */
private const val NO_SUBTITLES_DOT_DELAY_MS = 5_000L

/**
 * The browser bar's three-dot menu (owner request 2026-12-30): Subtitles, Translate page and Bookmark in
 * one place, instead of a translate icon and a floating subtitle button over the video. The button itself
 * stays calm; a small dot is the only sign, when a video has no subtitles.
 */
@Composable
internal fun WebPageMenu(
    session: WebBrowserSession,
    bookmarked: () -> Boolean,
    onSubtitles: () -> Unit,
    onTranslate: () -> Unit,
    onBookmark: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val noSubtitles = session.hasVideo && session.tier == WebSubtitleTier.NONE
    var dot by remember { mutableStateOf(false) }
    LaunchedEffect(noSubtitles, session.pageId) {
        dot = false
        if (noSubtitles) {
            delay(NO_SUBTITLES_DOT_DELAY_MS)
            dot = true
        }
    }
    val pick: (() -> Unit) -> Unit = { action ->
        open = false
        action()
    }
    Box {
        val dotMeaning = stringResource(R.string.web_browser_subs_none)
        IconButton(
            onClick = { open = true },
            modifier =
                Modifier
                    .size(48.dp)
                    .testTag("web_page_menu")
                    .semantics { if (dot) stateDescription = dotMeaning },
        ) {
            Icon(
                Icons.Default.MoreVert,
                stringResource(R.string.ai_menu_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (dot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-11).dp, y = 9.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .testTag("web_page_menu_dot"),
            )
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.widthIn(min = 220.dp)) {
            WebMenuRow(
                icon = Icons.Default.Subtitles,
                label = stringResource(R.string.settings_quick_subtitles),
                note = if (session.hasVideo) stringResource(session.tier.label) else null,
                tag = "web_menu_subtitles",
                onClick = { pick(onSubtitles) },
            )
            WebMenuRow(
                icon = Icons.Default.Translate,
                label = stringResource(R.string.web_menu_translate_page),
                note = session.readerStatus.takeIf { it != 0 }?.let { stringResource(it) },
                tag = "web_menu_translate",
                onClick = { pick(onTranslate) },
            )
            val saved = bookmarked()
            WebMenuRow(
                icon = if (saved) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                label = stringResource(if (saved) R.string.web_menu_remove_bookmark else R.string.reader_bookmark),
                tag = "web_menu_bookmark",
                onClick = { pick(onBookmark) },
            )
        }
    }
}

@Composable
private fun WebMenuRow(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    note: String? = null,
) {
    DropdownMenuItem(
        text = {
            Column {
                Text(label)
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}
