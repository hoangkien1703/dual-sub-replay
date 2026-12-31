package com.kienhoang.dualsubreplay.ui

import android.content.ComponentName
import android.content.Intent
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal class NovelController {
    var source by mutableStateOf<NovelSource?>(null)
    var pending: String? = null
    val options = NovelOptions()
    val positions = linkedMapOf<String, Int>()
    val languages = mutableMapOf<String, Pair<String, String>>()
    var host: String? = null
    var onDevice = false

    fun rememberLanguages(
        from: String,
        to: String,
    ) {
        host?.let { languages[it] = from to to }
    }

    fun navigate() {
        host = null
        if (source?.kind != NovelKind.FILE) source = null
    }

    fun ready(url: String) {
        if (url == pending) source = NovelSource(NovelKind.PAGE)
        pending = null
    }
}

@Composable
internal fun NovelActions(
    view: WebView,
    session: WebBrowserSession,
    dismiss: () -> Unit,
) {
    val controller = session.novel

    fun open(source: NovelSource) {
        dismiss()
        session.setBilingualRead(false)
        controller.options.mode = NovelMode.ORIGINAL
        controller.source = source
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content") open(NovelSource(NovelKind.FILE, uri))
        }
    TextButton(onClick = {
        open(NovelSource(NovelKind.PAGE))
    }, modifier = Modifier.testTag("novel_open")) { Text(stringResource(R.string.novel_reader)) }
    TextButton(onClick = { open(NovelSource(NovelKind.SCREEN)) }) { Text(stringResource(R.string.novel_screen)) }
    TextButton(onClick = {
        pick.launch(arrayOf("text/plain", "application/epub+zip", "application/pdf", "image/*"))
    }) { Text(stringResource(R.string.novel_file)) }
    TextButton(onClick = {
        dismiss()
        val context = view.context
        val launched =
            listOf("com.parallelc.micts", "com.parallelc.micts.preview2").any { name ->
                runCatching {
                    context.startActivity(Intent.makeMainActivity(ComponentName(name, "com.parallelc.micts.ui.activity.MainActivity")))
                }.isSuccess
            }
        if (!launched) Toast.makeText(context, R.string.novel_micts_missing, Toast.LENGTH_SHORT).show()
    }) { Text(stringResource(R.string.novel_micts)) }
}

@Composable
internal fun NovelHost(
    session: WebBrowserSession,
    view: WebView,
) {
    val controller = session.novel
    val source = controller.source ?: return
    val url = remember(source) { view.url.orEmpty() }
    val key = source.uri?.toString() ?: url
    val options = controller.options
    val title = view.title?.takeIf { source.uri == null && it.isNotBlank() } ?: stringResource(R.string.novel_reader)
    FullScreenPage(onDismiss = { controller.source = null }) { close ->
        key(source, url) {
            var page by remember { mutableStateOf<NovelPage?>(null) }
            var error by remember { mutableIntStateOf(0) }
            var attempt by remember { mutableIntStateOf(0) }

            LaunchedEffect(attempt) {
                error = 0
                try {
                    delay(180)
                    val loaded = loadNovel(view, url, source, session.readerSource)
                    if (source.kind == NovelKind.PAGE) session.adoptPageLanguage(loaded.book.language)
                    if (loaded.book.rows.isEmpty() && loaded.bitmap == null) error = R.string.reader_empty else page = loaded
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    error = R.string.novel_failed
                }
            }
            Surface(Modifier.fillMaxSize()) {
                val loaded = page
                if (loaded == null) {
                    Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CloseIconButton(close, Modifier.align(Alignment.End))
                        if (error == 0) {
                            CircularProgressIndicator()
                        } else {
                            Text(stringResource(error))
                            TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.ai_retry)) }
                            if (source.kind == NovelKind.PAGE) {
                                TextButton(onClick = { controller.source = NovelSource(NovelKind.SCREEN) }) {
                                    Text(stringResource(R.string.novel_screen))
                                }
                            }
                        }
                    }
                } else {
                    val study = remember { NovelStudy(session, options) }
                    val book = loaded.book
                    val start = controller.positions[key] ?: ExplorePlaces.readerPosition(view.context, key, book.start)

                    val previous = controller.turn(view, source, loaded, -1)
                    val next = controller.turn(view, source, loaded, 1)
                    val heading = if (loaded.pages > 1) "${source.page + 1} / ${loaded.pages} · $title" else title
                    if (book.rows.isEmpty()) {
                        BlankScan(loaded, study, previous, next, close)
                    } else {
                        NovelReader(loaded, study, heading, if (loaded.bitmap == null) start else 0, { row ->
                            if (loaded.bitmap == null) {
                                if (controller.positions.size >= 64) controller.positions.remove(controller.positions.keys.first())
                                controller.positions[key] = row
                                ExplorePlaces.saveReaderPosition(view.context, key, row)
                            }
                        }, previous, next, close)
                    }
                }
            }
        }
    }
}

/** Continue a scan one viewport at a time, after a deliberate tap. Do not run a capture loop. */
private fun NovelController.turn(
    view: WebView,
    current: NovelSource,
    page: NovelPage,
    offset: Int,
): (() -> Unit)? {
    if (current.kind == NovelKind.SCREEN) {
        if (!view.canScrollVertically(offset)) return null
        return {
            view.scrollBy(0, offset * view.height * 9 / 10)
            source = current.copy(page = current.page + offset)
        }
    }
    val link = if (offset < 0) page.book.previous else page.book.next
    if (link != null) {
        return {
            pending = link
            source = null
            view.loadUrl(link)
        }
    }
    if (current.page + offset !in 0 until page.pages) return null
    return { source = current.copy(page = current.page + offset) }
}

@Composable
private fun BlankScan(
    page: NovelPage,
    study: NovelStudy,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    close: () -> Unit,
) {
    Column(Modifier.safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = previous != null, onClick = { previous?.invoke() }) { Text(stringResource(R.string.novel_previous)) }
            TextButton(enabled = next != null, onClick = { next?.invoke() }) { Text(stringResource(R.string.dictation_next)) }
            Spacer(Modifier.weight(1f))
            CloseIconButton(close)
        }
        Text(stringResource(R.string.reader_empty))
        NovelImage(page, study)
    }
}
