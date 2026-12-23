package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.MAX_MY_TRANSCRIPT_CHARS
import com.kienhoang.dualsubreplay.data.MyTranscriptFormat
import com.kienhoang.dualsubreplay.data.MyTranscriptText
import com.kienhoang.dualsubreplay.data.clampMyTranscriptShift
import com.kienhoang.dualsubreplay.data.estimatedPositionMs
import com.kienhoang.dualsubreplay.data.isYouTubeVideoId
import com.kienhoang.dualsubreplay.data.myTranscriptLines
import com.kienhoang.dualsubreplay.data.parseMyTranscript
import com.kienhoang.dualsubreplay.data.tappedTranscriptLrc
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoCommand
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.NumberFormat
import kotlin.math.abs

/** A video's own transcript as the learner saved it: their text and their timing shift. */
internal data class SavedMyTranscript(
    val text: String,
    val shiftMs: Long,
)

/** What the gear popup's My transcript needs from the app (AppViewModel); docs/specs/2026-12-18-my-transcripts.md. */
internal class MyTranscriptAccess(
    val load: suspend (videoId: String) -> SavedMyTranscript?,
    val save: (videoId: String, text: String) -> Boolean,
    val remove: (videoId: String) -> Unit,
    val setShift: (videoId: String, shiftMs: Long) -> Unit,
)

internal val LocalMyTranscripts = staticCompositionLocalOf<MyTranscriptAccess?> { null }

/** [open] while Settings → Music → My transcripts is on and a YouTube video is open; otherwise null. */
@Composable
internal fun rememberMyTranscriptOpener(
    videoId: String?,
    open: () -> Unit,
): (() -> Unit)? {
    LocalMyTranscripts.current ?: return null
    val enabled by rememberMyTranscriptsEnabled()
    return open.takeIf { enabled && isYouTubeVideoId(videoId) }
}

/** The Original language list's "My transcript", while the open video has one and the setting is on. */
@Composable
internal fun myTranscriptChoiceLabel(): String? {
    val actions = LocalAiSubtitleActions.current ?: return null
    val enabled by rememberMyTranscriptsEnabled()
    if (!enabled || !actions.myTranscriptSaved()) return null
    return stringResource(R.string.my_transcript_title)
}

/** The open video's length while [videoId] is the one playing, else null. */
internal fun playingDurationMs(videoId: String): Long? {
    val playing = WebVideoBridge.playback.value ?: return null
    return if (playing.videoId == videoId) playing.videoLengthMs else null
}

/** Like [playingDurationMs], but updates the screen when the length becomes known. */
@Composable
internal fun rememberPlayingDurationMs(videoId: String): Long? {
    val lengths = remember(videoId) { playingDurations(videoId) }
    val duration by lengths.collectAsStateWithLifecycle(initialValue = null)
    return duration
}

private fun playingDurations(videoId: String): Flow<Long?> =
    WebVideoBridge.playback
        .map { playing -> playing?.takeIf { it.videoId == videoId }?.videoLengthMs }
        .distinctUntilChanged()

/** Steps of the timing shift's buttons, as in video players: a big step, then a fine one. */
internal const val MY_TRANSCRIPT_SHIFT_BIG_STEP_MS = 500L
internal const val MY_TRANSCRIPT_SHIFT_SMALL_STEP_MS = 100L

/** "+0.5", "−1.2" or "0": a timing shift in seconds, with one decimal in the [locale]'s own way. */
internal fun shiftSecondsText(
    shiftMs: Long,
    locale: java.util.Locale,
): String {
    if (shiftMs == 0L) return "0"
    val number =
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    val sign = if (shiftMs > 0) "+" else "\u2212"
    return sign + number.format(abs(shiftMs) / 1_000.0)
}

/** What reading a picked file gave. */
internal sealed interface PickedTranscriptFile {
    data class Text(
        val text: String,
    ) : PickedTranscriptFile

    data object TooBig : PickedTranscriptFile

    data object Unreadable : PickedTranscriptFile
}

/** Reads a picked .lrc, .srt, .vtt or text file (UTF-8, or UTF-16 with its mark), at most 512 KiB. */
internal fun readTranscriptFile(
    context: Context,
    uri: Uri,
): PickedTranscriptFile =
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = readAtMost(input, MAX_MY_TRANSCRIPT_CHARS + 1)
            when {
                bytes.size > MAX_MY_TRANSCRIPT_CHARS -> PickedTranscriptFile.TooBig
                hasUtf16Mark(bytes) -> PickedTranscriptFile.Text(String(bytes, Charsets.UTF_16))
                else -> PickedTranscriptFile.Text(String(bytes, Charsets.UTF_8))
            }
        } ?: PickedTranscriptFile.Unreadable
    } catch (_: IOException) {
        PickedTranscriptFile.Unreadable
    } catch (_: SecurityException) {
        PickedTranscriptFile.Unreadable
    }

/** A UTF-16 byte order mark, either way round, at the start of [bytes]. */
private fun hasUtf16Mark(bytes: ByteArray): Boolean {
    if (bytes.size < 2) return false
    val first = bytes[0].toInt() and 0xFF
    val second = bytes[1].toInt() and 0xFF
    return (first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)
}

/** Up to [limit] bytes of [input] (InputStream.readNBytes needs Android 13). */
private fun readAtMost(
    input: java.io.InputStream,
    limit: Int,
): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val read = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/**
 * The gear popup's My transcript (owner request 2026-12-18): the learner pastes or opens lyrics or a
 * transcript for [videoId], saves it, moves its timing, syncs plain lines by tapping, or removes it.
 */
@Composable
internal fun MyTranscriptDialog(
    videoId: String,
    access: MyTranscriptAccess,
    durationMs: Long?,
    onSyncByTapping: (lines: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var ready by remember(videoId) { mutableStateOf(false) }
    var saved by remember(videoId) { mutableStateOf<SavedMyTranscript?>(null) }
    var text by remember(videoId) { mutableStateOf("") }
    var shiftMs by remember(videoId) { mutableLongStateOf(0L) }
    var fileProblem by remember(videoId) { mutableStateOf<Int?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }
    LaunchedEffect(videoId) {
        val found = access.load(videoId)
        saved = found
        text = found?.text.orEmpty()
        shiftMs = found?.shiftMs ?: 0L
        ready = true
    }
    // The shift applies a moment after the last tap, so a few taps in a row reload the lines once.
    LaunchedEffect(videoId, shiftMs) {
        val current = saved ?: return@LaunchedEffect
        if (shiftMs == current.shiftMs) return@LaunchedEffect
        delay(400)
        access.setShift(videoId, shiftMs)
        saved = current.copy(shiftMs = shiftMs)
    }
    val parsed = remember(text, durationMs) { parseMyTranscript(text, durationMs) }
    val changed = text != saved?.text.orEmpty()
    // Typed text is never dropped silently (owner request 2026-10-30): the X or a tap outside ask first.
    val leave = { if (changed) askDiscard = true else onDismiss() }
    val opener =
        rememberTranscriptFilePicker(durationMs) { picked, problem ->
            if (picked != null) text = picked
            fileProblem = problem
        }
    if (askDiscard) DiscardChangesDialog(onDiscard = onDismiss, onKeepEditing = { askDiscard = false })
    if (askRemove) {
        RemoveMyTranscriptDialog(
            onRemove = {
                askRemove = false
                access.remove(videoId)
                onDismiss()
            },
            onCancel = { askRemove = false },
        )
    }
    AlertDialog(
        onDismissRequest = leave,
        modifier = Modifier.testTag("my_transcript_dialog"),
        title = { DialogTitle(stringResource(R.string.my_transcript_title), onClose = leave, closeTag = "my_transcript_close") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(MAX_MY_TRANSCRIPT_CHARS)
                        fileProblem = null
                    },
                    modifier = Modifier.fillMaxWidth().testTag("my_transcript_field"),
                    enabled = ready,
                    label = { Text(stringResource(R.string.my_transcript_field)) },
                    supportingText = { TranscriptFieldNote(fileProblem, parsed) },
                    isError = fileProblem != null,
                    minLines = 5,
                    maxLines = 9,
                )
                TranscriptFileButtons(
                    enabled = ready,
                    canSync = parsed != null,
                    onOpenFile = { opener.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream", "*/*")) },
                    onSync = { onSyncByTapping(myTranscriptLines(text)) },
                )
                if (saved != null && !changed) {
                    ShiftRow(shiftMs) { shiftMs = clampMyTranscriptShift(it) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (access.save(videoId, text)) onDismiss() },
                enabled = ready && parsed != null && changed,
                modifier = Modifier.testTag("my_transcript_save"),
            ) { Text(stringResource(R.string.my_transcript_save)) }
        },
        dismissButton = {
            if (saved != null) {
                TextButton(
                    onClick = { askRemove = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("my_transcript_remove"),
                ) { Text(stringResource(R.string.my_transcript_remove)) }
            }
        },
    )
}

/**
 * Opens a file and reads it on a background thread. [onPicked] gets the text (null when it couldn't be
 * used) and the note to show under the field, if any.
 */
@Composable
private fun rememberTranscriptFilePicker(
    durationMs: Long?,
    onPicked: (text: String?, problem: Int?) -> Unit,
): ManagedActivityResultLauncher<Array<String>, Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            when (val picked = withContext(Dispatchers.IO) { readTranscriptFile(context, uri) }) {
                is PickedTranscriptFile.Text -> {
                    val noLines = parseMyTranscript(picked.text, durationMs) == null
                    onPicked(picked.text.take(MAX_MY_TRANSCRIPT_CHARS), if (noLines) R.string.my_transcript_file_no_lines else null)
                }
                PickedTranscriptFile.TooBig -> onPicked(null, R.string.my_transcript_file_too_big)
                PickedTranscriptFile.Unreadable -> onPicked(null, R.string.my_transcript_file_failed)
            }
        }
    }
}

/** Under the field: why a picked file didn't work, or how many lines were found. */
@Composable
private fun TranscriptFieldNote(
    problem: Int?,
    parsed: MyTranscriptText?,
) {
    when {
        problem != null -> Text(stringResource(problem))
        parsed == null -> Unit
        parsed.format == MyTranscriptFormat.PLAIN ->
            Text(pluralStringResource(R.plurals.my_transcript_plain_lines, parsed.cues.size, parsed.cues.size))
        else -> Text(pluralStringResource(R.plurals.my_transcript_timed_lines, parsed.cues.size, parsed.cues.size))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TranscriptFileButtons(
    enabled: Boolean,
    canSync: Boolean,
    onOpenFile: () -> Unit,
    onSync: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = onOpenFile,
            enabled = enabled,
            modifier = Modifier.testTag("my_transcript_open_file"),
        ) { Text(stringResource(R.string.my_transcript_open_file)) }
        OutlinedButton(
            onClick = onSync,
            enabled = enabled && canSync,
            modifier = Modifier.testTag("my_transcript_sync"),
        ) { Text(stringResource(R.string.my_transcript_sync)) }
    }
}

/** A question, so no X (ui-rules: confirmations ask with their two buttons). */
@Composable
private fun RemoveMyTranscriptDialog(
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.my_transcript_remove_title)) },
        confirmButton = {
            TextButton(
                onClick = onRemove,
                modifier = Modifier.testTag("my_transcript_remove_confirm"),
            ) { Text(stringResource(R.string.my_transcript_remove)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

/**
 * The My transcript dialog for [dialogVideoId] and, after "Sync by tapping", the tap bar. Both show only
 * while their video is the one open, and a tapped sync is saved for the video it was started on.
 */
@Composable
internal fun MyTranscriptScreens(
    activeVideoId: String?,
    dialogVideoId: String?,
    onCloseDialog: () -> Unit,
) {
    val access = LocalMyTranscripts.current ?: return
    var tapSync by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    val dialogVideo = dialogVideoId?.takeIf { it == activeVideoId }
    if (dialogVideo != null) {
        MyTranscriptDialog(
            videoId = dialogVideo,
            access = access,
            durationMs = rememberPlayingDurationMs(dialogVideo),
            onSyncByTapping = { lines ->
                onCloseDialog()
                tapSync = dialogVideo to lines
            },
            onDismiss = onCloseDialog,
        )
    }
    val syncing = tapSync?.takeIf { it.first == activeVideoId } ?: return
    val (syncVideo, syncLines) = syncing
    TapSyncBar(
        lines = syncLines,
        onFinish = { taps ->
            access.save(syncVideo, tappedTranscriptLrc(syncLines, taps, playingDurationMs(syncVideo)))
            tapSync = null
        },
        onCancel = { tapSync = null },
    )
}

/** Timing: the saved lines a little earlier, in big and fine steps, like a player's subtitle delay. */
@Composable
private fun ShiftRow(
    shiftMs: Long,
    onShift: (Long) -> Unit,
) {
    val locale = currentInterfaceLocale()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.my_transcript_timing), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.my_transcript_shift_seconds, shiftSecondsText(shiftMs, locale)),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("my_transcript_shift_value"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                -MY_TRANSCRIPT_SHIFT_BIG_STEP_MS,
                -MY_TRANSCRIPT_SHIFT_SMALL_STEP_MS,
                MY_TRANSCRIPT_SHIFT_SMALL_STEP_MS,
                MY_TRANSCRIPT_SHIFT_BIG_STEP_MS,
            ).forEach { step ->
                OutlinedButton(
                    onClick = { onShift(shiftMs + step) },
                    modifier = Modifier.weight(1f).testTag("my_transcript_shift_$step"),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    Text(stringResource(R.string.my_transcript_shift_seconds, shiftSecondsText(step, locale)), maxLines = 1)
                }
            }
        }
    }
}

/**
 * Sync by tapping (owner pick 2026-12-18, as lyrics apps do it): the video plays from the start and the
 * learner taps Now as each line begins. It floats at the bottom over the video, which stays usable.
 * [onFinish] gets one time per tapped line; lines left untapped are spread over the rest.
 */
@Composable
internal fun TapSyncBar(
    lines: List<String>,
    onFinish: (tapsMs: List<Long>) -> Unit,
    onCancel: () -> Unit,
) {
    val taps = remember(lines) { mutableStateListOf<Long>() }
    val playback by WebVideoBridge.playback.collectAsStateWithLifecycle()
    // When the page last told the video's time, so a tap between two reports is placed where the video is.
    val reportedAt = remember(playback) { SystemClock.elapsedRealtime() }
    var askDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(lines) {
        WebVideoBridge.send(WebVideoCommand.SeekTo(0))
        WebVideoBridge.send(WebVideoCommand.Play)
    }
    if (askDiscard) DiscardChangesDialog(onDiscard = onCancel, onKeepEditing = { askDiscard = false })
    val next = taps.size
    Popup(alignment = Alignment.BottomCenter, properties = PopupProperties(focusable = false)) {
        Surface(
            modifier =
                Modifier
                    .padding(12.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .testTag("tap_sync_bar"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.my_transcript_sync_line, (next + 1).coerceAtMost(lines.size), lines.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    CloseIconButton(onClose = { if (taps.isEmpty()) onCancel() else askDiscard = true }, tag = "tap_sync_close")
                }
                Text(
                    lines.getOrElse(next) { "" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp).testTag("tap_sync_line"),
                )
                lines.getOrNull(next + 1)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp, top = 2.dp),
                    )
                }
                Row(Modifier.padding(top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            taps.removeAt(taps.lastIndex)
                            // Back to where the last kept line began, so the removed line can be tapped again.
                            WebVideoBridge.send(WebVideoCommand.SeekTo(taps.lastOrNull() ?: 0L))
                        },
                        enabled = taps.isNotEmpty(),
                        modifier = Modifier.testTag("tap_sync_undo"),
                    ) { Text(stringResource(R.string.my_transcript_sync_undo)) }
                    TextButton(
                        onClick = { onFinish(taps.toList()) },
                        enabled = taps.isNotEmpty(),
                        modifier = Modifier.testTag("tap_sync_done"),
                    ) { Text(stringResource(R.string.my_transcript_sync_done)) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val now = playback ?: return@Button
                            val position =
                                estimatedPositionMs(now.positionMs, now.paused, now.playbackRate, reportedAt, SystemClock.elapsedRealtime())
                            taps += maxOf(position, taps.lastOrNull() ?: 0L)
                            if (taps.size >= lines.size) onFinish(taps.toList())
                        },
                        enabled = playback != null && next < lines.size,
                        modifier = Modifier.widthIn(min = 112.dp).testTag("tap_sync_now"),
                    ) { Text(stringResource(R.string.my_transcript_sync_now)) }
                }
            }
        }
    }
}
