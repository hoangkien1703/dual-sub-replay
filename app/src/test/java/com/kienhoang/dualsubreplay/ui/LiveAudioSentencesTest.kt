package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAudioSentencesTest {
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

    @Test fun aSentenceKeepsGeminisOwnTranslation() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk", target = "vi"))
        LiveAudioCaptionBridge.sentence("abcdefghijk", "Hello there.", "en", 1_000, translated = " Xin chào. ")
        LiveAudioCaptionBridge.sentence("abcdefghijk", "How are you?", "en", 2_000, translated = " ")
        val sentences = LiveAudioCaptionBridge.sentences.value
        assertEquals("Xin chào.", sentences[0].translated)
        assertNull(sentences[1].translated)
    }

    @Test fun aNewTargetLanguageRestartsOnlyALiveTranslateRequest() {
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk", target = "vi"))
        LiveAudioCaptionBridge.retarget("ja")
        assertEquals("ja", LiveAudioCaptionBridge.request.value?.target)
        LiveAudioCaptionBridge.start(LiveAudioRequest("abcdefghijk"))
        LiveAudioCaptionBridge.retarget("ja")
        assertNull(LiveAudioCaptionBridge.request.value?.target)
    }

    @Test fun theTwoWaysAreToldApartSoPickingTheOtherStartsAgain() {
        val translate = LiveAudioRequest("abcdefghijk", target = "vi", fallback = false)
        val transcribe = LiveAudioRequest("abcdefghijk")
        LiveAudioCaptionBridge.start(translate)
        assertTrue(LiveAudioCaptionBridge.listening(translate))
        assertFalse(LiveAudioCaptionBridge.listening(transcribe))
        assertTrue(LiveAudioCaptionBridge.status.value?.liveTranslate == true)
        LiveAudioCaptionBridge.problem("abcdefghijk", AiSubtitleProblem.VIDEO_UNAVAILABLE)
        assertTrue(LiveAudioCaptionBridge.status.value?.liveTranslate == true)
        LiveAudioCaptionBridge.start(transcribe)
        assertFalse(LiveAudioCaptionBridge.status.value?.liveTranslate == true)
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

    @Test fun liveTranscriptCopyFormatsChronologicalLines() {
        val text =
            formatLiveTranscriptForCopy(
                listOf(
                    LiveSentenceLine(1, "First line.", "Dòng đầu."),
                    LiveSentenceLine(2, "Second line.", null),
                ),
            )
        assertEquals("First line.\nDòng đầu.\n\nSecond line.", text)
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
