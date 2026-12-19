package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LiveAudioSentencesTest {
    @Test fun externalAudioCannotReplaceYouTubeOrAcceptLateAudioAfterStop() {
        val external = LiveAudioSession()
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        external.start(LiveAudioRequest("local"))
        external.sentence("local", "First", "en", 100)
        external.stop(clearSentences = false)
        external.sentence("local", "Late", "en", 200)
        assertEquals(listOf("First"), external.sentences.value.map { it.text })
        assertTrue(LiveAudioCaptionBridge.listening("abcdefghijk"))
        assertTrue(LiveAudioCaptionBridge.sentences.value.isEmpty())
        external.start(LiveAudioRequest("browser"))
        external.problem("local", AiSubtitleProblem.NO_SPEECH)
        assertTrue(external.listening("browser"))
        assertTrue(external.sentences.value.isEmpty())
    }

    @After fun stop() = LiveAudioCaptionBridge.stop()

    @Test fun sentencesAreKeptInOrderForTheVideoBeingCaptioned() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        LiveAudioCaptionBridge.sentence("abcdefghijk", " Hello there. ", "en", 1_000)
        LiveAudioCaptionBridge.sentence("anotherVid1", "Not this one.", "en", 2_000)
        LiveAudioCaptionBridge.sentence("abcdefghijk", "  ", "en", 3_000)
        LiveAudioCaptionBridge.sentence("abcdefghijk", "How are you?", "en", 4_000)
        val sentences = LiveAudioCaptionBridge.sentences.value
        assertEquals(listOf("Hello there.", "How are you?"), sentences.map { it.text })
        assertTrue(sentences[0].number < sentences[1].number)
    }

    @Test fun onlyTheNewestSentencesAreKeptAndStoppingClearsThem() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        repeat(LIVE_SENTENCES_KEPT + 5) { LiveAudioCaptionBridge.sentence("abcdefghijk", "Line $it.", null, it.toLong()) }
        val sentences = LiveAudioCaptionBridge.sentences.value
        assertEquals(LIVE_SENTENCES_KEPT, sentences.size)
        assertEquals("Line ${LIVE_SENTENCES_KEPT + 4}.", sentences.last().text)
        LiveAudioCaptionBridge.stop()
        assertTrue(LiveAudioCaptionBridge.sentences.value.isEmpty())
    }

    @Test fun anotherVideoStartsWithAnEmptyList() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        LiveAudioCaptionBridge.sentence("abcdefghijk", "Hello.", "en", 1_000)
        LiveAudioCaptionBridge.start(LiveAudioRequest("anotherVid1"))
        assertTrue(LiveAudioCaptionBridge.sentences.value.isEmpty())
    }

    @Test fun theOriginalLanguageListMarksTheOneAiLiveChoiceWhileListeningOrStopped() {
        // "AI live translate (Gemini 4)" was removed (owner 2026-12-12): only "AI live real-time (Gemini)" is left.
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        val captions = DualSubUiState(activeVideoId = "abcdefghijk", sourcePreference = "auto")
        assertEquals(LIVE_AI_CHOICE, sourceChoiceSelection(captions.copy(liveAudio = LiveAudioCaptionBridge.status.value)))
        LiveAudioCaptionBridge.problem("abcdefghijk", AiSubtitleProblem.VIDEO_UNAVAILABLE)
        assertFalse(LiveAudioCaptionBridge.listening("abcdefghijk"))
        assertTrue(LiveAudioCaptionBridge.replacesCaptions("abcdefghijk"))
        assertEquals(LIVE_AI_CHOICE, sourceChoiceSelection(captions.copy(liveAudio = LiveAudioCaptionBridge.status.value)))
        LiveAudioCaptionBridge.stop()
        assertEquals("auto", sourceChoiceSelection(captions.copy(liveAudio = LiveAudioCaptionBridge.status.value)))
    }

    @Test fun noLiveTranslateChoiceIsLeftInAnyInterfaceLanguage() {
        val folders = File("src/main/res").listFiles().orEmpty()
        var checked = 0
        for (folder in folders) {
            val file = File(folder, "strings_live_audio.xml")
            if (!file.exists()) continue
            checked++
            assertFalse(file.path, "live_audio_translate_choice" in file.readText())
        }
        assertTrue(checked > 0)
    }

    @Test fun aiLiveCaptionsDisplayImmediatelyBeforeLanguageIsDetected() {
        val aiSample =
            LiveCaptionSample("Hello world", 1L, 500L, present = true, videoId = "abcdefghijk", languageCode = null, aiAudio = true)
        val key = liveTranslationKey(aiSample, "abcdefghijk", "vi")
        assertEquals(AUTO_LIVE_LANGUAGE, key?.language)
        assertEquals("Hello world", key?.text)
        // Non-AI live captions without a language still wait for a language code.
        assertNull(liveTranslationKey(aiSample.copy(aiAudio = false), "abcdefghijk", "vi"))
    }

    @Test fun bridgeCarriesTentativeStartReactively() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        LiveAudioCaptionBridge.show("abcdefghijk", "Hello world now", "en", 1_200L, tentativeStart = 6)
        assertEquals(6, LiveAudioCaptionBridge.line.value?.tentativeStart)
        assertEquals(6, LiveAudioCaptionBridge.liveSample("abcdefghijk")?.tentativeStart)
    }

    @Test fun aBusyGeminiIsTriedAgainAfterLongerWaits() {
        // Owner ask 2026-12-12: no error screen after three quick tries.
        val waits = generateSequence(0) { it + 1 }.map(::liveAudioRetryWaitMs).takeWhile { it != null }.toList()
        assertEquals(listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L), waits.take(5))
        assertTrue(waits.drop(5).all { it == 30_000L })
        assertEquals(13, waits.size)
        assertNull(liveAudioRetryWaitMs(13))
    }

    @Test fun retryingShowsOnlyWhileListening() {
        val status = LiveAudioCaptionStatus("abcdefghijk", LiveAudioPhase.LISTENING, retrying = true)
        val listening = DualSubUiState(activeVideoId = "abcdefghijk", liveAudio = status)
        assertTrue(listening.liveAudioRetrying())
        assertFalse(listening.copy(activeVideoId = "bcdefghijkl").liveAudioRetrying())
        assertFalse(listening.copy(liveAudio = status.copy(retrying = false)).liveAudioRetrying())
    }

    @Test fun theListLeavesOutSentencesAlreadyOnTheLiveLine() {
        val sentences =
            listOf(
                LiveSentenceLine(1, "This is a bill that Lindsey had spent years on.", "Đây là dự luật."),
                LiveSentenceLine(2, "Darlene picked up the torch and finished the work that her brother began.", "Darlene nhặt ngọn đuốc."),
            )
        // Owner screenshot 2026-12-12: the live line and the list's first row were the same sentence.
        val line = "Darlene picked up the torch and finished the work that her brother began."
        assertEquals(listOf(1L), sentencesBelowLine(line, sentences).map { it.number })
        // A new line that has moved on keeps every sentence in the list.
        assertEquals(listOf(1L, 2L), sentencesBelowLine("And now the next speaker", sentences).map { it.number })
        // No live line (stopped, or none yet): the whole list.
        assertEquals(listOf(1L, 2L), sentencesBelowLine(null, sentences).map { it.number })
        // A line that begins with the end of a sentence and goes on still hides that sentence.
        assertEquals(
            listOf(1L),
            sentencesBelowLine("torch and finished the work that her brother began. Today we", sentences).map { it.number },
        )
    }

    @Test fun theLiveLineShowsOnlyTheTranslationsOfItsOwnSentences() {
        val sentences =
            listOf(
                LiveSentenceLine(1, "Because we have 6 minutes each, be quick.", "Vì mỗi người có 6 phút, hãy nhanh."),
                LiveSentenceLine(2, "I will say this.", "Tôi sẽ nói điều này."),
                LiveSentenceLine(3, "There are a number of members.", null),
            )
        // PR 391's screenshot (2026-12-12): a new line showed the last line's translation.
        assertNull(lineTranslation("there are a number of members that look to my right", sentences.take(1)))
        assertEquals("Tôi sẽ nói điều này.", lineTranslation("I will say this. There are a number", sentences))
        assertEquals(
            "Vì mỗi người có 6 phút, hãy nhanh. Tôi sẽ nói điều này.",
            lineTranslation("6 minutes each, be quick. I will say this.", sentences),
        )
        assertNull(lineTranslation("There are a number of members. And", sentences))
        assertNull(lineTranslation(null, sentences))
    }
}
