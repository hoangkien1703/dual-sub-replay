package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.util.LruCache
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiReplyShape
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.assistant.aiTranslationModel
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.VocabularyRepository
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.data.learningSourceLanguage
import com.kienhoang.dualsubreplay.data.namedDecks
import com.kienhoang.dualsubreplay.data.savedWordFrom
import com.kienhoang.dualsubreplay.data.validClipRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** Words in sentences whose meaning in context is kept for this app run. */
private const val CONTEXT_MEANING_CACHE_SIZE = 200

/** A word card waits this long for the AI before showing only the dictionary meaning. */
private const val CONTEXT_MEANING_TIMEOUT_MS = 20_000L

/** A whole line's words take longer to answer than one word; it runs in the background. */
private const val LINE_MEANINGS_TIMEOUT_MS = 45_000L

/** How long a tapped word waits for the line's running request before it is asked on its own. */
private const val LINE_MEANING_WAIT_MS = 2_000L

/**
 * Coordinates word learning, word-link preparation, AI contextual meanings, line re-translation,
 * and vocabulary saving for [AppViewModel].
 */
internal class WordLearningController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val state: StateFlow<DualSubUiState>,
    private val vocabulary: VocabularyRepository,
    private val lineCorrections: LineCorrections,
    private val aiTransport: () -> AiHttpTransport,
    private val translateText: suspend (source: String, target: String, text: String) -> String,
    private val translateWordsForLinks: suspend (source: String, target: String, words: List<String>) -> List<String?>?,
    private val askOtherMeanings: suspend (source: String, target: String, word: String) -> List<String>,
    private val videoTitle: (String?) -> String?,
) {
    private val wordLinks =
        WordLinkPreparer(
            scope = scope,
            tokens = { text, language -> LanguageAwareTokenizer.tokenize(text, language) },
            translateWords = translateWordsForLinks,
        )

    private val sentenceRowTranslations = SentenceRowTranslations()

    /** Answers already given for a word in a sentence, so tapping it again costs no request. */
    private val contextMeanings = LruCache<String, String>(CONTEXT_MEANING_CACHE_SIZE)

    /** Requests for the meaning in a sentence still waiting for their answer, by [contextMeanings] key (main thread only). */
    private val contextMeaningRequests = HashMap<String, Deferred<ContextMeaning>>()

    /** Whole-line requests that fill [contextMeanings] (see LineMeanings.kt). */
    private val lineMeanings =
        LineMeanings(
            scope = scope,
            cached = contextMeanings::get,
            store = { key, meaning ->
                contextMeanings.put(key, meaning)
                // The answers say which words of the translation render each word: they color it too.
                sentenceRowTranslations.linkMeaning(key, meaning)
            },
            words = { sentence, language -> LanguageAwareTokenizer.tokenize(sentence, language).map { it.text } },
            ask = { system, user, urgent, onText ->
                val model =
                    withContext(Dispatchers.IO) {
                        application.aiTranslationModel(
                            state.value.aiTranslationModel,
                            AiTranslationThinking.OFF,
                            aiTransport(),
                            urgent,
                            AiReplyShape.PLAIN_TEXT,
                        )
                    }
                try {
                    model?.let { withTimeoutOrNull(LINE_MEANINGS_TIMEOUT_MS) { it.ask(system, user, onText) }.orEmpty() }
                } catch (_: IOException) {
                    ""
                }
            },
        )

    /**
     * Settings → Word colors with the translation line colored: finds which words of the translation
     * carry each original word of the lines about to play (spec 2026-12-07-better-word-colors). The
     * words go through the chosen translator in one request per few lines; with Match words with AI on
     * (off by default) the AI is also asked about the playing line.
     */
    fun prepareWordLinks(index: Int) {
        val current = state.value
        if (!current.wordLearningEnabled || current.wordLearningTarget == "original" || current.liveFallback) return
        val source = learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        wordLinks.prepare(current.segments, index, source, current.targetLanguage)
        if (!readAiWordMatching(application)) return
        val segment = current.segments.getOrNull(index) ?: return
        val tokens = LanguageAwareTokenizer.tokenize(segment.originalText, source)
        if (!needsWordLinks(segment, tokens, current.targetLanguage)) return
        val context = meaningContext(segment, translated = false, current.segments) ?: return
        val translation = context.translation ?: return
        sentenceRowTranslations.remember(
            translation,
            current.segments
                .filter { it.id == segment.id || (segment.sentence != null && it.sentence?.text == segment.sentence.text) }
                .mapNotNull { it.translatedText },
        )
        lineMeanings.prepare(context, source, current.targetLanguage)
    }

    /**
     * Settings → Word learning → Prepare meanings ahead (off by default: it spends the AI key on lines
     * nobody taps): asks for the meanings of the words of the line that starts playing.
     */
    fun prepareMeaningsAhead(index: Int) {
        if (!readMeaningInContext(application) || !readPrepareMeanings(application)) return
        val current = state.value
        if (current.liveFallback) return
        val segment = current.segments.getOrNull(index) ?: return
        val context = meaningContext(segment, translated = false, current.segments) ?: return
        val source = learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        lineMeanings.prepare(context, source, current.targetLanguage)
    }

    /** The word card's selection for [tap], in the languages and video now playing. */
    fun learningSelectionOf(tap: WordTap): LearningWordSelection {
        val current = state.value
        val source = learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        val selection =
            learningSelection(
                if (current.liveFallback) tap.copy(segment = null) else tap,
                source,
                current.targetLanguage,
                current.activeVideoId.takeUnless { current.liveFallback },
            )
        if (tap.language != null) return selection.withSecondLineAsThird(current)
        return current.withThirdLineOnScreen(selection)
    }

    /**
     * The card the tap bar's Add to Anki sends for [tap] with [meaning]: the one the word card sends
     * for the same words (lion737, Discussion #81, 2026-11-19: one tap instead of opening the word card).
     */
    fun ankiCard(
        tap: WordTap,
        meaning: String,
    ): SavedWord = savedWordFrom(learningSelectionOf(tap), meaning, online = false)

    /**
     * Saves a tap bar selection to Practice with [meaning] (a game controller's L1, lion737, #81,
     * 2026-12-09), as the word card's Save does: a word saved before keeps its deck and video example;
     * a new one gets the video example while [videoExample] is on and the line can be clipped, and
     * the deck the word card last used for its language when that deck still exists.
     */
    suspend fun saveFromTapBar(
        tap: WordTap,
        meaning: String,
        videoExample: Boolean,
    ): SavedWord = saveFromSelection(learningSelectionOf(tap), meaning, videoExample)

    suspend fun saveFromSelection(
        selection: LearningWordSelection,
        meaning: String,
        videoExample: Boolean,
    ): SavedWord {
        val words = vocabulary.words.value
        val existing = words.firstOrNull { it.id == savedWordFrom(selection, "", false).id }
        val canClip = validClipRange(selection.videoId, selection.segment?.startMs ?: -1, selection.segment?.endMs ?: -1)
        val deck =
            if (existing != null) {
                existing.deck
            } else {
                rememberedDeck(application, selection.wordLanguage)?.takeIf { it in namedDecks(words) }
            }
        return saveWord(selection, meaning, (existing?.online ?: videoExample) && canClip, deck)
    }

    /** [meaningInContext] for a selection in the bar above a subtitle line, before any word card opens. */
    suspend fun meaningInContext(tap: WordTap): ContextMeaning = meaningInContext(learningSelectionOf(tap))

    /** Translates [text] from a subtitle line: original lines into the target language, translated lines back. */
    suspend fun translateSubtitleText(
        text: String,
        translated: Boolean,
    ): String {
        val current = state.value
        val source = learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        return if (translated) {
            translateText(current.targetLanguage, source, text)
        } else {
            translateText(source, current.targetLanguage, text)
        }
    }

    /** Translates [text] from a line in [language] of its own (the third line) into the target language. */
    suspend fun translateLineText(
        text: String,
        language: String,
    ): String = translateText(language, state.value.targetLanguage, text)

    /**
     * Google's other meanings of a tapped [word], into the language [translateSubtitleText] or, for a
     * line in [lineLanguage] of its own, [translateLineText] translates it.
     */
    suspend fun otherMeanings(
        word: String,
        translated: Boolean,
        lineLanguage: String?,
    ): List<String> {
        val current = state.value
        val source = lineLanguage ?: learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        return if (translated && lineLanguage == null) {
            askOtherMeanings(current.targetLanguage, source, word)
        } else {
            askOtherMeanings(source, current.targetLanguage, word)
        }
    }

    /**
     * Translate again (Settings → Word learning → Translate again with AI, off by default): asks the
     * AI for a new translation of [segment]'s whole sentence, with the lines around it, and keeps it
     * in place of the translator's from now on. Runs only on the learner's tap.
     */
    suspend fun translateLineAgain(segment: SubtitleSegment): TranslateAgainResult {
        val current = state.value
        val context = meaningContext(segment, false, current.segments) ?: return TranslateAgainResult.FAILED
        val model =
            withContext(Dispatchers.IO) {
                // The learner is waiting: it goes ahead of background requests.
                application.aiTranslationModel(
                    current.aiTranslationModel,
                    AiTranslationThinking.OFF,
                    aiTransport(),
                    urgent = true,
                    shape = AiReplyShape.PLAIN_TEXT,
                )
            } ?: return TranslateAgainResult.NO_KEY
        val source = learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        val (system, user) = translateAgainRequest(context, source, current.targetLanguage)
        val reply =
            try {
                withTimeoutOrNull(TRANSLATE_AGAIN_TIMEOUT_MS) { model.ask(system, user) }
            } catch (_: IOException) {
                null
            }
        val better = cleanTranslateAgainReply(reply, context.sentence, context.translation) ?: return TranslateAgainResult.FAILED
        lineCorrections.put(current.targetLanguage, rowTranslationTexts(segment).first(), better)
        return TranslateAgainResult.DONE
    }

    suspend fun translateSelection(selection: LearningWordSelection): String =
        translateText(selection.wordLanguage, selection.meaningLanguage, selection.meaningQuery())

    suspend fun translateWord(word: String): String {
        val current = state.value
        val source = current.resolvedSourceLanguage ?: current.sourcePreference.takeUnless { it == "auto" } ?: "en"
        return translateText(source, current.targetLanguage, word)
    }

    /**
     * The tapped word's meaning in its sentence, from the AI assistant's service, while Settings →
     * Word learning → Meaning in this sentence (AI) is on (see WordMeaningInContext.kt).
     */
    suspend fun meaningInContext(
        selection: LearningWordSelection,
        segments: List<SubtitleSegment>? = null,
    ): ContextMeaning {
        if (!readMeaningInContext(application)) return ContextMeaning.None
        val contextSegments = segments ?: if (selection.videoId != null) state.value.segments else emptyList()
        val context = meaningContext(selection, contextSegments) ?: return ContextMeaning.None
        val word = selection.token.text.trim()
        val key = contextMeaningKey(word, context, selection.wordLanguage, selection.meaningLanguage)
        contextMeanings.get(key)?.let { return ContextMeaning.Found(it) }
        // A word tapped in an original line: once one request has answered every word of that line,
        // its other words show at once (lion737, #81, 2026-11-15). A request already running for the
        // line (the first tap's, or Prepare meanings ahead) is waited for briefly; after that the word
        // is asked on its own, ahead of background requests (lion737, #81, 2026-11-20: 22 s).
        val wholeLine = !selection.isPhrase && !selection.translated
        if (wholeLine) {
            lineMeanings
                .awaitWord(word, context, selection.wordLanguage, selection.meaningLanguage, LINE_MEANING_WAIT_MS)
                ?.let { return ContextMeaning.Found(it) }
        }
        // The bar above the line and the word card ask for the same selection: one request serves both,
        // and it finishes even when the bar closes first.
        val request =
            contextMeaningRequests[key] ?: scope
                .async {
                    try {
                        askMeaningInContext(selection, context)
                    } finally {
                        contextMeaningRequests.remove(key)
                    }
                }.also { contextMeaningRequests[key] = it }
        val found = request.await()
        if (found is ContextMeaning.Found) {
            contextMeanings.put(key, found.text)
            // The tapped word is answered first, then the line's other words in a second request.
            if (wholeLine) lineMeanings.prepare(context, selection.wordLanguage, selection.meaningLanguage, urgent = true)
        }
        return found
    }

    suspend fun saveWord(
        selection: LearningWordSelection,
        meaning: String,
        online: Boolean,
        deck: String? = null,
    ): SavedWord =
        vocabulary.save(
            savedWordFrom(state.value.withThirdLineOnScreen(selection), meaning, online, videoTitle(selection.videoId)).copy(deck = deck),
        )

    private suspend fun askMeaningInContext(
        selection: LearningWordSelection,
        context: MeaningContext,
    ): ContextMeaning {
        val model =
            withContext(Dispatchers.IO) {
                // The learner is waiting for this word: it goes ahead of background requests.
                application.aiTranslationModel(
                    state.value.aiTranslationModel,
                    AiTranslationThinking.OFF,
                    aiTransport(),
                    urgent = true,
                    shape = AiReplyShape.PLAIN_TEXT,
                )
            } ?: return ContextMeaning.NoKey
        val word = selection.token.text.trim()
        val (system, user) = contextMeaningRequest(word, context, selection.wordLanguage, selection.meaningLanguage, selection.isPhrase)
        val reply =
            try {
                withTimeoutOrNull(CONTEXT_MEANING_TIMEOUT_MS) { model.ask(system, user) }
            } catch (_: IOException) {
                null
            }
        return cleanContextMeaning(reply, selection.isPhrase)?.let(ContextMeaning::Found) ?: ContextMeaning.None
    }
}
