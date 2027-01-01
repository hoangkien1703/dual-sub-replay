package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import androidx.compose.ui.geometry.Rect as BarRect

internal data class WebWord(
    val text: String,
    val line: String,
    val language: String,
    val translated: Boolean,
    val x: Float,
    val y: Float,
    val bounds: BarRect? = null,
    /** The bar is back for a selection it already showed, so it stays quiet. */
    val again: Boolean = false,
    /** Prose around the text, only to tell its language. It never leaves the phone. */
    val nearby: String = "",
) {
    /** A number can be a code or an account, so it is only spoken (maybe by an online voice) when the speaker is tapped. */
    val automaticLookup: Boolean
        get() = text.none(Char::isDigit)

    val speaksItself: Boolean
        get() = automaticLookup && !again && WEB_WORD.matches(text)
}

internal fun parseWebWord(
    json: String,
    x: Float,
    y: Float,
    phrase: Boolean,
): WebWord? {
    if (json.length > 12000) return null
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
        nearby = result.optString("near").take(700),
    )
}

/** How long a scroll must rest before the bar returns to a selection. */
private const val SETTLE_MS = 300L

private val WEB_WORD = Regex("""[\p{L}\p{M}\p{N}'’-]{1,64}""")

/** The existing Explore WebView. Observe genuine taps without consuming site gestures or exposing speech through the bridge. */
@SuppressLint("ViewConstructor")
internal class ReadingWebView(
    context: Context,
) : WebView(context) {
    var word by mutableStateOf<WebWord?>(null)
        private set
    private var selection: ReadingSelection? = null
    private var touching = false
    private var revision = 0L
    private var downRevision = 0L

    /** The text the bar last showed for a long press, until the next long press. */
    private var shown: String? = null
    private val settle = Runnable { selection?.settle() }
    private val taps =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    resetBar()
                    downRevision = revision
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    shown = null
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
        if (event.actionMasked == MotionEvent.ACTION_DOWN) touching = true
        taps.onTouchEvent(event)
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            selection?.release()
            settleSoon()
        }
        return handled
    }

    /**
     * A scroll or a touch on the page hides the bar, but Android keeps the text selected and asks
     * for no new menu. Without this the selection would be left with handles and no controls.
     */
    private fun settleSoon() {
        removeCallbacks(settle)
        if (selection != null) postDelayed(settle, SETTLE_MS)
    }

    fun clearWord() {
        selection?.finish()
        resetBar()
    }

    private fun resetBar() {
        revision++
        val previous = word ?: return
        word = null
        if (previous.bounds == null) evaluateJavascript(CLEAR_WEB_WORD, null)
    }

    override fun onScrollChanged(
        l: Int,
        t: Int,
        oldl: Int,
        oldt: Int,
    ) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (l != oldl || t != oldt) {
            resetBar()
            settleSoon()
        }
    }

    private fun query(
        point: String?,
        x: Float,
        y: Float,
        found: (WebWord?) -> Unit,
    ) {
        val current = revision
        val page = url ?: return found(null)
        val args = point ?: "null,null"
        evaluateJavascript("window.__linamiTextHit?.($args)") { response ->
            if (current == revision && isAttachedToWindow && url == page) {
                found(parseWebWord(response.orEmpty(), x, y, point == null))
            }
        }
    }

    override fun startActionMode(
        callback: ActionMode.Callback,
        type: Int,
    ): ActionMode? {
        resetBar()
        if (type != ActionMode.TYPE_FLOATING || onCheckIsTextEditor()) return super.startActionMode(callback, type)
        return super.startActionMode(ReadingSelection(callback), type)
    }

    /** Selects the whole page through Android's own action, which only a long press has. */
    fun selectPage() {
        val current = selection
        resetBar()
        current?.selectAll()
    }

    /**
     * WebView owns the selection, handles and native actions. Chromium moves the content rect
     * during a handle drag and prepares a fresh menu on release. Only preparation or finger-up
     * may request a lookup. A pause midway through a drag must never speak the partial selection.
     */
    private inner class ReadingSelection(
        val delegate: ActionMode.Callback,
    ) : ActionMode.Callback2() {
        private lateinit var mode: ActionMode
        private val bounds = Rect()
        private var nativeMenu = false
        private var pending = false

        override fun onCreateActionMode(
            mode: ActionMode,
            menu: Menu,
        ): Boolean {
            if (!delegate.onCreateActionMode(mode, menu)) return false
            this.mode = mode
            selection = this
            return true
        }

        override fun onPrepareActionMode(
            mode: ActionMode,
            menu: Menu,
        ): Boolean {
            val changed = delegate.onPrepareActionMode(mode, menu)
            nativeMenu = onCheckIsTextEditor() || menu.findItem(android.R.id.paste) != null || menu.findItem(android.R.id.cut) != null
            pending = !nativeMenu
            bounds.setEmpty()
            if (pending) post { release() }
            return changed
        }

        fun release() {
            if (!pending || touching || selection !== this) return
            // Stays pending until the page answers. A scroll meanwhile drops the answer and settle() asks again.
            query(null, bounds.exactCenterX(), bounds.exactCenterY()) { hit ->
                if (!pending || selection !== this) return@query
                pending = false
                if (hit == null || bounds.isEmpty) showNativeMenu() else show(hit)
            }
        }

        /** Shows the bar again once the page rests, only for the text it already showed: never for half a drag. */
        fun settle() {
            if (nativeMenu || touching || selection !== this) return
            mode.invalidateContentRect()
            if (pending) return release()
            if (word != null || !bounds.intersects(0, 0, width, height)) return
            query(null, bounds.exactCenterX(), bounds.exactCenterY()) { hit ->
                if (hit != null && hit.text == shown && selection === this && word == null) show(hit)
            }
        }

        private fun show(hit: WebWord) {
            val place = BarRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
            // Android can prepare its menu twice for one selection. A new word here would close an open list.
            if (word?.text == hit.text && word?.bounds == place) return
            word = hit.copy(bounds = place, again = hit.text == shown)
            shown = hit.text
        }

        private fun showNativeMenu() {
            nativeMenu = true
            mode.invalidateContentRect()
        }

        override fun onGetContentRect(
            mode: ActionMode,
            view: View,
            outRect: Rect,
        ) {
            if (delegate is ActionMode.Callback2) {
                delegate.onGetContentRect(mode, view, outRect)
            } else {
                super.onGetContentRect(mode, view, outRect)
            }
            if (nativeMenu) return
            if (!bounds.isEmpty && bounds != outRect) {
                resetBar()
                settleSoon()
            }
            bounds.set(outRect)
            // Android hides a floating toolbar outside its originating view. Keep the menu
            // intact so unsupported selections can immediately use the real controls.
            outRect.set(-2, -2, -1, -1)
        }

        fun selectAll(): Boolean {
            val menu = mode.menu
            val label = context.getString(android.R.string.selectAll)
            val item =
                (0 until menu.size()).map(menu::getItem).firstOrNull {
                    it.itemId == android.R.id.selectAll || it.title?.toString().equals(label, ignoreCase = true)
                } ?: return false
            showNativeMenu()
            return delegate.onActionItemClicked(mode, item)
        }

        fun finish() = mode.finish()

        override fun onActionItemClicked(
            mode: ActionMode,
            item: MenuItem,
        ) = delegate.onActionItemClicked(mode, item)

        override fun onDestroyActionMode(mode: ActionMode) {
            if (selection === this) {
                selection = null
                removeCallbacks(settle)
                resetBar()
            }
            delegate.onDestroyActionMode(mode)
        }
    }
}

private fun Context.shareSelection(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // The selection remains available for Copy.
    }
}

@Composable
internal fun WebTextSelection(
    view: ReadingWebView,
    session: WebBrowserSession,
) {
    val controller = rememberPhraseSelection()
    // The bar leaves and returns as the page scrolls. Its last meaning stays, so the text isn't sent again.
    val known = remember { arrayOfNulls<Pair<List<String>, String>>(1) }
    val word = view.word ?: return
    BackHandler { view.clearWord() }
    key(word, session.readerSource, session.readerTarget) {
        val selected = remember { session.articleSelection(word.text, word.line, word.language, word.translated, word.nearby) }
        val language = selected.wordLanguage
        val halfLine = with(LocalDensity.current) { 16.dp.toPx() }
        LaunchedEffect(word) { controller.actions.selectIn(word.text, language, word.speaksItself) }
        PageWordBar(
            word = selected,
            bounds = word.bounds ?: BarRect(word.x, word.y - halfLine, word.x, word.y + halfLine),
            actions = controller.actions,
            translate =
                if (word.automaticLookup) {
                    {
                        val asked = listOf(language, selected.meaningLanguage, word.text)
                        known[0]?.takeIf { it.first == asked }?.second
                            ?: session.actions.translateText(language, selected.meaningLanguage, word.text).also {
                                if (it.isNotBlank()) known[0] = asked to it
                            }
                    }
                } else {
                    null
                },
            share = { view.context.shareSelection(word.text) },
            selectAll = if (word.bounds != null) view::selectPage else null,
            close = view::clearWord,
        ) {
            view.clearWord()
            session.actions.selectWord(selected)
        }
    }
}
