package com.kienhoang.dualsubreplay.ui

import android.widget.Toast
import android.widget.VideoView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.aiSubtitleLineContext
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.data.savedWordFrom
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

/** True while the AI assistant panel is open and enabled. */
@Composable
internal fun rememberAiPanelOpen(): Boolean {
    val host = LocalAiAssistant.current ?: return false
    val aiState by host.controller.state.collectAsStateWithLifecycle()
    return aiState.panelOpen && aiState.settings.enabled
}

/** Pauses [player] when the AI panel opens and keeps the AI panel's current line synced to the local video. */
@Composable
internal fun BindExploreAiContext(
    videoId: String,
    videoName: String,
    player: VideoView?,
    activeSegment: SubtitleSegment?,
    spoken: String?,
    target: String,
    onCurrentLine: (AiScreenLine?) -> Unit,
) {
    val aiPanelOpen = rememberAiPanelOpen()
    LaunchedEffect(aiPanelOpen) { if (aiPanelOpen) player?.pause() }
    LaunchedEffect(activeSegment, spoken, target, videoName) {
        onCurrentLine(localAiScreenLine(activeSegment, spoken, target, videoName))
    }
    DisposableEffect(videoId) { onDispose { onCurrentLine(null) } }
}

/** Word-card and tap-bar selection for one local video in Explore (no YouTube video id). */
internal fun localWordSelection(
    tap: WordTap,
    source: String,
    target: String,
): LearningWordSelection = learningSelection(tap, TranslationLanguages.normalize(source), target, videoId = null)

/** The local video line passed to the AI assistant panel so suggestions match the playing local video. */
internal fun localAiScreenLine(
    segment: SubtitleSegment?,
    spoken: String?,
    target: String,
    title: String,
): AiScreenLine? {
    val line = segment ?: return null
    val spokenLanguage = TranslationLanguages.displayName(spoken?.let(TranslationLanguages::normalize) ?: target)
    val targetLanguage = TranslationLanguages.displayName(target)
    return AiScreenLine(
        original = line.originalText,
        translation = line.translatedText,
        context =
            aiSubtitleLineContext(
                original = line.originalText,
                originalLanguage = spokenLanguage,
                translation = line.translatedText,
                translationLanguage = targetLanguage,
            ),
        videoTitle = title,
        spokenLanguage = spokenLanguage,
        targetLanguage = targetLanguage,
    )
}

/**
 * Pure builder for Local Video's tap-bar [PhraseActions], isolated from the YouTube player's
 * playback controller, languages, and subtitle list.
 */
@Suppress("LongParameterList")
internal fun buildLocalPhraseActions(
    source: String?,
    target: String,
    segments: List<SubtitleSegment>,
    autoPronounce: Boolean,
    pause: () -> Unit,
    play: () -> Unit,
    isPlaying: () -> Boolean,
    holdPlayModes: (Boolean) -> Unit,
    speak: (text: String, language: String) -> Unit,
    forgetSpeechUnless: (text: String, language: String) -> Unit,
    stopSpeech: () -> Unit,
    speechMessage: () -> String?,
    translateText: suspend (source: String, target: String, text: String) -> String,
    meaningInContext: (suspend (LearningWordSelection, List<SubtitleSegment>) -> ContextMeaning)?,
    saveSelection: (suspend (LearningWordSelection, String) -> SavedWord)?,
    openGoogleTranslate: (String) -> Unit,
    openDictionaries: (DictionaryLookup) -> Unit,
    meaningInSentenceFirst: Boolean = true,
    meaningWithDictionary: Boolean = true,
    readingInBar: Boolean = false,
    wordFormInBar: Boolean = DEFAULT_TAP_BAR_WORD_FORM,
    linkedWords: Boolean = false,
    buttons: Set<TapBarButton> = TapBarButton.entries.filterTo(LinkedHashSet()) { it.inBarByDefault },
    pickedFromList: (TapBarButton) -> Boolean = { false },
): PhraseActions {
    val normalizedSource = source?.let(TranslationLanguages::normalize)
    val languageFor: (Boolean, String?) -> String = { translated, lineLanguage ->
        lineLanguage ?: if (translated) target else normalizedSource ?: target
    }
    val selectSpoken: (String, String, Boolean) -> Unit = { text, language, singleWord ->
        if (speaksOnSelect(text, singleWord, autoPronounce)) {
            pause()
            speak(text, language)
        } else {
            forgetSpeechUnless(text, language)
        }
    }
    return PhraseActions(
        pause = pause,
        play = play,
        isPlaying = isPlaying,
        holdPlayModes = holdPlayModes,
        pronounce = { text, translated ->
            pause()
            speak(text, languageFor(translated, null))
        },
        select = { text, translated, singleWord ->
            selectSpoken(text, languageFor(translated, null), singleWord)
        },
        pronounceIn = { text, language ->
            pause()
            speak(text, language)
        },
        selectIn = selectSpoken,
        stopSpeech = stopSpeech,
        speechMessage = speechMessage,
        translate =
            normalizedSource?.let { spoken ->
                { text, translated ->
                    if (translated) translateText(target, spoken, text) else translateText(spoken, target, text)
                }
            },
        translateFrom = { text, language -> translateText(language, target, text) },
        meaningInSentence =
            if (normalizedSource != null && meaningInContext != null) {
                { tap -> meaningInContext(localWordSelection(tap, normalizedSource, target), segments) }
            } else {
                null
            },
        meaningInSentenceFirst = meaningInSentenceFirst,
        meaningWithDictionary = meaningWithDictionary,
        readingInBar = readingInBar,
        wordFormInBar = wordFormInBar,
        linkedWords = linkedWords,
        buttons = buttons,
        ankiCard =
            normalizedSource?.let { spoken ->
                { tap, meaning -> savedWordFrom(localWordSelection(tap, spoken, target), meaning, online = false) }
            },
        saveToPractice =
            if (normalizedSource != null && saveSelection != null) {
                { tap, meaning -> saveSelection(localWordSelection(tap, normalizedSource, target), meaning) }
            } else {
                null
            },
        pickedFromList = pickedFromList,
        openGoogleTranslate = openGoogleTranslate,
        openDictionaries = { text, translated, lineLanguage ->
            openDictionaries(DictionaryLookup(text, languageFor(translated, lineLanguage)))
        },
    )
}

/** Connects [controller] in Explore's local video player or on a web page to [player], [pronouncer], and the video's own languages. */
@Composable
@Suppress("LongParameterList")
internal fun BindLocalPhraseActions(
    controller: PhraseSelectionController,
    player: StudyTransport,
    playing: Boolean,
    source: String?,
    target: String,
    segments: List<SubtitleSegment>,
    autoPronounce: Boolean,
    actions: ExploreActions,
    pronouncer: WordPronouncer,
    onHoldPlayModes: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var dictionaryLookup by remember { mutableStateOf<DictionaryLookup?>(null) }
    dictionaryLookup?.let { lookup -> DictionaryChooserDialog(lookup) { dictionaryLookup = null } }
    // Resuming playback or switching subtitle languages drops any open tap bar.
    LaunchedEffect(controller, playing) { if (playing) controller.clearAll() }
    LaunchedEffect(controller, source, target) { controller.clearAll() }
    DisposableEffect(controller) {
        onDispose {
            controller.clearAll()
            onHoldPlayModes(false)
        }
    }
    SideEffect {
        val askAi = readMeaningInContext(context)
        controller.actions =
            buildLocalPhraseActions(
                source = source,
                target = target,
                segments = segments,
                autoPronounce = autoPronounce,
                pause = player.pause,
                play = player.play,
                isPlaying = player.isPlaying,
                holdPlayModes = onHoldPlayModes,
                speak = pronouncer::speak,
                forgetSpeechUnless = pronouncer::forgetUnless,
                stopSpeech = pronouncer::stop,
                speechMessage = { pronouncer.message },
                translateText = actions.translateText,
                meaningInContext = actions.meaningInContext.takeIf { askAi },
                saveSelection = actions.saveSelection,
                openGoogleTranslate = { text ->
                    when (sendToGoogleTranslate(context, text)) {
                        TranslateSendResult.SENT -> Unit
                        TranslateSendResult.NOT_INSTALLED ->
                            Toast.makeText(context, R.string.practice_google_translate_unavailable, Toast.LENGTH_LONG).show()
                        TranslateSendResult.CANNOT_RECEIVE ->
                            Toast.makeText(context, R.string.practice_google_translate_cannot_open, Toast.LENGTH_LONG).show()
                    }
                },
                openDictionaries = { lookup -> dictionaryLookup = lookup },
                meaningInSentenceFirst = readMeaningInContextFirst(context),
                meaningWithDictionary = readDictionaryMeaningShown(context),
                readingInBar = readTapBarReading(context),
                wordFormInBar = readTapBarWordForm(context),
                linkedWords = readLinkedWords(context),
                buttons = readTapBarButtons(context),
                pickedFromList = { button -> countPickedFromList(context.getSharedPreferences("dual_sub_preferences", 0), button) },
            )
    }
}
