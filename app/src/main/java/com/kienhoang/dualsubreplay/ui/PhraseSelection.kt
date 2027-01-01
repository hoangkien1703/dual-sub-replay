package com.kienhoang.dualsubreplay.ui

import android.content.ClipData
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.JapaneseDictionaryStatus
import com.kienhoang.dualsubreplay.data.JapaneseMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.RubyGuide
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.knownWordKey
import com.kienhoang.dualsubreplay.data.knownWordLanguage
import com.kienhoang.dualsubreplay.data.learningSourceLanguage
import com.kienhoang.dualsubreplay.data.savedWordFrom
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** The selected words of one subtitle line: [owner] identifies the line, [words] the inclusive word range. */
internal data class PhraseSelection(
    val owner: Any,
    val words: IntRange,
)

/**
 * The selection after tapping word [tapped], as Android selects text: a tap selects that word, a
 * tap on another word moves the selection there, and a tap inside the selection clears it.
 */
internal fun nextPhraseRange(
    current: IntRange?,
    tapped: Int,
): IntRange? = if (current != null && tapped in current) null else tapped..tapped

/** Every word from [fixed] to [moving], whichever comes first: a drag or a handle moves [moving]. */
internal fun spanBetween(
    fixed: Int,
    moving: Int,
): IntRange = minOf(fixed, moving)..maxOf(fixed, moving)

/** The word holding character [index], or -1 when it falls between words. */
internal fun wordAt(
    tokens: List<AnalyzedToken>,
    index: Int,
): Int = tokens.indexOfFirst { index >= it.startIndex && index < it.endIndex }

/** The word holding character [index], or else the closest one (the earlier on a tie); -1 without words. */
internal fun nearestWord(
    tokens: List<AnalyzedToken>,
    index: Int,
): Int =
    tokens.indices.minByOrNull { i ->
        val token = tokens[i]
        when {
            index < token.startIndex -> token.startIndex - index
            index >= token.endIndex -> index - token.endIndex + 1
            else -> 0
        }
    } ?: -1

/**
 * What Copy puts on the clipboard for [words] of [tokens]: the text from the first to the last
 * word, plus the line's opening or closing punctuation ("¿", "?", "." and the like) when the
 * selection reaches that end of the line (lion737, discussion #81, 2026-11-10).
 */
internal fun copiedPhrase(
    text: String,
    tokens: List<AnalyzedToken>,
    words: IntRange,
): String {
    var start = tokens[words.first].startIndex
    var end = tokens[words.last].endIndex
    if (words.first == 0) while (start > 0 && text[start - 1] in OPENING_PUNCTUATION) start--
    if (words.last == tokens.lastIndex) while (end < text.length && text[end] in CLOSING_PUNCTUATION) end++
    return text.substring(start, end)
}

private const val OPENING_PUNCTUATION = "¿¡\"“„«‹'‘(（[「『"
private const val CLOSING_PUNCTUATION = ".?!…,;:\"”»›'’)）]」』。？！、"

/** The words tap-to-learn recognizes in a subtitle line, in text order. */
internal fun subtitleWordTokens(
    text: String,
    languageCode: String?,
    alignedOriginalTokens: List<AnalyzedToken>? = null,
): List<AnalyzedToken> =
    when {
        text.isBlank() -> emptyList()
        alignedOriginalTokens != null ->
            LanguageAwareTokenizer.alignAndTokenizeTranslation(text, alignedOriginalTokens, languageCode)
        else -> LanguageAwareTokenizer.tokenize(text, languageCode)
    }

/**
 * Builds the tap for [words] of [tokens]. A phrase keeps the exact text between its first and last
 * word, so languages written without spaces stay intact, and lists each word as a part.
 */
internal fun phraseTap(
    text: String,
    tokens: List<AnalyzedToken>,
    words: IntRange,
    segment: SubtitleSegment?,
    translated: Boolean,
    language: String? = null,
): WordTap {
    val parts = tokens.subList(words.first, words.last + 1)
    if (parts.size == 1) return WordTap(parts.single(), segment, translated, language = language)
    val start = parts.first().startIndex
    val end = parts.last().endIndex
    val readings = parts.mapNotNull { part -> part.reading?.takeIf { it.isNotBlank() } }
    val phrase =
        AnalyzedToken(
            text = text.substring(start, end),
            startIndex = start,
            endIndex = end,
            partOfSpeech = PartOfSpeech.OTHER,
            reading = readings.takeIf { it.size == parts.size }?.joinToString(" "),
        )
    return WordTap(phrase, segment, translated, parts, language)
}

/**
 * Where the action bar goes, in window pixels: centered over the selection and inside the window
 * horizontally, above the selection, or [belowGap] below it (clear of the handles) when there is
 * no room above [minTop], or when above it would cover [avoid] (the other line's lit-up words) and
 * it fits below, inside [windowHeight].
 */
internal fun phraseBarPosition(
    selection: IntRect,
    popupWidth: Int,
    popupHeight: Int,
    windowWidth: Int,
    minTop: Int,
    gap: Int,
    margin: Int,
    belowGap: Int = gap,
    avoid: IntRect? = null,
    windowHeight: Int = Int.MAX_VALUE,
): IntOffset {
    val centered = (selection.left + selection.right) / 2 - popupWidth / 2
    val maxX = windowWidth - popupWidth - margin
    val x = if (maxX < margin) (windowWidth - popupWidth) / 2 else centered.coerceIn(margin, maxX)
    val above = selection.top - gap - popupHeight
    val below = selection.bottom + belowGap
    val coversGlow = avoid != null && IntRect(x, above, x + popupWidth, above + popupHeight).overlaps(avoid)
    val fitsBelow = below.toLong() + popupHeight <= windowHeight
    val y = if (above >= minTop && !(coversGlow && fitsBelow)) above else below
    return IntOffset(x, y)
}

/**
 * Whether selecting [text] should speak it right away: a single word (not a phrase, not
 * punctuation) while the learner has "Pronounce tapped words" on.
 */
internal fun speaksOnSelect(
    text: String,
    singleWord: Boolean,
    autoPronounce: Boolean,
): Boolean = autoPronounce && singleWord && text.any(Char::isLetterOrDigit)

/** What the selection bar says while the Japanese dictionary is not ready, or null once it is. */
@StringRes
internal fun japaneseDictionaryNote(status: JapaneseDictionaryStatus): Int? =
    when (status) {
        JapaneseDictionaryStatus.DOWNLOADING -> R.string.practice_japanese_dictionary_downloading
        JapaneseDictionaryStatus.UNAVAILABLE -> R.string.practice_japanese_dictionary_unavailable
        else -> null
    }

/** Actions the app root supplies to every selectable subtitle line. */
internal class PhraseActions(
    val pause: () -> Unit = {},
    /** Plays the video again: a tap elsewhere closing a selection that paused it (lion737, #81, 2026-12-05). */
    val play: () -> Unit = {},
    /** True while the video plays, read when a selection starts. */
    val isPlaying: () -> Boolean = { false },
    /** Speaks the selection; [text] is what the speech engine reads, kana in place of kanji where known. */
    val pronounce: (text: String, translated: Boolean) -> Unit = { _, _ -> },
    /** Runs whenever the selected text changes, before any button is pressed, with the text to speak. */
    val select: (text: String, translated: Boolean, singleWord: Boolean) -> Unit = { _, _, _ -> },
    val stopSpeech: () -> Unit = {},
    val speechMessage: () -> String? = { null },
    val translate: (suspend (text: String, translated: Boolean) -> String)? = null,
    /** The selection's meaning in its sentence from the AI, while Meaning in this sentence (AI) is on; null while it is off. */
    val meaningInSentence: (suspend (WordTap) -> ContextMeaning)? = null,
    /** Show first: true puts the meaning in the sentence above the dictionary meaning. */
    val meaningInSentenceFirst: Boolean = true,
    /** Show first → Only the meaning in this sentence makes this false: no "Dictionary: …" line, none on the card. */
    val meaningWithDictionary: Boolean = true,
    /** Sends the selected text to the Google Translate app. */
    val openGoogleTranslate: (text: String) -> Unit = {},
    /** Opens the Dictionaries list for the selected text, in the language of its line (the third line has its own). */
    val openDictionaries: (text: String, translated: Boolean, lineLanguage: String?) -> Unit = { _, _, _ -> },
    /** Settings → Word learning → Pronunciation in the tap bar (off by default): a single word's reading shows in the bar. */
    val readingInBar: Boolean = false,
    /** Settings → Word learning → Word form in the tap bar (on by default): a word's dictionary form shows under its meaning. */
    val wordFormInBar: Boolean = DEFAULT_TAP_BAR_WORD_FORM,
    /** Settings → Word learning → Light up matching words (off by default): the other line's matching words glow. */
    val linkedWords: Boolean = false,
    /** Settings → Word learning → Tap bar buttons: the actions that show as icons in the bar. */
    val buttons: Set<TapBarButton> = TapBarButton.entries.filterTo(LinkedHashSet()) { it.inBarByDefault },
    /** Saves a selection with this meaning to Practice, for a game controller's L1; null where nothing can be saved. */
    val saveToPractice: (suspend (tap: WordTap, meaning: String) -> Unit)? = null,
    /** The card Add to Anki sends for a selection with this meaning; null hides Add to Anki. */
    val ankiCard: ((tap: WordTap, meaning: String) -> SavedWord)? = null,
    /** Counts an action picked from the ▾ list; true when that puts its icon in the bar from now on. */
    val pickedFromList: (TapBarButton) -> Boolean = { false },
    /**
     * [pronounce], [select] and [translate] for a line in a language of its own: the third subtitle
     * line (25kiuo, Discussion #81, 2026-11-21). Its words are read in [language] and translated into
     * the translation's language.
     */
    val pronounceIn: (text: String, language: String) -> Unit = { _, _ -> },
    val selectIn: (text: String, language: String, singleWord: Boolean) -> Unit = { _, _, _ -> },
    val translateFrom: (suspend (text: String, language: String) -> String)? = null,
    /** Google's other meanings of a word in the original, the translation or a line in [lineLanguage]; null shows none. */
    val otherMeanings: (suspend (word: String, translated: Boolean, lineLanguage: String?) -> List<String>)? = null,
    /**
     * Translate again with AI for the selected line's sentence, while Settings → Word learning →
     * Translate again with AI is on (off by default, owner pick 2026-11-26); null hides it.
     */
    val translateAgain: ((SubtitleSegment) -> Unit)? = null,
    /** Told true when a selection opens and false when it closes; the play modes wait meanwhile. */
    val holdPlayModes: (Boolean) -> Unit = {},
)

/** Holds the one selection shared by every subtitle line on screen. */
@Stable
internal class PhraseSelectionController(
    private val clockMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    var selection by mutableStateOf<PhraseSelection?>(null)
        private set
    var actions: PhraseActions = PhraseActions()

    /** True from a press on a subtitle line until the next press anywhere, so that press keeps the selection. */
    internal var pressedSubtitle = false

    /** True while the selection is open and its first word paused a playing video. */
    private var pausedPlayback = false

    /** When the selection asked the video to pause. */
    private var pausedAtMs = 0L

    /** The selection, as the other line of its subtitle reads it to light up the words that carry it. */
    var linked by mutableStateOf<LinkedTap?>(null)
        private set

    /** Where in the window the other line's words light up, and which line drew them; the bar keeps off them. */
    var glowBounds by mutableStateOf<Pair<Any, IntRect>?>(null)
        private set

    /** [owner]'s lit-up words are at [bounds] in the window, or it has none (null). */
    fun glowAt(
        owner: Any,
        bounds: IntRect?,
    ) {
        if (bounds != null) {
            glowBounds = owner to bounds
        } else if (glowBounds?.first === owner) {
            glowBounds = null
        }
    }

    /** The tap bar's answers for the selection, for [linked]. */
    var linkedMeanings by mutableStateOf<LinkedMeanings?>(null)
        private set

    /** Shares [tap], the selection of its line, with the other line of its subtitle. */
    fun share(tap: LinkedTap) {
        if (selection?.owner === tap.owner) linked = tap
    }

    /** Keeps the tap bar's [answer] for [phrase] of [owner]'s selection; an answer for another selection starts over. */
    fun answered(
        owner: Any,
        phrase: String,
        answer: String,
    ) {
        if (answer.isBlank() || selection?.owner !== owner) return
        val known = linkedMeanings?.takeIf { it.owner === owner && it.phrase == phrase }?.texts.orEmpty()
        if (answer !in known) linkedMeanings = LinkedMeanings(owner, phrase, known + answer)
    }

    /** The bar's answers for [tap], or none while they are for another selection. */
    fun meaningsFor(tap: LinkedTap): List<String> =
        linkedMeanings?.takeIf { it.owner === tap.owner && it.phrase == tap.phrase }?.texts.orEmpty()

    fun tap(
        owner: Any,
        word: Int,
    ) {
        val current = selection?.takeIf { it.owner === owner }?.words
        val next = nextPhraseRange(current, word)
        if (next == null) clear(owner) else select(owner, next)
    }

    /** Selects [words] of [owner]'s line, pausing the video for a new selection; true when it changed. */
    fun select(
        owner: Any,
        words: IntRange,
    ): Boolean {
        val current = selection
        if (current?.owner === owner && current.words == words) return false
        if (current?.owner !== owner) {
            // A word in another line keeps what the first one found: the video is already paused by then.
            if (current == null) pausedPlayback = actions.isPlaying()
            actions.pause()
            pausedAtMs = clockMs()
        }
        selection = PhraseSelection(owner, words)
        linked = null
        actions.holdPlayModes(true)
        return true
    }

    fun clear(owner: Any) {
        if (selection?.owner !== owner) return
        selection = null
        linked = null
        linkedMeanings = null
        glowBounds = null
        pausedPlayback = false
        actions.stopSpeech()
        actions.holdPlayModes(false)
    }

    /** Drops any selection, for example when the video starts playing again. */
    fun clearAll() {
        selection?.let { clear(it.owner) }
    }

    /**
     * The page reports the video playing: closes the selection. Right after a tap the report can be from before the
     * pause that tap asked for (the learner had only just pressed play), so it first waits for the page to say paused,
     * which cancels this call.
     */
    suspend fun videoPlays() {
        if (selection == null) return
        val wait = pausedAtMs + PAUSE_REPORT_MS - clockMs()
        if (wait > 0) {
            // It did play when the word was tapped, so closing the selection plays it on.
            pausedPlayback = true
            delay(wait)
        }
        clearAll()
    }

    /** Picks the next (+1) or previous (-1) word of the line on the video: a game controller's X / Y (lion737, #81, 2026-12-08). */
    var wordStepper: ((direction: Int) -> Unit)? = null

    fun stepWord(direction: Int) {
        wordStepper?.invoke(direction)
    }

    /** Acts on the picked word for a game controller's shoulder buttons; set by the tap bar while it shows. */
    var wordActions: ((ControllerWordAction) -> Unit)? = null

    fun wordAction(action: ControllerWordAction) {
        wordActions?.invoke(action)
    }

    /** A tap elsewhere or the bar's ✕: closes the selection, and plays on when the selection was what paused the video. */
    fun dismiss() {
        if (selection == null) return
        val resume = pausedPlayback
        clearAll()
        if (resume) actions.play()
    }
}

private const val NANOS_PER_MS = 1_000_000L

/** How long the page may take to report a pause the app asked for. */
private const val PAUSE_REPORT_MS = 1_000L

internal val LocalPhraseSelection = staticCompositionLocalOf<PhraseSelectionController?> { null }

/**
 * Clears the selection after a tap anywhere inside this element except on a subtitle line, as
 * tapping elsewhere does on Android. A scroll or drag keeps it. The handles and the action bar are
 * popups of their own, so taps on them never reach here.
 */
internal fun Modifier.clearPhraseSelectionOnTapElsewhere(controller: PhraseSelectionController): Modifier =
    pointerInput(controller) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // A subtitle line sets this again while it handles the same press, after this pass.
            controller.pressedSubtitle = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                if (change.changedToUpIgnoreConsumed()) {
                    if (!controller.pressedSubtitle) controller.dismiss()
                    break
                }
            }
        }
    }

/** The app's shared controller, or a local one where no host provides it (isolated UI tests). */
@Composable
internal fun rememberPhraseSelection(): PhraseSelectionController {
    val fallback = remember { PhraseSelectionController() }
    return LocalPhraseSelection.current ?: fallback
}

/** Connects the shared selection to the page video and the app's speech engine. */
@Composable
internal fun BindPhraseActions(
    state: DualSubUiState,
    webController: YouTubeWebController,
    pronouncer: WordPronouncer,
    translate: suspend (text: String, translated: Boolean) -> String,
    meaningInSentence: suspend (WordTap) -> ContextMeaning = { ContextMeaning.None },
    ankiCard: ((WordTap, String) -> SavedWord)? = null,
    translateFrom: (suspend (text: String, language: String) -> String)? = null,
    otherMeanings: (suspend (word: String, translated: Boolean, lineLanguage: String?) -> List<String>)? = null,
    translateAgain: (suspend (SubtitleSegment) -> TranslateAgainResult)? = null,
    saveToPractice: (suspend (WordTap, String) -> Unit)? = null,
) {
    val controller = LocalPhraseSelection.current ?: return
    val scope = rememberCoroutineScope()
    val source = learningSourceLanguage(state.resolvedSourceLanguage, state.sourcePreference)
    val target = state.targetLanguage
    // Playing the video again closes the bar; selecting pauses it, so this only fires on resume.
    LaunchedEffect(controller, state.playbackPaused) {
        if (!state.playbackPaused) controller.videoPlays()
    }
    // Without this screen no selection can close, so the play modes must not stay held.
    DisposableEffect(webController) { onDispose { webController.playModesHeld = false } }
    val autoPronounce = state.autoPronounce
    val context = LocalContext.current
    var dictionaryLookup by remember { mutableStateOf<DictionaryLookup?>(null) }
    dictionaryLookup?.let { lookup -> DictionaryChooserDialog(lookup) { dictionaryLookup = null } }
    SideEffect {
        // Read on each change of the screen, so turning the setting on or off counts from the next selection.
        val askAi = readMeaningInContext(context)
        controller.actions =
            PhraseActions(
                pause = webController::pause,
                play = webController::play,
                isPlaying = { !state.playbackPaused },
                holdPlayModes = { held -> webController.playModesHeld = held },
                pronounce = { text, translated ->
                    webController.pause()
                    pronouncer.speak(text, if (translated) target else source)
                },
                select = { text, translated, singleWord ->
                    selectSpoken(text, if (translated) target else source, singleWord, autoPronounce, webController, pronouncer)
                },
                pronounceIn = { text, language ->
                    webController.pause()
                    pronouncer.speak(text, language)
                },
                selectIn = {
                    text,
                    language,
                    singleWord,
                    ->
                    selectSpoken(text, language, singleWord, autoPronounce, webController, pronouncer)
                },
                translateFrom = translateFrom,
                otherMeanings = otherMeanings.takeIf { readOtherMeanings(context) },
                translateAgain =
                    translateAgain?.takeIf { readTranslateAgain(context) }?.let { ask ->
                        askAgainWithNotes(context, scope, ask)
                    },
                stopSpeech = pronouncer::stop,
                speechMessage = { pronouncer.message },
                translate = translate,
                meaningInSentence = meaningInSentence.takeIf { askAi },
                meaningInSentenceFirst = readMeaningInContextFirst(context),
                meaningWithDictionary = readDictionaryMeaningShown(context),
                readingInBar = readTapBarReading(context),
                wordFormInBar = readTapBarWordForm(context),
                linkedWords = readLinkedWords(context),
                buttons = readTapBarButtons(context),
                ankiCard = ankiCard,
                saveToPractice = saveToPractice,
                pickedFromList = { button -> countPickedFromList(context.getSharedPreferences("dual_sub_preferences", 0), button) },
                openGoogleTranslate = { text ->
                    when (sendToGoogleTranslate(context, text)) {
                        TranslateSendResult.SENT -> Unit
                        TranslateSendResult.NOT_INSTALLED ->
                            Toast.makeText(context, R.string.practice_google_translate_unavailable, Toast.LENGTH_LONG).show()
                        TranslateSendResult.CANNOT_RECEIVE ->
                            Toast.makeText(context, R.string.practice_google_translate_cannot_open, Toast.LENGTH_LONG).show()
                    }
                },
                openDictionaries = { text, translated, lineLanguage ->
                    dictionaryLookup = DictionaryLookup(text, lineLanguage ?: if (translated) target else source)
                },
            )
    }
}

/**
 * Translate again for [segment]'s line, or null while it is off. The third line has a language of
 * its own ([lineLanguage]), so Translate again fixes the second line only.
 */
private fun translateAgainOf(
    actions: PhraseActions,
    segment: SubtitleSegment?,
    lineLanguage: String?,
    beforeAsking: () -> Unit,
): (() -> Unit)? {
    val again = actions.translateAgain ?: return null
    if (lineLanguage != null || segment == null) return null
    return {
        beforeAsking()
        again(segment)
    }
}

private fun googleTranslateAction(onClick: () -> Unit) =
    PhraseAction(Icons.AutoMirrored.Filled.OpenInNew, R.string.practice_open_google_translate, "google_translate", onClick = onClick)

private fun dictionariesAction(onClick: () -> Unit) =
    PhraseAction(Icons.AutoMirrored.Filled.MenuBook, R.string.dictionaries_button, TapBarButton.DICTIONARIES.tag, onClick = onClick)

/** Where the bar hands a selection to another app or website: Google Translate and the Dictionaries list. */
private class OutsideLookups(
    val googleTranslate: () -> Unit,
    val dictionaries: () -> Unit,
) {
    fun actions(): Array<PhraseAction> = arrayOf(googleTranslateAction(googleTranslate), dictionariesAction(dictionaries))
}

private fun PhraseActions.outsideLookups(
    phrase: String,
    translated: Boolean,
    lineLanguage: String?,
) = OutsideLookups(
    googleTranslate = { openGoogleTranslate(phrase) },
    dictionaries = { openDictionaries(phrase, translated, lineLanguage) },
)

/** Translate again in the ▾ list only: it has no Tap bar buttons chip, so the bar keeps its icons. */
private fun translateAgainAction(onClick: () -> Unit) =
    PhraseAction(Icons.Default.AutoFixHigh, R.string.phrase_translate_again, "translate_again", onClick = onClick)

/** Translate again for a line, saying what happens: asking, done, no AI key, or no new translation. */
private fun askAgainWithNotes(
    context: Context,
    scope: CoroutineScope,
    ask: suspend (SubtitleSegment) -> TranslateAgainResult,
): (SubtitleSegment) -> Unit =
    { segment ->
        Toast.makeText(context, R.string.phrase_translate_again_asking, Toast.LENGTH_SHORT).show()
        scope.launch {
            val note =
                when (ask(segment)) {
                    TranslateAgainResult.DONE -> R.string.phrase_translate_again_done
                    TranslateAgainResult.NO_KEY -> R.string.phrase_translate_again_no_key
                    TranslateAgainResult.FAILED -> R.string.phrase_translate_again_failed
                }
            Toast.makeText(context, note, Toast.LENGTH_LONG).show()
        }
    }

/** A new selection of [text] in [language]: read aloud when [speaksOnSelect], else only a held recording that fits. */
private fun selectSpoken(
    text: String,
    language: String,
    singleWord: Boolean,
    autoPronounce: Boolean,
    webController: YouTubeWebController,
    pronouncer: WordPronouncer,
) {
    if (speaksOnSelect(text, singleWord, autoPronounce)) {
        webController.pause()
        pronouncer.speak(text, language)
    } else {
        pronouncer.forgetUnless(text, language)
    }
}

/** Selects [text] in its line's language: [lineLanguage] for the third line, else the original or the translation. */
private fun PhraseActions.selectLine(
    text: String,
    translated: Boolean,
    singleWord: Boolean,
    lineLanguage: String?,
) = if (lineLanguage != null) selectIn(text, lineLanguage, singleWord) else select(text, translated, singleWord)

/** Reads [text] aloud in its line's language. */
private fun PhraseActions.pronounceLine(
    text: String,
    translated: Boolean,
    lineLanguage: String?,
) = if (lineLanguage != null) pronounceIn(text, lineLanguage) else pronounce(text, translated)

/**
 * The bar's quick translation of [phrase] from its line's language, or null when there is none. An
 * original or translation line's answer also goes to [onAnswer], so the other line can light up its
 * words with it (no second request).
 */
private fun PhraseActions.quickTranslateOf(
    phrase: String,
    translated: Boolean,
    lineLanguage: String?,
    onAnswer: (String) -> Unit = {},
): (suspend () -> String)? =
    if (lineLanguage != null) {
        translateFrom?.let { translate -> { translate(phrase, lineLanguage) } }
    } else {
        translate?.let { translate -> { translate(phrase, translated).also(onAnswer) } }
    }

/** Google's other meanings of a single word ([query]); null for a phrase and while the bar leaves out the dictionary meaning. */
private fun PhraseActions.otherMeaningsOf(
    query: String,
    words: IntRange,
    translated: Boolean,
    lineLanguage: String?,
): (suspend () -> List<String>)? =
    otherMeanings?.takeIf { words.first == words.last && (meaningWithDictionary || meaningInSentence == null) }?.let { ask ->
        { ask(query, translated, lineLanguage) }
    }

/** The bar's Meaning in this sentence for the selection [tap] makes, also handing a found meaning to [onAnswer]; null while it is off. */
private fun PhraseActions.meaningInSentenceOf(
    tap: () -> WordTap,
    onAnswer: (String) -> Unit,
): (suspend () -> ContextMeaning)? =
    meaningInSentence?.let { ask ->
        { ask(tap()).also { found -> if (found is ContextMeaning.Found) onAnswer(found.text) } }
    }

/**
 * A subtitle line whose words can be selected the way Android selects text: tapping a word selects
 * it, holding a word and dragging selects every word passed, and the handles at both ends move
 * either end word by word. The Copy / Translate / Pronounce bar sits above the selection, and
 * Translate hands the phrase to [onWordClick]. A tap outside every word runs [onBlankTap], or
 * clears this line's selection.
 */
@Composable
internal fun SelectableSubtitleText(
    text: String,
    annotated: AnnotatedString,
    style: TextStyle,
    languageCode: String?,
    segment: SubtitleSegment?,
    translated: Boolean,
    highlightColor: Color,
    onWordClick: (WordTap) -> Unit,
    onBlankTap: () -> Unit,
    modifier: Modifier = Modifier,
    alignedOriginalTokens: List<AnalyzedToken>? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    centered: Boolean = false,
    /** The line's own language when it is neither the original nor the translation (the third line). */
    lineLanguage: String? = null,
    /** This line takes a game controller's previous / next word buttons ([PhraseSelectionController.stepWord]). */
    controllerWords: Boolean = false,
    /** Inline Furigana / Pinyin reading guides drawn above kanji/hanzi spans. */
    readingGuides: List<RubyGuide> = emptyList(),
) {
    val controller = rememberPhraseSelection()
    val hold = LocalTappedLineHold.current
    val followScroll = LocalFollowScroll.current
    val owner = remember(hold, followScroll) { SubtitleLineOwner(hold, followScroll) }
    val revision = tokenizerRevision()
    val tokens =
        remember(text, languageCode, alignedOriginalTokens, revision) {
            subtitleWordTokens(text, languageCode, alignedOriginalTokens)
        }
    if (controllerWords) BindControllerWords(controller, owner, tokens, controllerSkip(languageCode))
    val words =
        controller.selection
            ?.takeIf { it.owner === owner }
            ?.words
            ?.takeIf { it.last < tokens.size }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val drag = remember { SelectionDrag() }
    drag.haptics = LocalHapticFeedback.current
    val dictionaryStatus by JapaneseMorphology.status.collectAsState()
    LaunchedEffect(text, revision) { controller.clear(owner) }
    DisposableEffect(owner) { onDispose { controller.clear(owner) } }

    val start = words?.let { tokens[it.first].startIndex }
    val end = words?.let { tokens[it.last].endIndex }
    val selectedText = if (start != null && end != null) text.substring(start, end) else null
    val spoken = if (selectedText != null && start != null && words != null) spokenText(selectedText, start, tokens.slice(words)) else null
    val singleWord = words != null && words.first == words.last
    val glow =
        rememberLinkedGlow(
            controller,
            LinkedLine(owner, segment, translated, lineLanguage, text, tokens, languageCode),
            selected = words.takeUnless { drag.active },
        )
    // While a finger drags, the selection changes word by word: speak and translate where it stops.
    LaunchedEffect(spoken, singleWord, drag.active) {
        if (!drag.active) {
            spoken?.let { said -> controller.actions.selectLine(said, translated, singleWord, lineLanguage) }
        }
    }
    val shown = withSelectionAndGlow(annotated, start, end, glow, highlightColor)
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(glow, layout, place) { controller.glowAt(owner, glowBoundsInWindow(glow, layout, place)) }

    // Moves the dragged end of the selection to the word under [point], in this line's pixels.
    fun dragTo(point: Offset) = drag.moveTo(point, layout, tokens) { range -> controller.select(owner, range) }

    val currentOnBlankTap by rememberUpdatedState(onBlankTap)
    val side = lineSideUnlessCentered(text, centered)
    val effectiveStyle =
        style
            .inLineDirection()
            .withSubtitleFont()
            .centeredIf(centered)
            .withRubyLineHeight(readingGuides.isNotEmpty())
    Box(modifier.then(side).onGloballyPositioned { place = it }) {
        BasicText(
            text = shown,
            modifier =
                side
                    .drawSubtitleReadingGuides(readingGuides, layout, effectiveStyle)
                    .selectableWords(controller, owner, tokens, { layout }, drag, ::dragTo) { currentOnBlankTap() },
            style = effectiveStyle,
            maxLines = maxLines,
            overflow = overflow,
            onTextLayout = { layout = it },
        )
        val textLayout = layout
        if (words != null && start != null && end != null && textLayout != null && end <= textLayout.layoutInput.text.length) {
            BackHandler { controller.clear(owner) }
            SelectionHandles(textLayout, start, end, words, drag, ::dragTo)
            // Hidden while a finger drags, as Android hides its text toolbar, so it never covers the words.
            if (!drag.active) {
                SubtitlePhraseBar(
                    controller = controller,
                    owner = owner,
                    textLayout = textLayout,
                    text = text,
                    tokens = tokens,
                    words = words,
                    start = start,
                    end = end,
                    segment = segment,
                    translated = translated,
                    languageCode = languageCode,
                    lineLanguage = lineLanguage,
                    dictionaryStatus = dictionaryStatus,
                    spoken = spoken,
                    controllerWords = controllerWords,
                    onWordClick = onWordClick,
                )
            }
        }
    }
}

@Composable
private fun SubtitlePhraseBar(
    controller: PhraseSelectionController,
    owner: Any,
    textLayout: TextLayoutResult,
    text: String,
    tokens: List<AnalyzedToken>,
    words: IntRange,
    start: Int,
    end: Int,
    segment: SubtitleSegment?,
    translated: Boolean,
    languageCode: String?,
    lineLanguage: String?,
    dictionaryStatus: JapaneseDictionaryStatus,
    spoken: String?,
    controllerWords: Boolean,
    onWordClick: (WordTap) -> Unit,
) {
    val phrase = text.substring(start, end)
    val quickQuery = quickTranslationQuery(tokens, words, phrase)
    PhraseActionBar(
        selection = textLayout.getPathForRange(start, end).getBounds(),
        phrase = phrase,
        quickQuery = quickQuery,
        avoid = controller.glowBounds?.second,
        copyText = copiedPhrase(text, tokens, words),
        reading = rememberBarReading(tokens, words, languageCode, controller.actions.readingInBar),
        baseFormNote =
            if (controller.actions.wordFormInBar) rememberTapBarBaseForm(text, tokens, words, lineLanguage ?: languageCode) else null,
        speechMessage = controller.actions.speechMessage(),
        dictionaryNote = japaneseDictionaryNote(dictionaryStatus).takeIf { LanguageAwareTokenizer.isJapanese(text, languageCode) },
        quickTranslate =
            controller.actions.quickTranslateOf(quickQuery, translated, lineLanguage) { answer ->
                controller.answered(owner, phrase, answer)
            },
        meaningInSentence =
            controller.actions.meaningInSentenceOf({ phraseTap(text, tokens, words, segment, translated, lineLanguage) }) {
                controller.answered(owner, phrase, it)
            },
        otherMeanings = controller.actions.otherMeaningsOf(quickQuery, words, translated, lineLanguage),
        meaningInSentenceFirst = controller.actions.meaningInSentenceFirst,
        withDictionary = controller.actions.meaningWithDictionary,
        onTranslate = {
            val tap = phraseTap(text, tokens, words, segment, translated, lineLanguage)
            controller.clear(owner)
            onWordClick(tap)
        },
        buttons = controller.actions.buttons,
        onPickedFromList = controller.actions.pickedFromList,
        ankiCard = barAnkiCard(controller.actions, phraseTap(text, tokens, words, segment, translated, lineLanguage)),
        onPronounce = { spoken?.let { said -> controller.actions.pronounceLine(said, translated, lineLanguage) } },
        outside = controller.actions.outsideLookups(phrase, translated, lineLanguage),
        onTranslateAgain = translateAgainOf(controller.actions, segment, lineLanguage) { controller.clear(owner) },
        onClose = { controller.dismiss() },
        controllerWords =
            controllerWordsOf(controller, controllerWords, tokens, words, languageCode, translated, lineLanguage) { meaning ->
                phraseTap(text, tokens, words, segment, translated, lineLanguage) to meaning
            },
        lookUp = lookUpOf(tokens, words, translated, lineLanguage, languageCode),
    )
}

private fun quickTranslationQuery(
    tokens: List<AnalyzedToken>,
    words: IntRange,
    phrase: String,
): String = tokens[words.first].meaningQuery?.takeIf { words.first == words.last } ?: phrase

/** Lets a game controller's word buttons pick [owner]'s words, one word at a time. */
@Composable
private fun BindControllerWords(
    controller: PhraseSelectionController,
    owner: Any,
    tokens: List<AnalyzedToken>,
    skip: (AnalyzedToken) -> Boolean,
) {
    val currentTokens by rememberUpdatedState(tokens)
    val currentSkip by rememberUpdatedState(skip)
    DisposableEffect(controller, owner) {
        val step = { direction: Int ->
            val selected =
                controller.selection
                    ?.takeIf { it.owner === owner }
                    ?.words
                    ?.takeIf { it.last < currentTokens.size }
            steppedWord(currentTokens, selected, direction, currentSkip)?.let { word -> controller.select(owner, word..word) }
            Unit
        }
        controller.wordStepper = step
        onDispose { if (controller.wordStepper === step) controller.wordStepper = null }
    }
}

/**
 * The words a game controller's previous / next word buttons pass over in a line in [languageCode]:
 * known and ignored ones, while Known words is on (lion737, #81, 2026-12-09).
 */
@Composable
private fun controllerSkip(languageCode: String?): (AnalyzedToken) -> Boolean {
    val tools = LocalStudyTools.current
    if (tools == null || !tools.settings.knownWords || knownWordLanguage(languageCode) != tools.wordsLanguage) return { false }
    val known = tools.known
    val ignored = tools.ignored
    return { token -> knownWordKey(token)?.let { it in known || it in ignored } == true }
}

/**
 * The line's touch handling: a tap selects, moves or clears the selection (or runs [onBlankTap]
 * between words), and holding a word starts a selection that grows with the finger.
 */
private fun Modifier.selectableWords(
    controller: PhraseSelectionController,
    owner: SubtitleLineOwner,
    tokens: List<AnalyzedToken>,
    layout: () -> TextLayoutResult?,
    drag: SelectionDrag,
    dragTo: (Offset) -> Unit,
    onBlankTap: () -> Unit,
): Modifier {
    val tapAt = { position: Offset ->
        val index = layout()?.let { wordAt(tokens, it.characterAt(position)) } ?: -1
        when {
            index >= 0 -> controller.tap(owner, index)
            controller.selection?.owner === owner -> controller.clear(owner)
            else -> onBlankTap()
        }
    }
    return pointerInput(owner, tokens) {
        detectTapGestures(
            onPress = {
                controller.pressedSubtitle = true
                owner.hold?.pressed = true
                try {
                    tryAwaitRelease()
                } finally {
                    owner.hold?.pressed = false
                }
            },
            onTap = tapAt,
        )
    }
        // Inside the tap detector, so a long press's lift reaches it first and is never a tap.
        .pointerInput(owner, tokens) {
            detectDragGesturesAfterLongPress(
                onDragStart = { position ->
                    val word = layout()?.wordNear(tokens, position) ?: -1
                    if (word >= 0) {
                        drag.start(fixedWord = word, from = null)
                        dragTo(position)
                    }
                },
                onDrag = { change, _ -> if (drag.active) dragTo(change.position) },
                onDragEnd = drag::stop,
                onDragCancel = drag::stop,
            )
        }.tapsDuringFollowScroll(owner, tokens, onPress = { controller.pressedSubtitle = true }, onTap = tapAt)
        .magnifier(sourceCenter = { drag.magnifier }, zoom = 1.25f)
}

/** The two handles at the ends of the selection [words], from character [start] to [end]. */
@Composable
private fun SelectionHandles(
    layout: TextLayoutResult,
    start: Int,
    end: Int,
    words: IntRange,
    drag: SelectionDrag,
    dragTo: (Offset) -> Unit,
) {
    val startHandle = layout.startHandleAnchor(start)
    val endHandle = layout.endHandleAnchor(end)
    SelectionHandle(
        anchor = startHandle,
        tag = "phrase_handle_start",
        onDragStart = { drag.start(fixedWord = words.last, from = startHandle) },
        onDrag = { moved -> dragTo(drag.target(moved)) },
        onDragEnd = drag::stop,
    )
    SelectionHandle(
        anchor = endHandle,
        tag = "phrase_handle_end",
        onDragStart = { drag.start(fixedWord = words.first, from = endHandle) },
        onDrag = { moved -> dragTo(drag.target(moved)) },
        onDragEnd = drag::stop,
    )
}

/** What a finger dragging on one subtitle line holds: the word that stays put and where the drag began. */
@Stable
private class SelectionDrag {
    var active by mutableStateOf(false)
    var magnifier by mutableStateOf(Offset.Unspecified)
    var fixedWord = 0
    var haptics: HapticFeedback? = null
    private var origin = Offset.Zero

    /** Starts a drag that keeps [fixedWord] selected: from a handle, or from a held word when [from] is null. */
    fun start(
        fixedWord: Int,
        from: HandleAnchor?,
    ) {
        this.fixedWord = fixedWord
        // A handle hangs under its line, so aim at the middle of that line.
        if (from != null) origin = from.position - Offset(0f, from.lineHeight / 2)
        active = true
    }

    /**
     * Selects from the fixed word to the word nearest [point] on [layout] through [select], with a
     * tick each time the selection changes, and shows the magnifier there.
     */
    fun moveTo(
        point: Offset,
        layout: TextLayoutResult?,
        tokens: List<AnalyzedToken>,
        select: (IntRange) -> Boolean,
    ) {
        layout ?: return
        val word = layout.wordNear(tokens, point)
        if (word < 0) return
        if (select(spanBetween(fixedWord, word))) haptics?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        magnifier = layout.magnifierSource(point)
    }

    /** The point a handle points at after the finger [moved] from where it pressed. */
    fun target(moved: Offset): Offset = origin + moved

    fun stop() {
        active = false
        magnifier = Offset.Unspecified
    }
}

/** Where a selection handle points, in its line's pixels, and which way its drop hangs. */
private data class HandleAnchor(
    val position: Offset,
    val lineHeight: Float,
    val hangsLeft: Boolean,
)

/** The start handle hangs outward from the selection's first character, left of it in left-to-right text. */
private fun TextLayoutResult.startHandleAnchor(start: Int): HandleAnchor {
    val box = getBoundingBox(start)
    val leftToRight = getBidiRunDirection(start) == ResolvedTextDirection.Ltr
    val line = getLineForOffset(start)
    return HandleAnchor(
        position = Offset(if (leftToRight) box.left else box.right, getLineBottom(line)),
        lineHeight = getLineBottom(line) - getLineTop(line),
        hangsLeft = leftToRight,
    )
}

/** The end handle hangs outward from the selection's last character, right of it in left-to-right text. */
private fun TextLayoutResult.endHandleAnchor(end: Int): HandleAnchor {
    val last = end - 1
    val box = getBoundingBox(last)
    val leftToRight = getBidiRunDirection(last) == ResolvedTextDirection.Ltr
    val line = getLineForOffset(last)
    return HandleAnchor(
        position = Offset(if (leftToRight) box.right else box.left, getLineBottom(line)),
        lineHeight = getLineBottom(line) - getLineTop(line),
        hangsLeft = !leftToRight,
    )
}

/** The character drawn at [position], or -1 between and around characters. */
private fun TextLayoutResult.characterAt(position: Offset): Int {
    val offset = getOffsetForPosition(position)
    // The nearest caret position can sit after the character the finger is on.
    return listOf(offset - 1, offset).firstOrNull { index ->
        index in 0 until layoutInput.text.length &&
            getBoundingBox(index).let { box -> position.x in box.left..box.right && position.y in box.top..box.bottom }
    } ?: -1
}

/** The word at [position], or the closest one, so a drag between or past words still picks a word. */
private fun TextLayoutResult.wordNear(
    tokens: List<AnalyzedToken>,
    position: Offset,
): Int = nearestWord(tokens, characterAt(position).takeIf { it >= 0 } ?: getOffsetForPosition(position))

/** What the magnifier shows for a finger at [position]: the middle of that line, held within the line's ends. */
private fun TextLayoutResult.magnifierSource(position: Offset): Offset {
    val line = getLineForVerticalPosition(position.y)
    return Offset(
        position.x.coerceIn(getLineLeft(line), getLineRight(line)),
        (getLineTop(line) + getLineBottom(line)) / 2,
    )
}

private val HandleDropSize = 22.dp
private val HandleTouchSize = 40.dp

/**
 * One teardrop handle in the accent color, hanging under [anchor] with its square corner on it.
 * It is a popup, so the card around the line never clips it. [onDrag] gets the finger's movement
 * since it pressed, measured on the screen, so the handle jumping to the next word under the
 * finger never shifts the drag.
 */
@Composable
private fun SelectionHandle(
    anchor: HandleAnchor,
    tag: String,
    onDragStart: () -> Unit,
    onDrag: (moved: Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    val provider = remember(anchor) { HandlePositionProvider(anchor) }
    val color = MaterialTheme.colorScheme.primary
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Canvas(
            Modifier
                .size(HandleTouchSize)
                .testTag(tag)
                .onGloballyPositioned { coordinates[0] = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()

                        fun onScreen(position: Offset) = coordinates[0]?.localToScreen(position) ?: position
                        val from = onScreen(down.position)
                        currentOnDragStart()
                        drag(down.id) { change ->
                            change.consume()
                            currentOnDrag(onScreen(change.position) - from)
                        }
                        currentOnDragEnd()
                    }
                },
        ) {
            val drop = HandleDropSize.toPx()
            val radius = drop / 2
            val left = if (anchor.hangsLeft) size.width - drop else 0f
            drawCircle(color, radius, center = Offset(left + radius, radius))
            // The square corner touches the selection's end.
            drawRect(color, topLeft = Offset(if (anchor.hangsLeft) left + radius else left, 0f), size = Size(radius, radius))
        }
    }
}

/** Puts a handle's square corner on its anchor: the touch area spreads down and outward from it. */
private class HandlePositionProvider(
    private val anchor: HandleAnchor,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left + anchor.position.x.roundToInt()
        return IntOffset(
            if (anchor.hangsLeft) x - popupContentSize.width else x,
            anchorBounds.top + anchor.position.y.roundToInt(),
        )
    }
}

/** Centered lines hug their text, so they never stretch to one side. */
@Composable
private fun lineSideUnlessCentered(
    text: String,
    centered: Boolean,
): Modifier = if (centered) Modifier else Modifier.lineSide(text, LocalLayoutDirection.current)

private fun TextStyle.centeredIf(centered: Boolean): TextStyle = if (centered) copy(textAlign = TextAlign.Center) else this

/** The reader supplies its own language pair, independent of any video on the page. */
@Composable
internal fun PageWordBar(
    word: LearningWordSelection,
    bounds: Rect,
    actions: PhraseActions,
    translate: (suspend () -> String)?,
    share: () -> Unit,
    selectAll: (() -> Unit)?,
    close: () -> Unit,
    lookup: () -> Unit,
) {
    val text = word.token.text
    val language = word.wordLanguage
    PhraseActionBar(
        selection = bounds,
        phrase = text,
        copyText = text,
        avoid = null,
        reading = null,
        speechMessage = actions.speechMessage(),
        dictionaryNote = null,
        quickTranslate = translate,
        meaningInSentence = null,
        meaningInSentenceFirst = false,
        withDictionary = true,
        onTranslate = lookup,
        buttons = actions.buttons,
        onPickedFromList = actions.pickedFromList,
        onPronounce = { actions.pronounceIn(text, language) },
        outside = actions.outsideLookups(text, word.translated, language),
        ankiCard = translate?.let { { meaning -> savedWordFrom(word, meaning, online = false) } },
        menuExtras =
            listOfNotNull(
                PhraseAction(Icons.Default.Share, R.string.milestone_share, "share", onClick = share),
                selectAll?.let { PhraseAction(Icons.Default.TextFields, android.R.string.selectAll, "select_all", onClick = it) },
            ),
        onClose = close,
    )
}

@Composable
private fun PhraseActionBar(
    selection: Rect,
    phrase: String,
    avoid: IntRect?,
    copyText: String,
    reading: String?,
    speechMessage: String?,
    @StringRes dictionaryNote: Int?,
    quickTranslate: (suspend () -> String)?,
    meaningInSentence: (suspend () -> ContextMeaning)?,
    meaningInSentenceFirst: Boolean,
    withDictionary: Boolean,
    onTranslate: () -> Unit,
    onPronounce: () -> Unit,
    outside: OutsideLookups,
    onClose: () -> Unit,
    onTranslateAgain: (() -> Unit)? = null,
    buttons: Set<TapBarButton> = TapBarButton.entries.filterTo(LinkedHashSet()) { it.inBarByDefault },
    onPickedFromList: (TapBarButton) -> Boolean = { false },
    ankiCard: ((meaning: String) -> SavedWord)? = null,
    controllerWords: ControllerWords? = null,
    lookUp: LookUp? = null,
    quickQuery: String = phrase,
    baseFormNote: String? = null,
    otherMeanings: (suspend () -> List<String>)? = null,
    menuExtras: List<PhraseAction> = emptyList(),
) {
    // The third pick of an action from the ▾ list in a day puts its icon in this bar too, not only the next one.
    var shown by remember(buttons) { mutableStateOf(buttons) }
    val density = LocalDensity.current
    val meaning = remember(phrase) { QuickMeaning(asking = meaningInSentence != null) }
    val anki = rememberBarAnki(phrase, ankiCard)
    val minTop = WindowInsets.statusBars.getTop(density)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(phrase) { mutableStateOf(false) }
    val clipLabel = stringResource(R.string.practice_clipboard_label)
    val provider =
        remember(selection, minTop, density, avoid) {
            PhraseBarPositionProvider(
                selection = selection,
                avoid = avoid,
                minTop = minTop,
                gap = with(density) { 6.dp.roundToPx() },
                margin = with(density) { 8.dp.roundToPx() },
                belowGap = with(density) { (6.dp + HandleTouchSize).roundToPx() },
            )
        }
    Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 360.dp).testTag("phrase_action_bar"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            shadowElevation = 8.dp,
        ) {
            // As wide as its widest line, so the close button sits at the bar's right edge.
            Column(Modifier.width(IntrinsicSize.Max).padding(horizontal = 6.dp, vertical = 2.dp)) {
                val actions =
                    listOf(
                        PhraseAction(
                            icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            label = if (copied) R.string.practice_copied else R.string.practice_copy,
                            tag = "copy",
                        ) {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipLabel, copyText))) }
                            copied = true
                        },
                        PhraseAction(Icons.Default.Translate, R.string.practice_translate, "translate", onClick = onTranslate),
                        PhraseAction(Icons.AutoMirrored.Filled.VolumeUp, R.string.practice_pronounce, "pronounce", onClick = onPronounce),
                        anki?.action(scope, meaning, meaningInSentenceFirst, withDictionary),
                        *outside.actions(),
                        onTranslateAgain?.let(::translateAgainAction),
                    ).filterNotNull()
                        .plus(menuExtras)
                        .shownIn(shown)
                val ankiAction = actions.firstOrNull { it.tag == TapBarButton.ANKI.tag }
                controllerWords?.let { BindControllerWordActions(it, phrase, meaning, ankiAction, meaningInSentenceFirst, withDictionary) }
                PhraseActionBarIcons(
                    actions = actions,
                    lookUp = lookUp,
                    onPicked = { picked ->
                        if (!picked.inBar) tapBarButtonOf(picked.tag)?.takeIf(onPickedFromList)?.let { shown = shown + it }
                    },
                    onClose = onClose,
                )
                PhraseBarReading(reading)
                quickTranslate?.let {
                    QuickTranslation(phrase, meaning, it, meaningInSentence, meaningInSentenceFirst, withDictionary, quickQuery)
                    OtherMeaningsLine(quickQuery, meaning, otherMeanings)
                }
                PhraseBaseFormNote(baseFormNote)
                // After Add to Anki: what stopped a send, when the card's sound comes, Send again.
                anki?.word?.let { WordCardStatusInBar(anki.send, it) }
                controllerWords?.let { ControllerWordNote(it, phrase) }
                PhraseBarNote(speechMessage ?: dictionaryNote?.let { stringResource(it) })
            }
        }
    }
}

@Composable
private fun PhraseActionBarIcons(
    actions: List<PhraseAction>,
    lookUp: LookUp?,
    onPicked: (PhraseAction) -> Unit,
    onClose: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        actions.filter { it.inBar }.forEach { action ->
            IconButton(
                onClick = action.onClick,
                enabled = action.enabled,
                modifier = Modifier.testTag("phrase_${action.tag}"),
            ) {
                Icon(action.icon, contentDescription = stringResource(action.label), tint = MaterialTheme.colorScheme.primary)
            }
        }
        PhraseActionMenu(actions, onPicked = onPicked)
        Spacer(Modifier.weight(1f))
        LookedUpCount(lookUp)
        IconButton(onClick = onClose, modifier = Modifier.testTag("phrase_close")) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.practice_clear_selection),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun PhraseBarReading(reading: String?) {
    reading ?: return
    Text(
        reading,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp).testTag("phrase_reading"),
    )
}

@Composable
private fun PhraseBaseFormNote(note: String?) {
    note ?: return
    Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("phrase_base_form"),
    )
}

@Composable
private fun PhraseBarNote(note: String?) {
    note ?: return
    Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
    )
}

/**
 * What a game controller's shoulder buttons need from the line on the video (lion737, #81, 2026-12-09):
 * [knownKey] is the picked word's known-word key (a single original word only), [language] the line's
 * language, and [save] saves the selection with a meaning to Practice.
 */
internal class ControllerWords(
    val controller: PhraseSelectionController,
    val knownKey: String?,
    val language: String?,
    val save: (suspend (meaning: String) -> Unit)?,
) {
    /** What the last shoulder button did to [phrase], shown under the bar; null before any. */
    var note by mutableStateOf<Pair<String, Int>?>(null)
}

/**
 * What the shoulder buttons act on in the bar of a line on the video ([enabled]), or null elsewhere:
 * a single original word can be marked known or ignored, and [tapFor] makes the selection to save.
 */
private fun controllerWordsOf(
    controller: PhraseSelectionController,
    enabled: Boolean,
    tokens: List<AnalyzedToken>,
    words: IntRange,
    languageCode: String?,
    translated: Boolean,
    lineLanguage: String?,
    tapFor: (meaning: String) -> Pair<WordTap, String>,
): ControllerWords? {
    if (!enabled) return null
    val single = words.first == words.last && !translated && lineLanguage == null
    return ControllerWords(
        controller = controller,
        knownKey = if (single) knownWordKey(tokens[words.first]) else null,
        language = languageCode,
        save =
            controller.actions.saveToPractice?.let { save ->
                { meaning ->
                    val (tap, found) = tapFor(meaning)
                    save(tap, found)
                }
            },
    )
}

/** Lets the controller's L1 / R1 / L2 / R2 act on the bar's selection while the bar shows. */
@Composable
private fun BindControllerWordActions(
    words: ControllerWords,
    phrase: String,
    meaning: QuickMeaning,
    anki: PhraseAction?,
    contextFirst: Boolean,
    withDictionary: Boolean,
) {
    val tools = LocalStudyTools.current
    val scope = rememberCoroutineScope()
    val currentAnki by rememberUpdatedState(anki)
    DisposableEffect(words, phrase, tools) {
        val handler = { action: ControllerWordAction ->
            when (action) {
                ControllerWordAction.SEND_TO_ANKI -> currentAnki?.takeIf { it.enabled }?.onClick?.invoke()
                ControllerWordAction.SAVE_TO_PRACTICE -> saveFromController(words, phrase, meaning, scope, contextFirst, withDictionary)
                ControllerWordAction.MARK_KNOWN, ControllerWordAction.IGNORE -> {
                    val language =
                        knownWordLanguage(words.language)?.takeIf {
                            tools?.settings?.knownWords == true &&
                                it == tools.wordsLanguage
                        }
                    val key = words.knownKey
                    if (tools != null && language != null && key != null) {
                        val note = toggleKnownFromController(tools, language, key, action)
                        words.note = phrase to note
                    }
                }
            }
            Unit
        }
        words.controller.wordActions = handler
        onDispose { if (words.controller.wordActions === handler) words.controller.wordActions = null }
    }
}

/** L1: saves [phrase] with the bar's meaning, then says so under the bar. */
private fun saveFromController(
    words: ControllerWords,
    phrase: String,
    meaning: QuickMeaning,
    scope: CoroutineScope,
    contextFirst: Boolean,
    withDictionary: Boolean,
) {
    val save = words.save ?: return
    scope.launch {
        val found = meaning.awaitForCard(contextFirst, withDictionary) ?: return@launch
        words.note =
            phrase to
            try {
                save(found)
                R.string.word_card_saved_note
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                R.string.practice_save_failed
            }
    }
}

/** R2 / L2: marks the word known or ignored, or takes the mark off again; the note says what it is now (0: neither). */
private fun toggleKnownFromController(
    tools: StudyTools,
    language: String,
    key: String,
    action: ControllerWordAction,
): Int =
    if (action == ControllerWordAction.MARK_KNOWN) {
        val known = key !in tools.known
        tools.setKnown(language, key, known)
        if (known) R.string.study_known_word_toggle else 0
    } else {
        val ignored = key !in tools.ignored
        tools.setIgnored(language, key, ignored)
        if (ignored) R.string.study_ignore_word_toggle else 0
    }

/** The line under the bar after a shoulder button: Saved, I know this word or Ignore this word, with a check. */
@Composable
private fun ControllerWordNote(
    words: ControllerWords,
    phrase: String,
) {
    val (forPhrase, note) = words.note ?: return
    if (forPhrase != phrase || note == 0) return
    val failed = note == R.string.practice_save_failed
    val color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("phrase_controller_note"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!failed) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(start = 4.dp))
    }
}

/** The tap bar's Add to Anki for [tap]'s words, or null while it does not show. */
private fun barAnkiCard(
    actions: PhraseActions,
    tap: WordTap,
): ((meaning: String) -> SavedWord)? = actions.ankiCard?.let { card -> { meaning -> card(tap, meaning) } }

/** Shows each action as an icon while Settings → Word learning → Tap bar buttons has it on. */
private fun List<PhraseAction>.shownIn(buttons: Set<TapBarButton>): List<PhraseAction> =
    onEach { action -> action.inBar = TapBarButton.entries.any { it.tag == action.tag && it in buttons } }

/**
 * Add to Anki in the bar (lion737, Discussion #81, 2026-11-19): the word card's Send to logic (the
 * Send to app, AnkiDroid's permission, Send again) for the card [card] makes from the bar's meaning.
 */
@Stable
private class BarAnki(
    val send: WordCardSend,
    private val card: (meaning: String) -> SavedWord,
) {
    /** The card last sent, so the icon shows Sent and the lines under the bar can say what happened. */
    var word by mutableStateOf<SavedWord?>(null)
    var waiting by mutableStateOf(false)

    fun action(
        scope: CoroutineScope,
        meaning: QuickMeaning,
        contextFirst: Boolean,
        withDictionary: Boolean = true,
    ): PhraseAction {
        val sent = word?.let(send::isSent) == true
        return PhraseAction(
            icon = if (sent) Icons.Default.Check else Icons.Default.Style,
            label = if (sent) R.string.word_card_sent else R.string.phrase_add_to_anki,
            tag = "anki",
            enabled = !send.sending && !waiting,
        ) {
            waiting = true
            scope.launch {
                try {
                    // The card carries the meaning in the sentence too, once the AI has answered.
                    val made = card(meaning.awaitForCard(contextFirst, withDictionary) ?: return@launch)
                    word = made
                    send.tap(made)
                } finally {
                    waiting = false
                }
            }
        }
    }
}

/** Add to Anki for [phrase], or null while Send to does not show or no card can be made. */
@Composable
private fun rememberBarAnki(
    phrase: String,
    card: ((meaning: String) -> SavedWord)?,
): BarAnki? {
    val send = (if (card != null) rememberCardSend(phrase) else null) ?: return null
    val current by rememberUpdatedState(card)
    return remember(phrase, send) { BarAnki(send) { meaning -> current!!(meaning) } }
}

/** One action of the phrase bar: an icon in the bar when [inBar], and always the icon with its name in the ▾ list. */
private class PhraseAction(
    val icon: ImageVector,
    @StringRes val label: Int,
    val tag: String,
    var inBar: Boolean = true,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** The ▾ button listing every action with its icon and name, for anyone unsure what an icon does. */
@Composable
private fun PhraseActionMenu(
    actions: List<PhraseAction>,
    onPicked: (PhraseAction) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("phrase_all_actions")) {
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(R.string.practice_all_actions),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(stringResource(action.label)) },
                    leadingIcon = { Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    enabled = action.enabled,
                    onClick = {
                        expanded = false
                        onPicked(action)
                        action.onClick()
                    },
                    modifier = Modifier.testTag("phrase_menu_${action.tag}"),
                )
            }
        }
    }
}

/**
 * The selection's meaning, shown right in the bar so no extra tap is needed to understand it. While
 * Meaning in this sentence (AI) is on, the AI's meaning in the sentence joins it, in the order
 * Show first picks, as on the word card (lion737, discussion #81, 2026-11-11).
 */
@Composable
private fun QuickTranslation(
    word: String,
    state: QuickMeaning,
    translate: suspend () -> String,
    meaningInSentence: (suspend () -> ContextMeaning)?,
    contextFirst: Boolean,
    withDictionary: Boolean = true,
    query: String = word,
) {
    val unavailable = stringResource(R.string.practice_translation_unavailable)
    LaunchedEffect(word, query) {
        state.dictionary =
            try {
                translate().ifBlank { null } ?: unavailable
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                unavailable
            }
        if (state.dictionary == unavailable) state.failed = true
    }
    if (meaningInSentence != null) {
        LaunchedEffect(word) {
            // Tapping more words grows the selection a word at a time: ask only where it stops.
            delay(QUICK_CONTEXT_MEANING_DELAY_MS)
            state.inContext =
                try {
                    (meaningInSentence() as? ContextMeaning.Found)?.text
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            state.asking = false
        }
    }
    val dictionary = state.dictionary
    val inContext = state.inContext
    val differs = dictionary != null && dictionary != unavailable && differsFromDictionary(inContext, dictionary)
    val big = if (differs && contextFirst) inContext else dictionary
    Text(
        big ?: stringResource(R.string.practice_translating),
        style = MaterialTheme.typography.titleMedium,
        color = if (big == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("phrase_quick_translation"),
    )
    val small =
        when {
            !differs -> null
            contextFirst && !withDictionary -> null
            contextFirst -> stringResource(R.string.practice_meaning_dictionary, dictionary.orEmpty())
            else -> stringResource(R.string.practice_meaning_in_sentence_under, inContext.orEmpty())
        }
    small?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("phrase_meaning_in_sentence"),
        )
    }
    if (state.asking && dictionary != null) {
        Text(
            stringResource(R.string.practice_meaning_in_sentence_loading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("phrase_meaning_in_sentence_loading"),
        )
    }
}

/** Under the bar after Add to Anki: the word card's lines about a send (a problem, the card's sound, Send again). */
@Composable
private fun WordCardStatusInBar(
    send: WordCardSend,
    word: SavedWord,
) {
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
        WordCardStatus(saved = false, send = send, word = word, known = null)
    }
}

/** What the bar shows of the selection's meaning, kept outside [QuickTranslation] so Add to Anki can send it. */
@Stable
internal class QuickMeaning(
    asking: Boolean,
) {
    var dictionary by mutableStateOf<String?>(null)
    var inContext by mutableStateOf<String?>(null)
    var asking by mutableStateOf(asking)

    /** The dictionary meaning could not be found: [dictionary] holds the "unavailable" note, not a meaning. */
    var failed by mutableStateOf(false)

    /**
     * The meaning Add to Anki puts on the card, as the word card saves it: waits for the dictionary
     * meaning and for the AI's meaning in the sentence, at most [QUICK_MEANING_CARD_WAIT_MS]. Null when
     * no meaning came.
     */
    suspend fun awaitForCard(
        contextFirst: Boolean,
        withDictionary: Boolean = true,
    ): String? {
        withTimeoutOrNull(QUICK_MEANING_CARD_WAIT_MS) { snapshotFlow { dictionary != null && !asking }.first { it } }
        val found = dictionary?.takeUnless { failed }
        return when {
            found != null -> combinedMeaning(inContext, found, contextFirst, withDictionary)
            else -> inContext
        }?.takeIf { it.isNotBlank() }
    }
}

/** How long Add to Anki waits for the bar's meanings before it gives up. */
private const val QUICK_MEANING_CARD_WAIT_MS = 25_000L

/** How long a selection must stay put before the bar asks the AI for its meaning in the sentence. */
private const val QUICK_CONTEXT_MEANING_DELAY_MS = 500L

private class PhraseBarPositionProvider(
    private val selection: Rect,
    private val avoid: IntRect?,
    private val minTop: Int,
    private val gap: Int,
    private val margin: Int,
    private val belowGap: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset =
        phraseBarPosition(
            selection =
                IntRect(
                    left = anchorBounds.left + selection.left.toInt(),
                    top = anchorBounds.top + selection.top.toInt(),
                    right = anchorBounds.left + selection.right.toInt(),
                    bottom = anchorBounds.top + selection.bottom.toInt(),
                ),
            popupWidth = popupContentSize.width,
            popupHeight = popupContentSize.height,
            windowWidth = windowSize.width,
            minTop = minTop,
            gap = gap,
            margin = margin,
            belowGap = belowGap,
            avoid = avoid,
            windowHeight = windowSize.height,
        )
}
