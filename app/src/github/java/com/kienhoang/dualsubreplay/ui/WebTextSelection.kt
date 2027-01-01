package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.ActionMode
import android.view.GestureDetector
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import com.kienhoang.dualsubreplay.R
import org.json.JSONObject

internal data class WebWord(
    val text: String,
    val line: String,
    val language: String,
    val translated: Boolean,
    val x: Float,
    val y: Float,
) {
    /** A number can be a code or an account, so it is only spoken (maybe by an online voice) when the speaker is tapped. */
    val speaksItself: Boolean
        get() = text.none(Char::isDigit)
}

internal fun parseWebWord(
    json: String,
    x: Float,
    y: Float,
    phrase: Boolean,
): WebWord? {
    if (json.length > 6000) return null
    val result = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val text = result.optString("text").trim()
    if (text.isBlank() || text.length > 400 || (!phrase && !WEB_WORD.matches(text))) return null
    return WebWord(
        text,
        result.optString("line").take(400).ifBlank {
            text
        },
        result.optString("lang").take(32),
        result.optBoolean("translated"),
        x,
        y,
    )
}

private val WEB_WORD = Regex("""[\p{L}\p{M}\p{N}'’-]{1,64}""")

/** The existing Explore WebView. Observe genuine taps without consuming site gestures or exposing speech through the bridge. */
@SuppressLint("ViewConstructor")
internal class ReadingWebView(
    context: Context,
) : WebView(context) {
    var word by mutableStateOf<WebWord?>(null)
        private set
    var saySelection: ((WebWord) -> Unit)? = null
    private var revision = 0L
    private var downRevision = 0L
    private val taps =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    clearWord()
                    downRevision = revision
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (downRevision != revision || !isAttachedToWindow || !hasWindowFocus() || width <= 0 || height <= 0) return false
                    val x = e.x
                    val y = e.y
                    val point = "${x / width},${y / height}"
                    query(point, x, y) { word = it }
                    return false
                }
            },
        )

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        taps.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    fun clearWord() {
        revision++
        if (word == null) return
        word = null
        evaluateJavascript(CLEAR_WEB_WORD, null)
    }

    override fun onScrollChanged(
        l: Int,
        t: Int,
        oldl: Int,
        oldt: Int,
    ) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (l != oldl || t != oldt) clearWord()
    }

    private fun query(
        point: String?,
        x: Float,
        y: Float,
        found: (WebWord) -> Unit,
    ) {
        val current = revision
        val page = url ?: return
        val args = point ?: "null,null"
        evaluateJavascript("window.__linamiTextHit?.($args)") { response ->
            if (current == revision && isAttachedToWindow && url == page) {
                parseWebWord(response.orEmpty(), x, y, point == null)?.let(found)
            }
        }
    }

    override fun startActionMode(
        callback: ActionMode.Callback,
        type: Int,
    ): ActionMode? {
        clearWord()
        if (type != ActionMode.TYPE_FLOATING || onCheckIsTextEditor()) return super.startActionMode(callback, type)
        val wrapper =
            PronounceSelection(callback) { mode ->
                query(null, 0f, 0f) { selected ->
                    saySelection?.invoke(selected)
                    mode.finish()
                }
            }
        return super.startActionMode(wrapper, type)
    }
}

/** Preserve WebView's native handles, copy and system actions, including their positioning. */
private class PronounceSelection(
    val delegate: ActionMode.Callback,
    val speak: (ActionMode) -> Unit,
) : ActionMode.Callback2() {
    private val pronounceId = View.generateViewId()

    override fun onCreateActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        if (!delegate.onCreateActionMode(mode, menu)) return false
        addSpeech(menu)
        return true
    }

    override fun onPrepareActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        val changed = delegate.onPrepareActionMode(mode, menu)
        addSpeech(menu)
        return changed
    }

    private fun addSpeech(menu: Menu) {
        // Chromium versions can use their own ID for Copy. Do not require android.R.id.copy.
        if (menu.size() > 0 && menu.findItem(android.R.id.paste) == null &&
            menu.findItem(android.R.id.cut) == null && menu.findItem(pronounceId) == null
        ) {
            menu.add(Menu.NONE, pronounceId, Menu.NONE, R.string.practice_pronounce)
        }
    }

    override fun onActionItemClicked(
        mode: ActionMode,
        item: MenuItem,
    ): Boolean {
        if (item.itemId != pronounceId) return delegate.onActionItemClicked(mode, item)
        speak(mode)
        return true
    }

    override fun onGetContentRect(
        mode: ActionMode,
        view: View,
        outRect: Rect,
    ) {
        if (delegate is ActionMode.Callback2) {
            delegate.onGetContentRect(
                mode,
                view,
                outRect,
            )
        } else {
            super.onGetContentRect(mode, view, outRect)
        }
    }

    override fun onDestroyActionMode(mode: ActionMode) = delegate.onDestroyActionMode(mode)
}

@Composable
internal fun WebTextSelection(
    view: ReadingWebView,
    session: WebBrowserSession,
) {
    val controller = rememberPhraseSelection()
    DisposableEffect(view, controller) {
        view.saySelection = { hit -> controller.actions.pronounceIn(hit.text, session.languageFor(hit)) }
        onDispose { view.saySelection = null }
    }
    val word = view.word ?: return
    BackHandler { view.clearWord() }
    key(word) {
        val language = session.languageFor(word)
        LaunchedEffect(word) { controller.actions.selectIn(word.text, language, word.speaksItself) }
        PageWordBar(word.text, language, word.x, word.y, controller.actions, view::clearWord) {
            view.clearWord()
            session.onArticleWordTap(word.text, word.line, word.language, word.translated)
        }
    }
}

private fun WebBrowserSession.languageFor(hit: WebWord): String {
    if (hit.translated) return readerTarget
    return resolvedReaderLanguage(hit.language)
}
