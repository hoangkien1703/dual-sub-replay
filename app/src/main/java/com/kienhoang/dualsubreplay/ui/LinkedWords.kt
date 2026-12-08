package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntRect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.GermanMorphology
import com.kienhoang.dualsubreplay.data.GrammarMatch
import com.kienhoang.dualsubreplay.data.GrammarMeaning
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordLinkStore
import com.kienhoang.dualsubreplay.data.WordLinks
import com.kienhoang.dualsubreplay.data.germanGrammar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Settings → Word learning → Light up matching words (owner pick 2026-12-08: off by default). While
 * on, a selection in one line of a subtitle lights up the words that carry it in the other line.
 */
internal const val LINKED_WORDS_PREFERENCE = "linked_word_glow"

internal fun readLinkedWords(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(LINKED_WORDS_PREFERENCE, false)

/** Settings → Word learning → Light up matching words. */
@Composable
internal fun LinkedWordsSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var enabled by remember { mutableStateOf(readLinkedWords(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" and the AI assistant change the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == LINKED_WORDS_PREFERENCE || key == null) enabled = readLinkedWords(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsSwitchRow(
        title = stringResource(R.string.settings_linked_words_title),
        description = stringResource(R.string.settings_linked_words_description),
        checked = enabled,
        onCheckedChange = {
            enabled = it
            preferences.edit().putBoolean(LINKED_WORDS_PREFERENCE, it).apply()
        },
        testTag = "linked_words_switch",
    )
}

/** How strongly linked words glow: lighter than the selection's 0.38, so the selection still reads as the selection. */
private const val LINKED_GLOW_ALPHA = 0.22f

/**
 * The selected words of one subtitle line, for the other line of the same subtitle to light up the
 * words that carry them (spec 2026-12-08-linked-word-glow). [line] is the selected line as shown,
 * [lineTokens] its words, and [start] until [end] the selected characters.
 */
internal data class LinkedTap(
    val owner: Any,
    val segmentId: Long,
    val translated: Boolean,
    val line: String,
    val lineTokens: List<AnalyzedToken>,
    val start: Int,
    val end: Int,
) {
    val phrase: String get() = line.substring(start, end)

    /** The selected words, in line order. */
    val words: List<AnalyzedToken> get() = lineTokens.filter { it.startIndex >= start && it.endIndex <= end }
}

/** What the tap bar answered for [phrase] of [owner]'s selection: its translation, and the AI's meaning while that is on. */
internal data class LinkedMeanings(
    val owner: Any,
    val phrase: String,
    val texts: List<String>,
)

/** Words an English translation of one word may start with that the line leaves out ("to eat" → "eat"). */
private val ENGLISH_LEADING_WORDS = setOf("to", "the", "a", "an")

/**
 * Where the words that carry [tap] are in the other line of its subtitle: [text], split into [tokens]
 * (the line's tap words) in [languageCode]. Only confident matches, as character ranges:
 *
 * 1. Links ([links], the Word colors links and the AI's word matching): from an original selection,
 *    the first linked phrase found exactly once in the translation; from a translation selection,
 *    each original word whose linked phrase is found once in the translation over the selection,
 *    when that original word is in its line only once.
 * 2. Else the tap bar's [meanings]: each answer, and each of its parts between `,` `;` `/` or new
 *    lines, found as whole words exactly once, or as the dictionary form of exactly one word.
 *
 * Nothing found means nothing lights up: never a position or substring guess.
 */
internal fun linkedSpans(
    tap: LinkedTap,
    meanings: List<String>,
    text: String,
    tokens: List<AnalyzedToken>,
    languageCode: String?,
    links: (translation: String) -> WordLinks?,
): List<IntRange> {
    if (text.isBlank() || tokens.isEmpty()) return emptyList()
    val linked =
        if (tap.translated) {
            originalWordsLinkedTo(tap, tokens, links(tap.line))
        } else {
            translationWordsLinkedTo(tap, text, tokens, links(text))
        }
    if (linked.isNotEmpty()) return linked
    return meaningAnswers(meanings).firstNotNullOfOrNull { answer -> onlySpanOf(answer, text, tokens, languageCode) }?.let(::listOf)
        ?: emptyList()
}

/** Original selected: for the phrase, or else for each selected word, its first linked phrase found once in [text]. */
private fun translationWordsLinkedTo(
    tap: LinkedTap,
    text: String,
    tokens: List<AnalyzedToken>,
    links: WordLinks?,
): List<IntRange> {
    links ?: return emptyList()
    val whole = links.phrasesFor(tap.phrase)
    val groups = if (whole.isNotEmpty()) listOf(whole) else tap.words.map { links.phrasesFor(it.text) }
    return groups
        .mapNotNull { phrases -> phrases.firstNotNullOfOrNull { phrase -> onlyPhraseSpan(phrase, text, tokens) } }
        .distinct()
}

/** Translation selected: the original words in [tokens] whose linked phrase lies once in the selected line, over the selection. */
private fun originalWordsLinkedTo(
    tap: LinkedTap,
    tokens: List<AnalyzedToken>,
    links: WordLinks?,
): List<IntRange> {
    links ?: return emptyList()
    val counts = tokens.groupingBy { it.text.lowercase(Locale.ROOT) }.eachCount()
    return tokens
        .filter { token ->
            counts[token.text.lowercase(Locale.ROOT)] == 1 &&
                links
                    .phrasesFor(token.text)
                    .firstNotNullOfOrNull { phrase -> onlyPhraseSpan(phrase, tap.line, tap.lineTokens) }
                    ?.let { span -> span.first < tap.end && span.last >= tap.start } == true
        }.map { it.startIndex until it.endIndex }
}

/** The bar's answers, whole and in their parts, each once, in order. */
internal fun meaningAnswers(meanings: List<String>): List<String> =
    meanings
        .flatMap { meaning -> listOf(meaning) + meaning.split(',', ';', '/', '\n', '、', '，', '；') }
        .map { it.trim() }
        .filter { answer -> answer.any(Char::isLetterOrDigit) }
        .distinctBy { it.lowercase(Locale.ROOT) }

/**
 * Where [answer] is in [text] as whole words, when exactly once; else, for an English line, without
 * a leading "to" / "the" / "a" / "an"; else, for one word, the one token whose dictionary form it is.
 */
private fun onlySpanOf(
    answer: String,
    text: String,
    tokens: List<AnalyzedToken>,
    languageCode: String?,
): IntRange? {
    onlyPhraseSpan(answer, text, tokens)?.let { return it }
    val words = answer.split(Regex("\\s+"))
    if (isEnglish(languageCode) && words.size > 1 && words.first().lowercase(Locale.ROOT) in ENGLISH_LEADING_WORDS) {
        onlyPhraseSpan(words.drop(1).joinToString(" "), text, tokens)?.let { return it }
    }
    if (words.size != 1) return null
    return tokens
        .filter { it.baseForm?.equals(answer, ignoreCase = true) == true }
        .singleOrNull()
        ?.let { it.startIndex until it.endIndex }
}

/** Where [phrase] covers whole words of [text], when it does so exactly once. */
private fun onlyPhraseSpan(
    phrase: String,
    text: String,
    tokens: List<AnalyzedToken>,
): IntRange? =
    LanguageAwareTokenizer
        .phraseSpans(text, tokens, phrase)
        .singleOrNull()
        ?.let { span -> tokens[span.first()].startIndex until tokens[span.last()].endIndex }

private fun isEnglish(languageCode: String?): Boolean =
    languageCode?.lowercase(Locale.ROOT)?.let { it == "en" || it.startsWith("en-") || it.startsWith("en_") } == true

/**
 * German separable verbs: both parts of every split verb ([GrammarMeaning.DE_TRENNBARES_VERB] in
 * [matches], "stehe … auf") that a part of lies in characters [start] until [end].
 */
internal fun separableVerbParts(
    matches: List<GrammarMatch>,
    start: Int,
    end: Int,
): List<IntRange> =
    matches
        .filter { match ->
            GrammarMeaning.DE_TRENNBARES_VERB in match.meanings && match.evidence.any { it.first < end && it.last >= start }
        }.flatMap { it.evidence }
        .distinct()

/** How one subtitle line relates to the shared selection. */
private enum class LinkRole {
    /** The selected line itself: only the other part of a German split verb lights up. */
    SELECTED,

    /** The other line of the same subtitle. */
    OTHER,
}

/**
 * One selectable subtitle line: [owner] identifies it, [segment] its subtitle, [translated] which line
 * of it this is, [lineLanguage] the third line's language (null for the other two), [tokens] its words.
 */
internal class LinkedLine(
    val owner: Any,
    val segment: SubtitleSegment?,
    val translated: Boolean,
    val lineLanguage: String?,
    val text: String,
    val tokens: List<AnalyzedToken>,
    val languageCode: String?,
)

/**
 * Shares this [line]'s [selected] words (null while none, or while a finger drags) with the other
 * line of its subtitle, and returns the characters of this line that light up for the selection in
 * [controller]: the words that carry the other line's selection, or the other part of a selected
 * German split verb. Found off the main thread. The third line neither shares nor lights up, and
 * nothing does while Light up matching words is off ([PhraseActions.linkedWords]).
 */
@Composable
internal fun rememberLinkedGlow(
    controller: PhraseSelectionController,
    line: LinkedLine,
    selected: IntRange?,
): List<IntRange> {
    val enabled = controller.actions.linkedWords
    val owner = line.owner
    val segment = line.segment
    val translated = line.translated
    val text = line.text
    val tokens = line.tokens
    val languageCode = line.languageCode
    LaunchedEffect(owner, selected, tokens, enabled) {
        if (enabled && selected != null && segment != null && line.lineLanguage == null && selected.last < tokens.size) {
            controller.share(
                LinkedTap(owner, segment.id, translated, text, tokens, tokens[selected.first].startIndex, tokens[selected.last].endIndex),
            )
        }
    }
    val lineLanguage = line.lineLanguage
    val tap = controller.linked
    val meanings = tap?.let(controller::meaningsFor).orEmpty()
    val role =
        when {
            !enabled || tap == null || segment == null || lineLanguage != null || tap.segmentId != segment.id -> null
            tap.owner === owner -> LinkRole.SELECTED
            tap.translated != translated -> LinkRole.OTHER
            else -> null
        }
    val glow by produceState(emptyList<IntRange>(), role, tap, meanings, text, tokens, languageCode) {
        value =
            if (role == null || tap == null) {
                emptyList()
            } else {
                withContext(Dispatchers.Default) { glowFor(role, tap, meanings, text, tokens, languageCode, translated) }
            }
    }
    return if (role == null) emptyList() else glow
}

private fun glowFor(
    role: LinkRole,
    tap: LinkedTap,
    meanings: List<String>,
    text: String,
    tokens: List<AnalyzedToken>,
    languageCode: String?,
    translated: Boolean,
): List<IntRange> {
    val german = !translated && LanguageAwareTokenizer.isGermanCode(languageCode)
    return when (role) {
        LinkRole.SELECTED ->
            if (german) germanVerbParts(text, tap.start, tap.end).filter { it.last < tap.start || it.first >= tap.end } else emptyList()
        LinkRole.OTHER -> {
            val spans = linkedSpans(tap, meanings, text, tokens, languageCode, WordLinkStore::links)
            if (german) (spans + spans.flatMap { germanVerbParts(text, it.first, it.last + 1) }).distinct() else spans
        }
    }
}

/** Both parts of a German split verb with a part in [start] until [end] of [line]; none while the German model loads. */
private fun germanVerbParts(
    line: String,
    start: Int,
    end: Int,
): List<IntRange> =
    GermanMorphology
        .sentence(line)
        ?.let(::germanGrammar)
        ?.let { separableVerbParts(it, start, end) }
        .orEmpty()

/** Draws [glow] (character ranges of a line [length] long) as a soft background in [color]. */
internal fun AnnotatedString.Builder.linkedGlow(
    glow: List<IntRange>,
    length: Int,
    color: Color,
) {
    glow
        .filter { !it.isEmpty() && it.first >= 0 && it.last < length }
        .forEach { addStyle(SpanStyle(background = color.copy(alpha = LINKED_GLOW_ALPHA)), it.first, it.last + 1) }
}

/** [annotated] with the selection from [start] to [end] (when there is one) over the soft [glow] of linked words. */
internal fun withSelectionAndGlow(
    annotated: AnnotatedString,
    start: Int?,
    end: Int?,
    glow: List<IntRange>,
    highlightColor: Color,
): AnnotatedString {
    if ((start == null || end == null) && glow.isEmpty()) return annotated
    return AnnotatedString
        .Builder(annotated)
        .apply {
            linkedGlow(glow, annotated.length, highlightColor)
            if (start != null && end != null) addStyle(SpanStyle(background = highlightColor.copy(alpha = 0.38f)), start, end)
        }.toAnnotatedString()
}

/** Where [glow] is drawn in the window, from the line's [layout] placed at [place]; null when nothing glows or it is not laid out. */
internal fun glowBoundsInWindow(
    glow: List<IntRange>,
    layout: TextLayoutResult?,
    place: LayoutCoordinates?,
): IntRect? {
    if (glow.isEmpty() || layout == null || place == null || !place.isAttached) return null
    val length = layout.layoutInput.text.length
    val box =
        glow
            .filter { !it.isEmpty() && it.first >= 0 && it.last < length }
            .map { layout.getPathForRange(it.first, it.last + 1).getBounds() }
            .reduceOrNull {
                all,
                next,
                ->
                Rect(minOf(all.left, next.left), minOf(all.top, next.top), maxOf(all.right, next.right), maxOf(all.bottom, next.bottom))
            }?.translate(place.positionInWindow())
            ?: return null
    return IntRect(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
}
