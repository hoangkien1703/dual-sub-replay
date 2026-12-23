package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for Local Video Tap Bar pause, language isolation, and AI line context (jhonecard, #81). */
class ExplorePhraseActionsTest {
    private val arabicLine = SubtitleSegment(0L, 1_000L, 4_000L, "مرحبا بالعالم", "Olá mundo")

    @Test
    fun tappingAWordPausesLocalPlaybackAndDismissingResumesIt() {
        var playing = true
        var pauseCalls = 0
        var playCalls = 0
        var held = false
        val controller = PhraseSelectionController()
        controller.actions =
            buildLocalPhraseActions(
                source = "ar",
                target = "pt",
                segments = listOf(arabicLine),
                autoPronounce = false,
                pause = {
                    pauseCalls++
                    playing = false
                },
                play = {
                    playCalls++
                    playing = true
                },
                isPlaying = { playing },
                holdPlayModes = { held = it },
                speak = { _, _ -> },
                forgetSpeechUnless = { _, _ -> },
                stopSpeech = {},
                speechMessage = { null },
                translateText = { _, _, _ -> "" },
                meaningInContext = null,
                saveSelection = null,
                openGoogleTranslate = {},
                openDictionaries = {},
            )

        val owner = Any()
        assertTrue(controller.select(owner, 0..0))
        assertEquals(1, pauseCalls)
        assertFalse(playing)
        assertTrue(held)

        controller.dismiss()
        assertEquals(1, playCalls)
        assertTrue(playing)
        assertFalse(held)
    }

    @Test
    fun dictionariesPronunciationTranslationAndContextUseLocalVideoLanguages() =
        runTest {
            val spokenCalls = mutableListOf<Pair<String, String>>()
            val dictionaryCalls = mutableListOf<DictionaryLookup>()
            val translateCalls = mutableListOf<Triple<String, String, String>>()
            val contextSelections = mutableListOf<Pair<LearningWordSelection, List<SubtitleSegment>>>()
            var pauseCalls = 0
            val segments = listOf(arabicLine)

            val actions =
                buildLocalPhraseActions(
                    source = "ar",
                    target = "pt",
                    segments = segments,
                    autoPronounce = true,
                    pause = { pauseCalls++ },
                    play = {},
                    isPlaying = { false },
                    holdPlayModes = {},
                    speak = { text, lang -> spokenCalls += text to lang },
                    forgetSpeechUnless = { _, _ -> },
                    stopSpeech = {},
                    speechMessage = { null },
                    translateText = { source, target, text ->
                        translateCalls += Triple(source, target, text)
                        "$source->$target:$text"
                    },
                    meaningInContext = { selection, list ->
                        contextSelections += selection to list
                        ContextMeaning.Found("${selection.wordLanguage}->${selection.meaningLanguage}")
                    },
                    saveSelection = null,
                    openGoogleTranslate = {},
                    openDictionaries = { dictionaryCalls += it },
                )

            // Original Arabic word -> Arabic dictionaries, Arabic pronunciation, ar->pt translation & context
            actions.openDictionaries("مرحبا", false, null)
            actions.pronounce("مرحبا", false)
            assertEquals("ar->pt:مرحبا", actions.translate?.invoke("مرحبا", false))
            val origTap = WordTap(AnalyzedToken("مرحبا", 0, 5, PartOfSpeech.OTHER), arabicLine, translated = false)
            assertEquals(ContextMeaning.Found("ar->pt"), actions.meaningInSentence?.invoke(origTap))

            // Translated Portuguese word -> Portuguese dictionaries, Portuguese pronunciation, pt->ar translation & context
            actions.openDictionaries("Olá", true, null)
            actions.pronounce("Olá", true)
            assertEquals("pt->ar:Olá", actions.translate?.invoke("Olá", true))
            val transTap = WordTap(AnalyzedToken("Olá", 0, 3, PartOfSpeech.OTHER), arabicLine, translated = true)
            assertEquals(ContextMeaning.Found("pt->ar"), actions.meaningInSentence?.invoke(transTap))

            // Third-line English word -> English dictionaries, English pronunciation, en->pt translation
            actions.openDictionaries("hello", true, "en")
            actions.pronounceIn("hello", "en")
            assertEquals("en->pt:hello", actions.translateFrom?.invoke("hello", "en"))

            assertEquals(
                listOf(
                    DictionaryLookup("مرحبا", "ar"),
                    DictionaryLookup("Olá", "pt"),
                    DictionaryLookup("hello", "en"),
                ),
                dictionaryCalls,
            )
            assertEquals(listOf("مرحبا" to "ar", "Olá" to "pt", "hello" to "en"), spokenCalls)
            assertEquals(3, pauseCalls)
            assertEquals(
                listOf(Triple("ar", "pt", "مرحبا"), Triple("pt", "ar", "Olá"), Triple("en", "pt", "hello")),
                translateCalls,
            )
            assertEquals(2, contextSelections.size)
            assertEquals(segments, contextSelections[0].second)
            assertNull(contextSelections[0].first.videoId)
            assertEquals("ar", actions.ankiCard?.invoke(origTap, "olá")?.wordLanguage)
            assertEquals("pt", actions.ankiCard?.invoke(origTap, "olá")?.meaningLanguage)
        }

    @Test
    fun switchingVideoLanguageUpdatesNormalizedLanguageCodesImmediately() {
        val dictionaries = mutableListOf<DictionaryLookup>()
        val hebrewActions =
            buildLocalPhraseActions(
                source = "iw",
                target = "en",
                segments = emptyList(),
                autoPronounce = false,
                pause = {},
                play = {},
                isPlaying = { false },
                holdPlayModes = {},
                speak = { _, _ -> },
                forgetSpeechUnless = { _, _ -> },
                stopSpeech = {},
                speechMessage = { null },
                translateText = { _, _, _ -> "" },
                meaningInContext = null,
                saveSelection = null,
                openGoogleTranslate = {},
                openDictionaries = { dictionaries += it },
            )
        hebrewActions.openDictionaries("שלום", false, null)
        assertEquals(listOf(DictionaryLookup("שלום", "he")), dictionaries)
    }

    @Test
    fun localAiScreenLineUsesLocalVideoLanguagesAndTitle() {
        val line = localAiScreenLine(arabicLine, spoken = "ar", target = "pt", title = "Lesson 1.mp4")
        assertEquals("مرحبا بالعالم", line?.original)
        assertEquals("Olá mundo", line?.translation)
        assertEquals("Lesson 1.mp4", line?.videoTitle)
        assertTrue(line?.context.orEmpty().contains("Arabic"))
        assertTrue(line?.context.orEmpty().contains("Portuguese"))
        assertNull(localAiScreenLine(null, spoken = "ar", target = "pt", title = "Lesson 1.mp4"))
    }
}
