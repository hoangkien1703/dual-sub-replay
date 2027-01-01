package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebBrowserSessionTest {
    private fun fakeActions(translate: (String, String, List<String>) -> List<String?> = { _, _, lines -> lines.map { "tr:$it" } }) =
        ExploreActions(
            transcribe = { _, _ -> AiSubtitlePart("", emptyList()) },
            translate = { src, tgt, lines -> translate(src, tgt, lines) },
            selectWord = {},
        )

    @Test
    fun savedLanguagesWinInEitherArrivalOrderAndChangingThemReusesCachedTracks() =
        runTest(UnconfinedTestDispatcher()) {
            val actions = fakeActions { src, dst, lines -> lines.map { "$src-$dst:$it" } }
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            val cue = "WEBVTT\n\n00:00.000 --> 00:04.000\n"
            val english = "https://example.test/track_eng_3.ass?token=xyz"
            val vietnamese = "https://example.test/track_vie_18.ass"
            session.onVideoState(true, 1000, 5000, false)
            session.onSubtitlePayload("", cue + "Xin chào", vietnamese)
            assertEquals(WebSubtitleTier.NONE, session.tier)
            session.onSubtitlePayload("", cue + "Hello", english)
            session.onSubtitlePayload("", cue + "Xin chào", vietnamese)
            session.onActiveCue("Xin chào", "vi")
            assertEquals("en-vi:Hello", session.currentOverlaySegment()?.translatedText)

            session.updateLanguages("vi", "ja")
            assertEquals("vi-ja:Xin chào", session.currentOverlaySegment()?.translatedText)
            session.updateLanguages("vi", "fr")
            assertEquals("vi-fr:Xin chào", session.currentOverlaySegment()?.translatedText)
            session.updateLanguages("de", "fr")
            assertNull(session.currentOverlaySegment())
            session.onPageNavigated()
            session.updateLanguages("en", "vi")
            assertTrue(session.trackCues.isEmpty())
        }

    @Test
    fun trackThatArrivesInPartsKeepsShowingLinesAndItsTranslations() =
        runTest(UnconfinedTestDispatcher()) {
            val asked = mutableListOf<String>()
            val actions =
                fakeActions { _, _, lines ->
                    asked += lines
                    lines.map { "tr:$it" }
                }
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            session.onVideoState(true, 1000, 60_000, false)
            session.onTextTrackCues("en", """[{"s":0,"e":4000,"t":"One"}]""")
            assertEquals("tr:One", session.currentOverlaySegment()?.translatedText)

            session.onTextTrackCues("en", """[{"s":0,"e":4000,"t":"One"},{"s":30000,"e":34000,"t":"Two"}]""")
            session.onActiveCue("Two", "en")
            assertEquals("tr:One", session.currentOverlaySegment()?.translatedText)
            session.onVideoState(true, 31_000, 60_000, false)
            assertEquals("tr:Two", session.currentOverlaySegment()?.translatedText)
            assertEquals(listOf("One", "Two"), asked)
        }

    @Test
    fun partsThatArriveDuringATranslationAreTranslatedToo() =
        runTest(UnconfinedTestDispatcher()) {
            val firstReply = CompletableDeferred<Unit>()
            val actions =
                ExploreActions(
                    transcribe = { _, _ -> AiSubtitlePart("", emptyList()) },
                    translate = { _, _, lines ->
                        if ("One" in lines) firstReply.await()
                        lines.map { "tr:$it" }
                    },
                    selectWord = {},
                )
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            session.onVideoState(true, 1000, 60_000, false)
            session.onTextTrackCues("en", """[{"s":0,"e":4000,"t":"One"}]""")
            session.onTextTrackCues("en", """[{"s":0,"e":4000,"t":"One"},{"s":30000,"e":34000,"t":"Two"}]""")
            firstReply.complete(Unit)
            assertEquals(listOf("tr:One", "tr:Two"), session.trackSegments().map { it.translatedText })
        }

    @Test
    fun subtitleFilesThatArriveInPiecesKeepEveryLineAndAskForEachTranslationOnce() =
        runTest(UnconfinedTestDispatcher()) {
            val asked = mutableListOf<String>()
            val actions =
                fakeActions { _, _, lines ->
                    asked += lines
                    lines.map { "tr:$it" }
                }
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            session.onVideoState(true, 1_000, 60_000, false)
            val head = "WEBVTT\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:"
            session.onSubtitlePayload("en", head + "0\n\n00:01.000 --> 00:03.000\n<i>One</i>", "https://a.test/en/1.vtt")
            session.onSubtitlePayload("en", head + "540000\n\n00:01.000 --> 00:03.000\nTwo", "https://a.test/en/2.vtt")
            session.onTextTrackCues("en", """[{"s":1000,"e":3000,"t":"<i>One</i>"}]""", "subtitles:English:")
            assertEquals(listOf("One" to 1_000L, "Two" to 7_000L), session.trackSegments().map { it.originalText to it.startMs })
            assertEquals(listOf("tr:One", "tr:Two"), session.trackSegments().map { it.translatedText })
            assertEquals(listOf("One", "Two"), asked)
        }

    @Test
    fun readingChoicesAreStagedAndNeverToggleAnotherSite() =
        runTest {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.autoHost = "books.example"
            val draft = PageTranslationDraft(session, "other.example")
            assertEquals(0, draft.mode)
            assertEquals(false, draft.automatic)
            draft.swap()
            draft.mode = 2
            draft.scale = 125
            assertEquals("en", session.readerSource)
            assertEquals(0, session.readerMode)
            assertEquals(false, session.bilingualReadEnabled)
            draft.applyTo(session)
            assertEquals("vi", session.readerSource)
            assertEquals("en", session.readerTarget)
            assertEquals(2, session.readerMode)
            assertEquals(125, session.readerScale)
            assertEquals("books.example", session.autoHost)
            assertTrue(session.bilingualReadEnabled)
            draft.automatic = true
            draft.applyTo(session)
            assertEquals("other.example", session.autoHost)
            draft.automatic = false
            draft.applyTo(session)
            assertNull(session.autoHost)
            session.setBilingualRead(false)
        }

    @Test
    fun aLanguagePickedWhileThePageLoadsReplacesTheSitesOldOne() =
        runTest {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.pageStarted("books.example")
            session.chooseSourceLanguage("ja")
            session.pageStarted("other.example")
            session.chooseSourceLanguage("fr")
            session.pageStarted("books.example")
            assertEquals("ja", session.readerSource)
            val draft = PageTranslationDraft(session, session.novel.host)
            draft.choose(true, "ko")
            draft.applyTo(session)
            assertEquals("ko" to "vi", session.novel.languages["books.example"])
            session.setBilingualRead(false)
        }

    @Test
    fun articleControlsAndPageLanguageAreIndependentOfVideoLanguages() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.onTextTrackCues("en-US", """[{"s":0,"e":2000,"t":"Hello"}]""")
            session.onTextTrackCues("vi", """[{"s":0,"e":2000,"t":"Xin chào"}]""")
            session.chooseSourceLanguage("de")
            session.chooseTargetLanguage("fr")
            session.setBilingualRead(true)
            session.onBilingualBlocks(session.readerRun, "es", """[{"id":"${session.readerRun}_1_0","text":"Text"}]""")
            assertEquals("de", session.readerSource)
            assertEquals("fr", session.readerTarget)
            assertEquals("en", session.resolvedSourceCode())
            assertEquals("vi", session.targetLanguage)
            assertEquals("tr:Hello", session.trackSegments().single().translatedText)
        }

    @Test
    fun trackLabelsWinOverFileHintsAndAutoPrefersAnotherLanguageThanTheTarget() =
        runTest(UnconfinedTestDispatcher()) {
            assertEquals("ko", webTrackLanguage("ko-KR", "movie.en.vtt"))
            assertEquals("fr", webTrackLanguage("", "https://files.test/track?lang=fra"))
            assertEquals("ja", webTrackLanguage("", "movie.jpn.srt"))
            assertEquals("es", webTrackLanguage("Spanish"))
            val session = WebBrowserSession(fakeActions(), this, "auto", "vi") {}
            session.onTextTrackCues("vi", """[{"s":0,"e":2000,"t":"Xin chào"}]""")
            session.onTextTrackCues("ja", """[{"s":0,"e":2000,"t":"こんにちは"}]""")
            assertEquals("ja", session.resolvedSourceCode())
            assertEquals("tr:こんにちは", session.trackSegments().single().translatedText)
        }

    @Test
    fun attachesLocalSubtitleFileAndTranslatesWithoutAi() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 2_000L, durationMs = 30_000L, paused = false)

            val srt =
                """
                1
                00:00:01,000 --> 00:00:04,000
                Hello world
                """.trimIndent()
            val error = session.useSubtitleText(srt, "clip.en.srt")

            assertNull(error)
            assertEquals(WebSubtitleTier.FILE, session.tier)
            val overlay = session.currentOverlaySegment()
            assertEquals("Hello world", overlay?.originalText)
            assertEquals("tr:Hello world", overlay?.translatedText)
        }

    @Test
    fun theTapBarGetsThePagesOwnLinesAndPausesItsVideo() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 2_000L, durationMs = 30_000L, paused = false)
            assertNull(session.useSubtitleText("1\n00:00:01,000 --> 00:00:04,000\nHello world", "clip.en.srt"))

            val line = session.trackSegments().single()
            assertEquals("Hello world", line.originalText)
            assertEquals("tr:Hello world", line.translatedText)
            assertEquals(1_000L..4_000L, line.startMs..line.endMs)
            assertTrue(webStudyPauseScript(true).contains("__dsrStudyPause?.(true)"))
        }

    @Test
    fun rejectsPlainTextSubtitleFileWithoutTimestamps() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            val error = session.useSubtitleText("Just plain text without timestamps", "notes.txt")
            assertEquals(R.string.explore_file_no_times, error)
            assertEquals(WebSubtitleTier.NONE, session.tier)
        }

    @Test
    fun previewCuesCannotClaimOrReplaceTheTranslatedDialogue() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 1_500L, durationMs = 30_000L, paused = false)
            val preview = "WEBVTT\n\n00:00.000 --> 00:05.000\nsprite.webp#xywh=0,0,160,90"
            session.onSubtitlePayload("en", preview)
            assertEquals(WebSubtitleTier.NONE, session.tier)

            session.onSubtitlePayload("en", "[Events]\nDialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Hello")
            session.onSubtitlePayload("en", preview)
            assertEquals(WebSubtitleTier.TRACK, session.tier)
            assertEquals("Hello", session.trackSegments().single().originalText)
            assertEquals("tr:Hello", session.currentOverlaySegment()?.translatedText)
        }

    @Test
    fun fileTierIsNotOverwrittenByIncomingTrackOrDomCaptions() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 1_500L, durationMs = 30_000L, paused = false)
            val srt = "1\n00:00:01,000 --> 00:00:03,000\nManual line"
            assertNull(session.useSubtitleText(srt, "movie.en.srt"))

            session.onSubtitlePayload("en", "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nPage track")
            session.onDomCaption("DOM line")
            assertEquals(WebSubtitleTier.FILE, session.tier)
            assertEquals("Manual line", session.currentOverlaySegment()?.originalText)

            session.clearFileSubtitles()
            assertEquals(WebSubtitleTier.NONE, session.tier)
        }

    @Test
    fun subtitleOffsetShiftsMatchingAndClampsToMaxRange() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, initialSource = "en", initialTarget = "vi") {}
            session.onVideoState(present = true, positionMs = 1_000L, durationMs = 60_000L, paused = false)
            val srt = "1\n00:00:02,000 --> 00:00:04,000\nDelayed line"
            assertNull(session.useSubtitleText(srt, "movie.en.srt"))

            assertNull(session.currentOverlaySegment())
            session.shiftSubtitleOffset(1_500L)
            assertEquals("Delayed line", session.currentOverlaySegment()?.originalText)

            session.shiftSubtitleOffset(100_000L)
            assertEquals(SUBTITLE_SYNC_MAX_MS, session.subtitleOffsetMs)
            session.resetSubtitleOffset()
            assertEquals(0L, session.subtitleOffsetMs)
        }

    @Test
    fun seekVideoScriptClampsNegativePositionsToZero() {
        assertTrue(webSeekVideoScript(-500L).contains("__dsrSeekVideo(0)"))
        assertTrue(webSeekVideoScript(12_345L).contains("__dsrSeekVideo(12345)"))
    }

    @Test
    fun readerRetriesOnlyMissingTextAndWaitsForDomAcknowledgment() =
        runTest(UnconfinedTestDispatcher()) {
            val batches = mutableListOf<List<String>>()
            var applied = emptyMap<String, String>()
            val session =
                WebBrowserSession(
                    fakeActions { _, _, lines ->
                        batches.add(lines)
                        lines.map { if (it == "Second" && batches.size == 1)null else "tr:$it" }
                    },
                    this,
                    "en",
                    "vi",
                ) { applied = it }
            session.setBilingualRead(true)
            val run = session.readerRun
            session.onBilingualBlocks(run, "en", """[{"id":"${run}_1_0","text":"First"},{"id":"${run}_2_0","text":"Second"}]""")
            testScheduler.advanceUntilIdle()
            assertEquals(listOf(listOf("First", "Second"), listOf("Second")), batches)
            assertEquals(2, applied.size)
            assertTrue(session.readerStatus != R.string.reader_done)
            session.onRendered(run, 2)
            assertEquals(R.string.reader_done, session.readerStatus)
            session.onPageNavigated()
            session.onRendered(run, 1)
            assertEquals(0, session.readerStatus)
        }

    @Test
    fun readerReportsNoTextSameLanguageAndFailure() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions { _, _, _ -> error("offline") }, this, "en", "vi") {}
            session.setBilingualRead(true)
            testScheduler.advanceUntilIdle()
            assertEquals(R.string.reader_empty, session.readerStatus)

            fun send(lang: String) {
                val run = session.readerRun
                session.onBilingualBlocks(run, lang, """[{"id":"${run}_1_0","text":"Passage"}]""")
            }
            send("vi")
            assertEquals(R.string.reader_same, session.readerStatus)
            session.chooseSourceLanguage("en")
            session.setBilingualRead(true)
            send("vi")
            testScheduler.advanceUntilIdle()
            assertEquals(R.string.status_translation_unavailable_retry, session.readerStatus)
        }

    private fun WebBrowserSession.at(
        positionMs: Long,
        durationMs: Long = 120_000L,
    ) = onVideoState(present = true, positionMs = positionMs, durationMs = durationMs, paused = false)

    @Test
    fun aFinishedLineStaysThroughAPauseAndGoesInALongSilence() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.at(1_000L)
            session.onTextTrackCues(
                "en",
                """[{"s":1000,"e":3000,"t":"One"},{"s":11000,"e":13000,"t":"Two"},{"s":60000,"e":62000,"t":"Three"}]""",
            )

            fun shown(positionMs: Long): String? {
                session.at(positionMs)
                return session.currentOverlaySegment()?.originalText
            }
            assertNull(shown(500L))
            assertEquals("One", shown(2_000L))
            assertEquals("One", shown(10_900L))
            assertEquals("Two", shown(11_000L))
            assertEquals("Two", shown(18_000L))
            assertNull(shown(18_100L))
            assertNull(shown(59_900L))
            assertEquals("Three", shown(60_000L))
        }

    @Test
    fun aPageThatClearsItsLineKeepsThePanelShowing() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.at(10_000L)
            session.onDomCaption("Hello there")
            session.at(12_000L)
            session.onDomCaption("")
            assertEquals("Hello there", session.currentOverlaySegment()?.originalText)
            assertEquals("tr:Hello there", session.currentOverlaySegment()?.translatedText)
            session.at(17_500L)
            assertNull(session.currentOverlaySegment())
        }

    @Test
    fun linesAPageShowsOneByOneMakeAListThatCanBePlayedAgain() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.at(10_000L)
            session.onDomCaption("I")
            session.onDomCaption("I know")
            session.at(12_000L)
            session.onDomCaption("")
            session.at(13_000L)
            session.onDomCaption("So do we")
            assertEquals(listOf("I know", "So do we"), session.trackSegments().map { it.originalText })
            assertEquals(listOf("tr:I know", "tr:So do we"), session.trackSegments().map { it.translatedText })
            assertEquals(listOf(9_700L, 12_700L), session.trackSegments().map { it.startMs })

            // Played again from the list: the page shows the same line, and the list does not grow.
            session.at(9_700L)
            session.onDomCaption("")
            assertEquals(0, session.currentLineIndex())
            session.at(10_100L)
            session.onDomCaption("I")
            session.onDomCaption("I know")
            assertEquals(2, session.trackSegments().size)
            assertEquals(0, session.currentLineIndex())

            session.onPageNavigated()
            assertTrue(session.trackSegments().isEmpty())
        }

    @Test
    fun aLineWhoseTranslationFailedIsAskedForAgainWithTheNext() =
        runTest(UnconfinedTestDispatcher()) {
            var works = false
            val session =
                WebBrowserSession(fakeActions { _, _, lines -> lines.map { if (works) "tr:$it" else null } }, this, "en", "vi") {}
            session.at(10_000L)
            session.onDomCaption("One")
            assertTrue(session.translationFailed)
            works = true
            session.at(13_000L)
            session.onDomCaption("Two")
            assertEquals(listOf("tr:One", "tr:Two"), session.trackSegments().map { it.translatedText })
        }

    @Test
    fun aCueTheBrowserAnnouncesKeepsItsOwnTimes() =
        runTest(UnconfinedTestDispatcher()) {
            val session = WebBrowserSession(fakeActions(), this, "en", "vi") {}
            session.at(5_200L)
            session.onActiveCue("Hello", "en", 5_000L, 7_000L)
            assertEquals(5_000L..7_000L, session.trackSegments().single().let { it.startMs..it.endMs })
            session.at(6_000L)
            assertEquals("Hello", session.currentOverlaySegment()?.originalText)
        }

    @Test
    fun aTrackSentPieceByPieceBuildsOneListAndAnotherTrackReplacesIt() {
        fun cue(
            start: Long,
            text: String,
        ) = RawCaptionCue(start, start + 2_000L, text)
        val first = listOf(cue(0L, "One"), cue(3_000L, "Two"))
        val both = joinTrackParts(first, listOf(cue(3_000L, "Two"), cue(6_000L, "Three")))
        assertEquals(listOf("One", "Two", "Three"), both.map { it.text })
        assertSame(both, joinTrackParts(both, first))
        val other = listOf(cue(100L, "Uno"), cue(3_100L, "Dos"))
        assertEquals(other, joinTrackParts(both, other))
    }
}
