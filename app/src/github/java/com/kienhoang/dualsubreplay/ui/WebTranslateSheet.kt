package com.kienhoang.dualsubreplay.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton

/** Settings are tentative while the sheet is open. Only Translate can opt a site into translation. */
internal class PageTranslationDraft(
    session: WebBrowserSession,
    val host: String?,
) {
    var source by mutableStateOf(session.readerSource)
    var target by mutableStateOf(session.readerTarget)
    var mode by mutableIntStateOf(session.readerMode)
    var scale by mutableIntStateOf(session.readerScale)
    var automatic by mutableStateOf(host != null && session.autoHost == host)
    private var pickedSource = false

    fun choose(
        from: Boolean,
        code: String,
    ) {
        if (from) {
            pickedSource = true
            source = code
        } else {
            target = code
        }
    }

    fun swap() {
        val old = source
        choose(true, target)
        target = old
    }

    fun useLanguages(session: WebBrowserSession) {
        if (pickedSource) session.chooseSourceLanguage(source)
        if (target != session.readerTarget) session.chooseTargetLanguage(target)
    }

    fun applyTo(session: WebBrowserSession) {
        useLanguages(session)
        session.readerMode = mode
        session.readerScale = scale
        if (host != null && (automatic || session.autoHost == host)) session.autoHost = host.takeIf { automatic }
        session.setBilingualRead(true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebTranslateSheet(
    session: WebBrowserSession,
    host: String?,
    onSelection: () -> Unit,
    dismiss: () -> Unit,
) {
    val draft = remember(session, host) { PageTranslationDraft(session, host) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("web_browser_translate_popup"),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Translate, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.web_menu_translate_page),
                    Modifier.weight(1f).padding(start = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                CloseIconButton(dismiss, tag = "web_browser_translate_close")
            }
            PageLanguages(draft)
            Column(Modifier.selectableGroup().padding(top = 12.dp)) {
                ReadingModeRow(
                    draft,
                    0,
                    Icons.Default.ViewDay,
                    R.string.web_browser_bilingual_read,
                    stringResource(R.string.reader_both_hint),
                )
                ReadingModeRow(
                    draft,
                    1,
                    Icons.AutoMirrored.Filled.Subject,
                    R.string.reader_only,
                    stringResource(R.string.reader_only_hint, languageDisplayName(draft.target, currentInterfaceLocale())),
                )
                ReadingModeRow(draft, 2, Icons.Default.TextFields, R.string.reader_clean, stringResource(R.string.reader_clean_hint))
            }
            if (draft.mode == 2) {
                val size = stringResource(R.string.novel_size)
                Slider(
                    value = draft.scale.toFloat(),
                    onValueChange = { draft.scale = it.toInt() },
                    valueRange = 85f..160f,
                    modifier = Modifier.semantics { contentDescription = size }.testTag("reader_scale"),
                )
            }
            if (host != null) SiteTranslationSwitch(draft, host)
            if (session.readerStatus != 0) {
                Text(
                    stringResource(session.readerStatus),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TranslateButtons(session, draft, dismiss)
            HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 6.dp))
            ReadingTools(session, draft, onSelection, dismiss)
        }
    }
}

@Composable
private fun PageLanguages(draft: PageTranslationDraft) {
    var pickingSource by remember { mutableStateOf<Boolean?>(null) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        LanguageButton(draft.source, "web_browser_translate_source") { pickingSource = true }
        IconButton(onClick = draft::swap, modifier = Modifier.testTag("reader_swap")) {
            val swap = stringResource(R.string.reader_swap)
            Column(Modifier.semantics { contentDescription = swap }, verticalArrangement = Arrangement.spacedBy((-6).dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        LanguageButton(draft.target, "web_browser_translate_target") { pickingSource = false }
    }
    pickingSource?.let { from ->
        WebTranslateLanguageDialog(
            pickingSource = from,
            selectedCode = if (from) draft.source else draft.target,
            onSelect = {
                draft.choose(from, it)
                pickingSource = null
            },
            onDismiss = { pickingSource = null },
        )
    }
}

@Composable
private fun RowScope.LanguageButton(
    code: String,
    tag: String,
    pick: () -> Unit,
) {
    OutlinedButton(
        onClick = pick,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Text(
            languageDisplayName(code, currentInterfaceLocale()),
            Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp))
    }
}

@Composable
private fun ReadingModeRow(
    draft: PageTranslationDraft,
    index: Int,
    icon: ImageVector,
    label: Int,
    hint: String,
) {
    val colors = MaterialTheme.colorScheme
    val active = draft.mode == index
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .then(
                if (active) {
                    Modifier
                        .background(
                            colors.primary.copy(alpha = 0.1f),
                        ).border(1.dp, colors.primary.copy(alpha = 0.55f), shape)
                } else {
                    Modifier
                },
            ).selectable(active, role = Role.RadioButton, onClick = { draft.mode = index })
            .testTag("reader_mode_$index")
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = colors.primary)
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(label), Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleSmall)
                if (index == 0) {
                    Text(
                        stringResource(R.string.ai_provider_recommended),
                        Modifier
                            .align(
                                Alignment.CenterVertically,
                            ).background(
                                colors.tertiaryContainer,
                                RoundedCornerShape(6.dp),
                            ).padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("reader_recommended"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onTertiaryContainer,
                    )
                }
            }
            Text(hint, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (active) {
            Icon(
                Icons.Default.Check,
                null,
                Modifier.size(20.dp).background(colors.primary, CircleShape).padding(2.dp),
                tint = colors.onPrimary,
            )
        } else {
            Spacer(Modifier.size(20.dp).border(1.dp, colors.outline, CircleShape))
        }
    }
}

@Composable
private fun SiteTranslationSwitch(
    draft: PageTranslationDraft,
    host: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(draft.automatic, role = Role.Switch, onValueChange = { draft.automatic = it })
            .testTag("reader_auto")
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.reader_auto_site), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.reader_auto, host),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = draft.automatic, onCheckedChange = null)
    }
}

@Composable
private fun TranslateButtons(
    session: WebBrowserSession,
    draft: PageTranslationDraft,
    dismiss: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (session.bilingualReadEnabled) {
            OutlinedButton(
                onClick = {
                    session.setBilingualRead(false)
                    if (session.autoHost == draft.host) session.autoHost = null
                    dismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("web_browser_translate_off"),
            ) { Text(stringResource(R.string.ai_action_off)) }
        }
        Button(
            onClick = {
                draft.applyTo(session)
                dismiss()
            },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("web_browser_translate_on"),
        ) { Text(stringResource(if (session.bilingualReadEnabled) R.string.ai_action_apply else R.string.practice_translate)) }
    }
}

@Composable
private fun ReadingTools(
    session: WebBrowserSession,
    draft: PageTranslationDraft,
    onSelection: () -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    var more by remember { mutableStateOf(false) }

    fun open(source: NovelSource) {
        draft.useLanguages(session)
        session.setBilingualRead(false)
        session.novel.options.mode = NovelMode.ORIGINAL
        session.novel.source = source
        dismiss()
    }

    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content") open(NovelSource(NovelKind.FILE, uri))
        }
    Row(Modifier.fillMaxWidth()) {
        ToolButton(Icons.AutoMirrored.Filled.MenuBook, R.string.novel_reader, "novel_open", Modifier.weight(1f)) {
            open(NovelSource(NovelKind.PAGE))
        }
        ToolButton(Icons.Default.Screenshot, R.string.reader_scan, "reader_scan", Modifier.weight(1f), R.string.novel_screen) {
            open(NovelSource(NovelKind.SCREEN))
        }
        ToolButton(Icons.Default.Description, R.string.reader_file, "reader_file", Modifier.weight(1f), R.string.novel_file) {
            pick.launch(arrayOf("text/plain", "application/epub+zip", "application/pdf", "image/*"))
        }
        Box(Modifier.weight(1f)) {
            ToolButton(Icons.Default.MoreHoriz, R.string.ai_menu_more, "reader_more", Modifier.fillMaxWidth()) { more = true }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reader_selection)) },
                    leadingIcon = { Icon(Icons.Default.Translate, null) },
                    onClick = {
                        draft.useLanguages(session)
                        onSelection()
                        dismiss()
                    },
                    modifier = Modifier.testTag("reader_selection"),
                )
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(stringResource(R.string.novel_micts))
                            Text(
                                stringResource(R.string.reader_optional_app),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                    onClick = {
                        dismiss()
                        launchMiCTS(context)
                    },
                    modifier = Modifier.testTag("reader_micts"),
                )
            }
        }
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: Int,
    tag: String,
    modifier: Modifier,
    spokenLabel: Int = label,
    onClick: () -> Unit,
) {
    val description = stringResource(spokenLabel)
    TextButton(
        onClick = onClick,
        modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(2.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(
                stringResource(label),
                modifier = Modifier.clearAndSetSemantics { contentDescription = description },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun launchMiCTS(context: Context) {
    val launched =
        listOf("com.parallelc.micts", "com.parallelc.micts.preview2").any { name ->
            runCatching {
                context.startActivity(Intent.makeMainActivity(ComponentName(name, "com.parallelc.micts.ui.activity.MainActivity")))
            }.isSuccess
        }
    if (!launched) Toast.makeText(context, R.string.novel_micts_missing, Toast.LENGTH_SHORT).show()
}
