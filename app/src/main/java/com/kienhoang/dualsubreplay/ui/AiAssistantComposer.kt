package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantController
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiAttachment
import com.kienhoang.dualsubreplay.assistant.AiAttachmentKind
import com.kienhoang.dualsubreplay.assistant.AiAttachmentProblem
import com.kienhoang.dualsubreplay.assistant.AiAttachmentRead
import com.kienhoang.dualsubreplay.assistant.AiAttachmentReader
import com.kienhoang.dualsubreplay.assistant.MAX_AI_ATTACHMENTS
import com.kienhoang.dualsubreplay.assistant.aiPictureThumbnail
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ThumbnailSize = 36.dp

/** Send and Stop shrink to this as one turns into the other. */
private const val SEND_MORPH_SCALE = 0.6f
private val AttachmentNameMaxWidth = 140.dp

/** Why chosen files were not all added: a message with the file's name or the limit. */
internal data class AiAttachmentNotice(
    @StringRes val messageRes: Int,
    val argument: Any,
)

internal fun AiAttachmentProblem.messageRes(): Int =
    when (this) {
        AiAttachmentProblem.TOO_BIG -> R.string.ai_attachment_too_big
        AiAttachmentProblem.UNSUPPORTED -> R.string.ai_attachment_unsupported
        AiAttachmentProblem.UNREADABLE -> R.string.ai_attachment_unreadable
    }

/** The first file that could not be added, else the limit when some did not fit, else nothing. */
internal fun aiAttachmentNotice(
    reads: List<AiAttachmentRead>,
    allFit: Boolean,
): AiAttachmentNotice? {
    val refused = reads.filterIsInstance<AiAttachmentRead.Refused>().firstOrNull()
    return when {
        refused != null -> AiAttachmentNotice(refused.problem.messageRes(), refused.name)
        !allFit -> AiAttachmentNotice(R.string.ai_attachment_limit, MAX_AI_ATTACHMENTS)
        else -> null
    }
}

/**
 * The chat box (design A, owner pick 2026-12-18): one rounded box with the question on top and a row under it with +,
 * the model, the thinking level and Send. Memory is on for every chat, so it has no button here (owner ask). Chosen pictures and files wait above the box. A
 * question may be only pictures or files; it then asks to explain them.
 */
@Composable
internal fun AiComposer(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
    onSend: (String, List<AiAttachment>) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var notice by remember { mutableStateOf<AiAttachmentNotice?>(null) }
    val drafts = aiState.draftAttachments
    val picker = rememberAiAttachmentPicker(controller) { notice = it }
    val defaultQuestion = stringResource(R.string.ai_attachment_question)
    val canSend = text.isNotBlank() || drafts.isNotEmpty()
    val send = {
        onSend(text.ifBlank { defaultQuestion }, drafts)
        text = ""
        notice = null
    }
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)) {
        notice?.let {
            Text(
                stringResource(it.messageRes, it.argument),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp).testTag("ai_attachment_notice"),
            )
        }
        AiModelCheckNotice(aiState, controller)
        if (drafts.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp)
                    .testTag("ai_draft_attachments"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                drafts.forEachIndexed { index, file -> AiAttachmentChip(file, onRemove = { controller.removeAttachment(index) }) }
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().testTag("ai_composer_box"),
        ) {
            Column {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().testTag("ai_input"),
                    placeholder = { Text(stringResource(R.string.ai_input_hint)) },
                    maxLines = 5,
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 2.dp, end = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AiAttachMenu(enabled = !aiState.sending && drafts.size < MAX_AI_ATTACHMENTS, picker)
                    // The pickers take what is left and give way first, so + and Send always fit.
                    AiComposerModelPickers(aiState, controller, Modifier.weight(1f))
                    if (!aiState.sending) {
                        VoiceDraftButton { words ->
                            text =
                                listOf(text, words).filter { it.isNotBlank() }.joinToString(" ")
                        }
                    }
                    AiSendOrStop(aiState.sending, canSend, onStop = controller::stop, onSend = send)
                }
            }
        }
    }
}

/**
 * While the question waits for its answer, Send turns into Stop with a quick scale and fade. Send fills with the
 * theme's colour once there is something to send (owner ask 2026-12-18).
 */
@Composable
private fun AiSendOrStop(
    sending: Boolean,
    canSend: Boolean,
    onStop: () -> Unit,
    onSend: () -> Unit,
) {
    AnimatedContent(
        targetState = sending,
        transitionSpec = {
            (fadeIn(tween(Motion.FADE_MS)) + scaleIn(Motion.pop(), initialScale = SEND_MORPH_SCALE)) togetherWith
                (fadeOut(tween(Motion.FADE_QUICK_MS)) + scaleOut(tween(Motion.FADE_QUICK_MS), targetScale = SEND_MORPH_SCALE))
        },
        contentAlignment = Alignment.Center,
        label = "ai send or stop",
    ) { waiting ->
        if (waiting) {
            IconButton(onClick = onStop, modifier = Modifier.testTag("ai_stop_button")) {
                Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.ai_stop))
            }
        } else {
            val fill by animateColorAsState(
                if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                tween(Motion.FADE_MS),
                label = "ai send fill",
            )
            val tint by animateColorAsState(
                if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                tween(Motion.FADE_MS),
                label = "ai send tint",
            )
            IconButton(
                onClick = onSend,
                enabled = canSend,
                colors =
                    IconButtonDefaults.iconButtonColors(
                        containerColor = fill,
                        contentColor = tint,
                        disabledContainerColor = fill,
                        disabledContentColor = tint,
                    ),
                modifier = Modifier.testTag("ai_send_button"),
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.ai_send))
            }
        }
    }
}

private class AiAttachmentPicker(
    val pickPhotos: () -> Unit,
    val pickFiles: () -> Unit,
)

/** The system photo picker and file picker; what they return is read off the main thread, then added. */
@Composable
private fun rememberAiAttachmentPicker(
    controller: AiAssistantController,
    onNotice: (AiAttachmentNotice?) -> Unit,
): AiAttachmentPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = remember(context) { AiAttachmentReader(context.contentResolver) }
    val add: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            onNotice(null)
            scope.launch {
                val reads = withContext(Dispatchers.IO) { uris.map(reader::read) }
                val allFit = controller.addAttachments(reads.filterIsInstance<AiAttachmentRead.Added>().map { it.attachment })
                onNotice(aiAttachmentNotice(reads, allFit))
            }
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_AI_ATTACHMENTS), add)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), add)
    return AiAttachmentPicker(
        pickPhotos = {
            launchSafely { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        },
        pickFiles = { launchSafely { files.launch(arrayOf("*/*")) } },
    )
}

/** A phone without a file picker app cannot attach anything, but must not crash. */
private inline fun launchSafely(launch: () -> Unit) {
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun AiAttachMenu(
    enabled: Boolean,
    picker: AiAttachmentPicker,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.testTag("ai_attach_button")) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.ai_attach))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ai_attach_photo)) },
                onClick = {
                    open = false
                    picker.pickPhotos()
                },
                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                modifier = Modifier.testTag("ai_attach_photo"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ai_attach_file)) },
                onClick = {
                    open = false
                    picker.pickFiles()
                },
                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                modifier = Modifier.testTag("ai_attach_file"),
            )
        }
    }
}

/**
 * A picture or file: a small picture or an icon, then its name. With [onRemove] it is a chosen
 * file under the chat box; without, it sits in a sent message.
 */
@Composable
internal fun AiAttachmentChip(
    attachment: AiAttachment,
    onRemove: (() -> Unit)?,
) {
    val draft = onRemove != null
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (draft) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
        border = if (draft) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("ai_attachment"),
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = if (draft) 0.dp else 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val picture = rememberAiThumbnail(attachment)
            if (picture != null) {
                Image(
                    picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(ThumbnailSize).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Icon(attachment.kind.icon(), contentDescription = null, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                attachment.name,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = AttachmentNameMaxWidth),
            )
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp).testTag("ai_attachment_remove")) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.ai_attachment_remove, attachment.name),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun AiAttachmentKind.icon(): ImageVector =
    when (this) {
        AiAttachmentKind.PICTURE -> Icons.Default.Image
        AiAttachmentKind.PDF -> Icons.Default.PictureAsPdf
        AiAttachmentKind.TEXT -> Icons.Default.Description
    }

/** The picture, small, decoded off the main thread; null for files and for pictures no longer kept. */
@Composable
private fun rememberAiThumbnail(attachment: AiAttachment): ImageBitmap? {
    val sizePx = with(LocalDensity.current) { ThumbnailSize.roundToPx() }
    val thumbnail by produceState<ImageBitmap?>(null, attachment.data, sizePx) {
        if (attachment.kind == AiAttachmentKind.PICTURE && attachment.available) {
            value = withContext(Dispatchers.Default) { aiPictureThumbnail(attachment.data, sizePx)?.asImageBitmap() }
        }
    }
    return thumbnail
}
