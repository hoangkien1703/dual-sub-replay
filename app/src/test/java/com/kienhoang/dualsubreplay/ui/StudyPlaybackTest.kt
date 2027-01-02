package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.PageTokenMode
import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPlaybackTest {
    private val lines =
        listOf(
            SubtitleSegment(1, 1_000, 3_000, "first"),
            SubtitleSegment(2, 3_500, 5_000, "second"),
            SubtitleSegment(3, 9_000, 10_000, "third"),
        )

    /** Plays [driver] from [fromMs] to [toMs] in 33 ms ticks, as the page reports them, and returns what it asked for. */
    private fun play(
        driver: StudyPlaybackDriver,
        settings: StudySettings,
        fromMs: Long,
        toMs: Long,
        session: String = "s1",
        newWordLines: Set<Int> = emptySet(),
        active: Boolean = true,
    ): List<Pair<Long, StudyAction>> {
        val asked = mutableListOf<Pair<Long, StudyAction>>()
        var time = fromMs
        while (time <= toMs) {
            driver.tick(StudyTick("abcdefghijk", time, session, false, lines, settings, newWordLines, active))?.let { asked += time to it }
            time += 33
        }
        return asked
    }

    private fun tick(
        driver: StudyPlaybackDriver,
        settings: StudySettings,
        timeMs: Long,
        session: String = "s1",
        paused: Boolean = false,
        videoId: String = "abcdefghijk",
    ): StudyAction? = driver.tick(StudyTick(videoId, timeMs, session, paused, lines, settings))

    @Test
    fun replacingAnIndexCannotMoveTheLoopToDifferentWords() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings()

        fun at(
            time: Long,
            rows: List<SubtitleSegment>,
            session: String = "a",
        ) = driver.tick(StudyTick("abcdefghijk", time, session, false, rows, settings, loopLineId = 1))

        assertNull(at(1_250, lines))
        val changed = listOf(lines[0].copy(originalText = "other", startMs = 950, endMs = 1_700), lines[1])
        assertNull(at(1_900, changed))
        assertEquals(StudyAction.PlayFrom(1_000), at(2_999, changed))
        assertNull(at(1_000, lines, "b"))
        val newIds = lines.map { it.copy(id = it.id + 3) }
        assertEquals(StudyAction.PlayFrom(1_000), at(2_999, newIds, "b"))
    }

    @Test
    fun verifiedChangeOnSecondPassIsReleasedOnceAfterThirdOrOnSeek() {
        val driver = StudyPlaybackDriver()
        val refresh = ReplayRefresh()
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 3)
        repeat(3) { pass ->
            val session = "pass$pass"
            tick(driver, settings, 1_100, session)
            assertFalse(refresh.update(driver.repeating, "a", 1))
            if (pass == 1) {
                assertTrue(refresh.defer("a", 1))
                tick(driver, settings, 1_500, session, paused = true)
                assertFalse(refresh.update(driver.repeating, "a", 1))
            }
            tick(driver, settings, 2_000, session)
            val action = tick(driver, settings, 2_990, session)
            assertEquals(if (pass == 2) null else StudyAction.PlayFrom(1_000), action)
            assertEquals(pass == 2, refresh.update(driver.repeating, "a", 1))
        }
        assertFalse(refresh.update(false, "a", 1))
        refresh.update(true, "a", 1)
        assertTrue(refresh.defer("a", 1))
        assertFalse(refresh.update(false, "b", 2))
        refresh.update(true, "b", 2)
        assertTrue(refresh.defer("b", 2))
        assertTrue(refresh.update(false, "b", 2))
        assertFalse(refresh.update(false, "b", 2))
    }

    @Test
    fun aPausedPageScrubCancelsTheScheduledRepeatButAnInternalSeekKeepsIt() {
        fun scheduledSeek(session: String): Boolean {
            val scripts = mutableListOf<String>()
            val controller = YouTubeWebController().apply { bindScripts { scripts += it } }
            val waits = ArrayDeque<() -> Unit>()
            val runner = StudyPlaybackRunner(controller, schedule = { _, step -> waits += step })
            runner.state = DualSubUiState(activeVideoId = "abcdefghijk", segments = lines)
            runner.settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 2, repeatPause = RepeatPause.TWO_SECONDS)
            for (time in 1000..2970 step 33) runner.onSecond("abcdefghijk", time / 1000f, "start")
            assertEquals(1, waits.size)
            runner.onPaused(true)
            runner.onSecond("abcdefghijk", 1f, "internal")
            if (session != "internal") runner.onSecond("abcdefghijk", 3.6f, session)
            scripts.clear()
            waits.removeFirst()()
            return scripts.isNotEmpty()
        }
        assertTrue(scheduledSeek("internal"))
        assertFalse(scheduledSeek("page:scrub"))
    }

    private fun longAnchor(connector: String): StudyTick {
        val text = "We reached home before dark $connector we had dinner."
        val cut = text.indexOf(connector)
        val row =
            lines.first().copy(
                originalText = text.take(cut).trimEnd(),
                sentence = SentenceSlice(text, listOf(cut), 0),
                words = listOf(SubtitleWord("dark", 2000, 3000)),
            )
        return StudyTick("video", 1200, "a", false, listOf(row, lines[1].copy(startMs = 3000)), StudySettings(), englishSenseGroups = true)
    }

    @Test
    fun longTrailingAnchorLeavesTheNextConjunctionOutOfTheLoop() {
        val input = longAnchor("and").copy(loopLineId = 1)
        val driver = StudyPlaybackDriver()
        assertNull(driver.tick(input))
        assertNull(driver.tick(input.copy(timeMs = 2729)))
        assertEquals(StudyAction.PlayFrom(1000), driver.tick(input.copy(timeMs = 2730)))
        assertEquals(3000L, input.segments.first().endMs)
        assertEquals(3000L, input.segments[0].words[0].endMs)
        assertEquals(100L, input.copy(englishSenseGroups = false).replayLead(0))
        assertEquals(100L, input.copy(segments = listOf(input.segments.first().copy(endMs = 2800))).replayLead(0))
    }

    @Test
    fun relativeClauseGetsMoreLeadOnlyOnTheReturningPass() {
        val input = longAnchor("where").copy(settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 2))
        val driver = StudyPlaybackDriver()
        assertNull(driver.tick(input))
        assertEquals(350L, input.replayLead(0))
        assertEquals(StudyAction.PlayFrom(1000), driver.tick(input.copy(timeMs = 2650)))
        val lastPass = input.copy(sessionId = "own")
        assertNull(driver.tick(lastPass))
        assertNull(driver.tick(lastPass.copy(timeMs = 2650)))
        assertTrue(driver.repeating)
        assertNull(driver.tick(lastPass.copy(timeMs = 2900)))
        assertFalse(driver.repeating)
    }

    @Test
    fun normalPlayAsksForNothing() {
        assertEquals(emptyList<Pair<Long, StudyAction>>(), play(StudyPlaybackDriver(), StudySettings(), 0, 11_000))
    }

    @Test
    fun pauseAfterLinePausesOnceJustBeforeEachLineEnds() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.PAUSE_AFTER_LINE)
        val asked = play(driver, settings, 900, 11_000)
        assertEquals(listOf(StudyAction.Pause, StudyAction.Pause, StudyAction.Pause), asked.map { it.second })
        assertEquals(3_000 - STUDY_PAUSE_LEAD_MS, asked[0].first, 33.0)
        assertEquals(5_000 - STUDY_PAUSE_LEAD_MS, asked[1].first, 33.0)
        // Playing on after the pause goes to the next line instead of pausing again.
        val again = StudyPlaybackDriver()
        assertEquals(StudyAction.Pause, play(again, settings, 900, 2_913).last().second)
        assertNull(tick(again, settings, 2_950))
    }

    @Test
    fun aSeekTheUserMadeStartsAgainWithoutPausingFirst() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.PAUSE_AFTER_LINE)
        play(driver, settings, 900, 3_000)
        // Tapping the first line again plays it, and pauses at its end once more.
        val again = play(driver, settings, 1_000, 3_000, session = "s2")
        assertEquals(listOf(StudyAction.Pause), again.map { it.second })
        // Landing near a line's end does not pause straight away.
        assertEquals(emptyList<Pair<Long, StudyAction>>(), play(driver, settings, 4_950, 5_000, session = "s3"))
    }

    @Test
    fun repeatEachLinePlaysALineTheChosenNumberOfTimes() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 3)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        // The driver's own seek lands as a new page session: the line plays again.
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 1_000, 3_000, session = "s2").map { it.second })
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 3_400, session = "s3").map { it.second })
        // The next line starts its own count.
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_500, 5_000, session = "s3").map { it.second })
    }

    @Test
    fun foreverLoopsALineUntilTheLearnerMovesOn() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = STUDY_REPEAT_FOREVER)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        // Far past any count: each of the driver's own seeks plays the line once more.
        repeat(8) { round ->
            val session = "loop$round"
            assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 1_000, 3_000, session = session).map { it.second })
        }
        // A tap on another line (a seek the driver did not ask for) loops that line instead.
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_500, 5_000, session = "tap").map { it.second })
    }

    @Test
    fun tappingTheNextLineNeverTakesTheVideoBackToTheOldOne() {
        // Back-to-back lines, as YouTube's auto captions often are.
        val joined = listOf(SubtitleSegment(1, 1_000, 3_000, "first"), SubtitleSegment(2, 3_000, 5_000, "second"))
        for (count in listOf(2, STUDY_REPEAT_FOREVER)) {
            val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = count)
            val driver = StudyPlaybackDriver()

            fun at(
                timeMs: Long,
                session: String,
            ) = driver.tick(StudyTick("abcdefghijk", timeMs, session, false, joined, settings))
            var time = 900L
            while (time <= 2_500) {
                assertNull(at(time, "s1"))
                time += 33
            }
            driver.learnerSeek(3_000)
            // A tick from before the seek, then the page reporting the new time before its seek event.
            assertNull(at(2_533, "s1"))
            assertNull("count $count", at(3_000, "s1"))
            assertNull(at(3_033, "s2"))
            // The tapped line is the one that repeats.
            val asked = mutableListOf<StudyAction>()
            time = 3_066
            while (time <= 5_000) {
                at(time, "s2")?.let { asked += it }
                time += 33
            }
            assertEquals("count $count", listOf(StudyAction.PlayFrom(3_000)), asked)
        }
    }

    @Test
    fun aCountedRepeatMovesOnWhenTheSeekLandsTwiceOrEarly() {
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 2)
        val driver = StudyPlaybackDriver()
        // Line two ends: it plays once more.
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_400, 5_000).map { it.second })
        // The seek lands 200 ms early, in the gap after line one, and the page reports it as two sessions.
        assertNull(tick(driver, settings, 3_300, session = "s2"))
        assertNull(tick(driver, settings, 3_333, session = "s3"))
        // Line two plays its second time, then the video goes on to line three: no third play.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 3_366, 9_500, session = "s3").map { it.second })
    }

    @Test
    fun aSeekLandingEarlyInTheLineBeforeDoesNotRepeatThatLine() {
        val joined = listOf(SubtitleSegment(1, 1_000, 3_000, "first"), SubtitleSegment(2, 3_000, 5_000, "second"))
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 3)
        val driver = StudyPlaybackDriver()
        // Line one plays; the learner taps line two.
        assertNull(driver.tick(StudyTick("abcdefghijk", 1_500, "s1", false, joined, settings)))
        driver.learnerSeek(3_000)
        val asked = mutableListOf<StudyAction>()
        // The tapped line's seek lands 250 ms early, inside line one.
        var time = 2_750L
        while (time <= 5_000) {
            driver.tick(StudyTick("abcdefghijk", time, "s2", false, joined, settings))?.let { asked += it }
            time += 33
        }
        assertEquals(listOf(StudyAction.PlayFrom(3_000)), asked)
    }

    @Test
    fun aSlidingTranscriptWindowNeitherLoopsACountNorGoesBackALine() {
        // The segments are a window that slides with playback, also back after a repeat: the same
        // line has another index from one tick to the next (seen on a real video, 2026-11-04).
        val joined =
            listOf(
                SubtitleSegment(1, 1_000, 3_000, "first"),
                SubtitleSegment(2, 3_000, 5_000, "second"),
                SubtitleSegment(3, 5_000, 7_000, "third"),
            )
        val settings = StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 2)
        val driver = StudyPlaybackDriver()
        var slid = false

        fun from(
            fromMs: Long,
            toMs: Long,
            session: String,
        ): List<StudyAction> {
            val asked = mutableListOf<StudyAction>()
            var time = fromMs
            while (time <= toMs) {
                slid = !slid
                val window = if (slid) joined.drop(1) else joined
                driver.tick(StudyTick("abcdefghijk", time, session, false, window, settings))?.let { asked += it }
                time += 33
            }
            return asked
        }
        driver.learnerSeek(3_000)
        assertEquals(listOf(StudyAction.PlayFrom(3_000)), from(3_000, 5_000, "s2"))
        // The second play goes on to the next line, which gets its own two plays.
        assertEquals(listOf(StudyAction.PlayFrom(5_000)), from(3_000, 7_000, "s3"))
        assertEquals(emptyList<StudyAction>(), from(5_000, 7_500, "s4"))
    }

    private fun practiceList(vararg picked: SubtitleSegment) =
        LinePracticeList("abcdefghijk", picked.map { it.toPracticeLine() }, token = 1)

    private fun practiceTicks(
        driver: StudyPlaybackDriver,
        settings: StudySettings,
        list: LinePracticeList?,
        fromMs: Long,
        toMs: Long,
        session: String,
        paused: Boolean = false,
    ): List<StudyAction> {
        val asked = mutableListOf<StudyAction>()
        var time = fromMs
        while (time <= toMs) {
            driver.tick(StudyTick("abcdefghijk", time, session, paused, lines, settings, practice = list))?.let { asked += it }
            time += 33
        }
        return asked
    }

    @Test
    fun pickedLinesPlayOneAfterAnotherWithTheRepeatCountThenPause() {
        val driver = StudyPlaybackDriver()
        // Play mode Normal: the picked lines still use the repeat count.
        val settings = StudySettings(repeatCount = 2)
        val list = practiceList(lines[0], lines[2])
        // Practice starts at the first picked line, also from a paused video.
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), practiceTicks(driver, settings, list, 6_000, 6_000, "s1", paused = true))
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), practiceTicks(driver, settings, list, 1_000, 3_000, "s2"))
        // Its second play ends: the unpicked line is skipped.
        assertEquals(listOf(StudyAction.PlayFrom(9_000)), practiceTicks(driver, settings, list, 1_000, 3_000, "s3"))
        assertEquals(listOf(StudyAction.PlayFrom(9_000)), practiceTicks(driver, settings, list, 9_000, 10_000, "s4"))
        // After the last play of the last line the video pauses, and the list says it ended.
        assertEquals(listOf(StudyAction.Pause), practiceTicks(driver, settings, list, 9_000, 10_000, "s5"))
        assertEquals(1L, driver.takePracticeEnd())
        // Until the panel lets the list go, the ended list starts nothing again.
        assertEquals(emptyList<StudyAction>(), practiceTicks(driver, settings, list, 10_000, 11_000, "s5"))
    }

    @Test
    fun pickedLinesWaitBetweenPlaysAndForeverGoesRoundAgain() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(repeatCount = STUDY_REPEAT_FOREVER, repeatPause = RepeatPause.TWO_SECONDS)
        val list = practiceList(lines[0], lines[1])
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), practiceTicks(driver, settings, list, 0, 0, "s1"))
        assertEquals(listOf(StudyAction.PlayFromAfter(3_500, 2_000)), practiceTicks(driver, settings, list, 1_000, 3_000, "s2"))
        assertEquals(listOf(StudyAction.PlayFromAfter(1_000, 2_000)), practiceTicks(driver, settings, list, 3_500, 5_000, "s3"))
        assertNull(driver.takePracticeEnd())
    }

    @Test
    fun aTappedLineOrASeekOfTheLearnersOwnEndsThePickedLines() {
        val settings = StudySettings(repeatCount = 3)
        val list = practiceList(lines[0], lines[2])
        val tapped = StudyPlaybackDriver()
        practiceTicks(tapped, settings, list, 0, 0, "s1")
        practiceTicks(tapped, settings, list, 1_000, 2_000, "s2")
        tapped.learnerSeek(3_500)
        assertEquals(1L, tapped.takePracticeEnd())
        // The tapped line plays on normally.
        assertEquals(emptyList<StudyAction>(), practiceTicks(tapped, settings, list, 3_500, 11_000, "s3"))

        val sought = StudyPlaybackDriver()
        practiceTicks(sought, settings, list, 0, 0, "s1")
        practiceTicks(sought, settings, list, 1_000, 2_000, "s2")
        assertEquals(emptyList<StudyAction>(), practiceTicks(sought, settings, list, 6_000, 11_000, "bar"))
        assertEquals(1L, sought.takePracticeEnd())
    }

    @Test
    fun linePracticeKeepsPicksPerVideoAndStartsThemInVideoOrder() {
        val practice = LinePractice()
        practice.toggle("abcdefghijk", lines[2].toPracticeLine())
        practice.toggle("abcdefghijk", lines[0].toPracticeLine())
        practice.toggle("abcdefghijk", lines[1].toPracticeLine())
        practice.toggle("abcdefghijk", lines[1].toPracticeLine())
        assertEquals(setOf(1L, 3L), practice.pickedLines("abcdefghijk").keys)
        assertTrue(practice.pickedLines("zzzzzzzzzzz").isEmpty())
        practice.start("abcdefghijk")
        val list = practice.list!!
        assertEquals(listOf(1_000L, 9_000L), list.lines.map { it.startMs })
        practice.ended(list.token + 1)
        assertEquals(list, practice.list)
        practice.ended(list.token)
        assertNull(practice.list)
        // Picking on another video starts its own picks.
        practice.toggle("zzzzzzzzzzz", lines[1].toPracticeLine())
        assertEquals(setOf(2L), practice.pickedLines("zzzzzzzzzzz").keys)
        assertTrue(practice.pickedLines("abcdefghijk").isEmpty())
    }

    @Test
    fun readFirstStopsAtTheStartOfEachLine() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.READ_FIRST)
        val start = play(driver, settings, 0, 1_000)
        assertEquals(listOf(StudyAction.PauseAt(1_000 + STUDY_READ_OFFSET_MS)), start.map { it.second })
        // Played on, the line's end stops at the next line's start.
        val next = play(driver, settings, 1_020, 3_000, session = "s2")
        assertEquals(listOf(StudyAction.PauseAt(3_500 + STUDY_READ_OFFSET_MS)), next.map { it.second })
        // The last line has no next one, so the video pauses at its end.
        val last = play(driver, settings, 9_020, 10_000, session = "s3")
        assertEquals(listOf(StudyAction.Pause), last.map { it.second })
    }

    @Test
    fun listenFirstPausesAfterEachLineAndHidesSubtitlesWhilePlaying() {
        val settings = StudySettings(playMode = StudyPlayMode.LISTEN_FIRST)
        assertEquals(StudyAction.Pause, play(StudyPlaybackDriver(), settings, 900, 3_000).single().second)
        assertEquals(CaptionVisibility.PAUSED, studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.LISTEN_FIRST))
        assertEquals(CaptionVisibility.NEVER, studyCaptionVisibility(CaptionVisibility.NEVER, StudyPlayMode.LISTEN_FIRST))
        assertEquals(CaptionVisibility.ALWAYS, studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.PAUSE_AFTER_LINE))
    }

    @Test
    fun listenFirstReplayPlaysEachLineAgainWithSubtitlesThenGoesOn() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.LISTEN_FIRST, listenFirstReplay = true)
        // The line ends without subtitles: it starts again, now with them.
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        assertTrue(driver.showsLinesWhilePlaying)
        // The second time it ends the video plays on, and the next line hides its subtitles again.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 3_400, session = "s2").map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_430, 5_000, session = "s2").map { it.second })
        assertEquals(
            CaptionVisibility.ALWAYS,
            studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.LISTEN_FIRST, replayShowsLines = true),
        )
        assertEquals(
            CaptionVisibility.NEVER,
            studyCaptionVisibility(CaptionVisibility.NEVER, StudyPlayMode.LISTEN_FIRST, replayShowsLines = true),
        )
        assertEquals(CaptionVisibility.PAUSED, studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.LISTEN_FIRST))
    }

    @Test
    fun listenFirstReplayPlaysEachLineTheChosenTimesWithoutThenWithSubtitles() {
        val driver = StudyPlaybackDriver()
        val settings =
            StudySettings(playMode = StudyPlayMode.LISTEN_FIRST, listenFirstReplay = true, listenHiddenPlays = 3, listenShownPlays = 1)
        // Three plays without subtitles: the first two ends start the line again, still hidden.
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 1_000, 3_400, session = "s2").map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
        // The third end starts the one play with subtitles.
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 1_000, 3_400, session = "s3").map { it.second })
        assertTrue(driver.showsLinesWhilePlaying)
        // After it the video goes on, and the next line starts hidden again.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 3_400, session = "s4").map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_430, 5_000, session = "s4").map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
    }

    @Test
    fun listenFirstReplayWithNoPlaysWithSubtitlesNeverShowsThemAndGoesOn() {
        val driver = StudyPlaybackDriver()
        val settings =
            StudySettings(playMode = StudyPlayMode.LISTEN_FIRST, listenFirstReplay = true, listenHiddenPlays = 2, listenShownPlays = 0)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
        // No pause after the last play: the video goes on to the next line, which plays twice too.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 3_400, session = "s2").map { it.second })
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), play(driver, settings, 3_430, 5_000, session = "s2").map { it.second })
        assertFalse(driver.showsLinesWhilePlaying)
    }

    @Test
    fun listenFirstReplayPausesAfterTheLastPlayWhenAsked() {
        val driver = StudyPlaybackDriver()
        val settings =
            StudySettings(
                playMode = StudyPlayMode.LISTEN_FIRST,
                listenFirstReplay = true,
                listenPauseAfter = true,
            )
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), play(driver, settings, 900, 3_000).map { it.second })
        assertTrue(driver.showsLinesWhilePlaying)
        // The play with subtitles ends: the video waits on the line (lion737, #81, 2026-12-07).
        assertEquals(listOf(StudyAction.Pause), play(driver, settings, 1_000, 3_400, session = "s2").map { it.second })
    }

    @Test
    fun betweenLinesTheBoxButtonsPlayTheLineJustHeardAndTheNextOne() {
        val gap = lines[0].endMs + 1
        assertEquals(lines[0], lineBeforeTime(lines, gap))
        assertEquals(lines[1], lineAfterTime(lines.reversed(), gap))
        assertEquals(null, lineBeforeTime(lines, lines[0].startMs - 1))
        assertEquals(lines[0], lineAfterTime(lines, lines[0].startMs - 1))
        assertEquals(null, lineAfterTime(lines, lines[2].startMs))
    }

    @Test
    fun theBoxNextButtonPlaysTheLineStartingAfterTheShownOne() {
        assertEquals(lines[1], lineAfter(lines, lines[0]))
        assertEquals(lines[2], lineAfter(lines.reversed(), lines[1]))
        assertEquals(null, lineAfter(lines, lines[2]))
    }

    @Test
    fun theBoxPreviousButtonPlaysTheLineStartingBeforeTheShownOne() {
        assertEquals(lines[1], lineBefore(lines, lines[2]))
        assertEquals(lines[0], lineBefore(lines.reversed(), lines[1]))
        assertEquals(null, lineBefore(lines, lines[0]))
    }

    @Test
    fun listenFirstPlayCountsKeepTheirRangesWhenRead() {
        assertEquals(DEFAULT_LISTEN_PLAYS, storedListenPlays(0, LISTEN_HIDDEN_PLAYS_RANGE))
        assertEquals(0, storedListenPlays(0, LISTEN_SHOWN_PLAYS_RANGE))
        assertEquals(10, storedListenPlays(10, LISTEN_HIDDEN_PLAYS_RANGE))
        assertEquals(DEFAULT_LISTEN_PLAYS, storedListenPlays(11, LISTEN_SHOWN_PLAYS_RANGE))
    }

    @Test
    fun dictationPausesAfterEachLineAndHidesSubtitlesOutsideThePanelWhilePlaying() {
        val settings = StudySettings(playMode = StudyPlayMode.DICTATION)
        assertEquals(StudyAction.Pause, play(StudyPlaybackDriver(), settings, 900, 3_000).single().second)
        assertEquals(CaptionVisibility.PAUSED, studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.DICTATION))
        assertEquals(StudyPlayMode.DICTATION, storedStudyPlayMode("dictation"))
        // The panel stays while the video plays: its rows and box hide each line themselves.
        val playing = DualSubUiState(studyPlayMode = StudyPlayMode.DICTATION, playbackPaused = false)
        assertFalse(playing.showOriginal())
        assertTrue(playing.dictationInPanel())
        assertFalse("Live subtitles have no lines to hide", playing.copy(liveFallback = true).dictationInPanel())
        assertFalse(
            "Both lines set to never: nothing to dictate",
            playing.copy(originalVisibility = CaptionVisibility.NEVER, translatedVisibility = CaptionVisibility.NEVER).dictationInPanel(),
        )
    }

    // 25kiuo, #81, 2026-12-15: a word tapped during a Shadowing turn showed its card, then the turn's
    // wait ran out, the video played on and the card closed. The wait now goes on once the card closes.
    @Test
    fun aWordCardHoldsShadowingsTurnUntilItCloses() {
        val scripts = mutableListOf<String>()
        val controller = YouTubeWebController().apply { bindScripts { scripts += it } }
        val waits = ArrayDeque<Pair<Long, () -> Unit>>()
        val runner = StudyPlaybackRunner(controller, schedule = { ms, step -> waits += ms to step })
        runner.state = DualSubUiState(activeVideoId = "abcdefghijk", segments = lines)
        runner.settings = StudySettings(playMode = StudyPlayMode.SHADOWING)
        var time = 900L
        while (!runner.shadowing.waiting && time < 4_000) {
            runner.onSecond("abcdefghijk", time / 1000f, "s1")
            time += 33
        }
        assertTrue(runner.shadowing.waiting)
        runner.afterPaused { _, _ -> }("abcdefghijk", true)

        controller.playModesHeld = true
        scripts.clear()
        waits.removeFirst().second()
        assertFalse(webPlayScript() in scripts)
        assertTrue(runner.shadowing.waiting)

        controller.playModesHeld = false
        waits.removeFirst().second()
        assertTrue(webPlayScript() in scripts)
        assertFalse(runner.shadowing.waiting)
    }

    // Owner report 2026-12-22: the page's time during an ad is the ad's, so the subtitles ran along with it.
    @Test
    fun theSubtitlesDoNotFollowAnAdsClock() {
        val controller = YouTubeWebController().apply { bindScripts { } }
        val runner = StudyPlaybackRunner(controller, schedule = { _, _ -> })
        val shown = mutableListOf<Float>()
        val ads = mutableListOf<String>()
        val second = runner.afterSecond({ ads += it }) { _, time, _, _ -> shown += time }

        second("abcdefghijk", 60f, null, "video")
        controller.onAdShowing("abcdefghijk", true)
        second("abcdefghijk", 0.5f, null, "ad")
        second("abcdefghijk", 14.9f, null, "ad")
        assertEquals("The line from before the ad stays", listOf(60f), shown)
        assertEquals(listOf("abcdefghijk", "abcdefghijk"), ads)
        controller.onAdShowing("abcdefghijk", false)
        second("abcdefghijk", 60.1f, null, "video2")
        assertEquals(listOf(60f, 60.1f), shown)
    }

    @Test
    fun aSelectionHoldsThePlayModesUntilItCloses() {
        val held = mutableListOf<Boolean>()
        val selection = PhraseSelectionController().apply { actions = PhraseActions(holdPlayModes = { held += it }) }
        val owner = Any()
        selection.select(owner, 2..2)
        selection.clear(owner)
        assertEquals(listOf(true, false), held)
    }

    @Test
    fun shadowingGivesTheLearnerATurnAfterEachLineWithTheLinesLength() {
        val asked = play(StudyPlaybackDriver(), StudySettings(playMode = StudyPlayMode.SHADOWING), 900, 11_000)
        assertEquals(
            listOf(StudyAction.Shadow(2_000, "first"), StudyAction.Shadow(1_500, "second"), StudyAction.Shadow(1_000, "third")),
            asked.map { it.second },
        )
        assertEquals(3_000 - STUDY_PAUSE_LEAD_MS, asked[0].first, 33.0)
        assertEquals(CaptionVisibility.ALWAYS, studyCaptionVisibility(CaptionVisibility.ALWAYS, StudyPlayMode.SHADOWING))
    }

    @Test
    fun newWordLinesPausesOnlyOnLinesWithOneNewWord() {
        val settings = StudySettings(playMode = StudyPlayMode.NEW_WORD_LINES, knownWordsMode = KnownWordsMode.MANUAL)
        val asked = play(StudyPlaybackDriver(), settings, 900, 11_000, newWordLines = setOf(1))
        assertEquals(listOf(StudyAction.Pause), asked.map { it.second })
        assertEquals(5_000 - STUDY_PAUSE_LEAD_MS, asked.single().first, 33.0)
        // Without the known-word list the mode cannot tell, so the video plays normally.
        assertEquals(StudyPlayMode.NORMAL, settings.copy(knownWordsMode = KnownWordsMode.OFF).effectivePlayMode)
    }

    @Test
    fun skipSilenceSpeedsUpLongGapsAndBringsTheSpeedBackBeforeTheNextLine() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(skipSilence = SkipSilence.DOUBLE)
        val asked = play(driver, settings, 3_500, 9_000).map { it.second }
        // The 4 s gap after the second line plays at 2x until just before the third (first tick in it: 5018 ms).
        assertEquals(StudyAction.GapSpeed(2f, (9_000L - 5_018) / 2), asked.first())
        assertEquals(StudyAction.NormalSpeed, asked.last())
        assertEquals(2, asked.size)
    }

    @Test
    fun skipSilenceGivesTheSpeedBackWhenPausedOrTurnedOff() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(skipSilence = SkipSilence.QUADRUPLE)
        assertEquals(StudyAction.GapSpeed(4f, 1_000), tick(driver, settings, 5_000))
        assertEquals(StudyAction.NormalSpeed, tick(driver, settings, 5_100, paused = true))
        assertEquals(StudyAction.GapSpeed(4f, 975), tick(driver, settings, 5_100))
        assertEquals(StudyAction.NormalSpeed, tick(driver, StudySettings(), 5_200))
        assertEquals(StudyAction.GapSpeed(4f, 950), tick(driver, settings, 5_200))
        assertEquals(StudyAction.NormalSpeed, tick(driver, settings, 5_300, videoId = "zzzzzzzzzzz"))
    }

    @Test
    fun jumpSkipsALongGapOnceAndLandsJustBeforeTheNextLine() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(skipSilence = SkipSilence.JUMP)
        val asked = play(driver, settings, 0, 9_000).map { it.second }
        assertEquals(listOf(StudyAction.PlayFrom(9_000 - SKIP_SILENCE_JUMP_LEAD_MS)), asked)
        // Before the first line only 1 s is silent, under the shortest gap skip silence acts on.
        assertNull(tick(StudyPlaybackDriver(), settings, 0))
    }

    @Test
    fun nothingHappensForLiveSubtitlesClipsOrAPausedVideo() {
        val settings = StudySettings(playMode = StudyPlayMode.PAUSE_AFTER_LINE, skipSilence = SkipSilence.JUMP)
        assertEquals(emptyList<Pair<Long, StudyAction>>(), play(StudyPlaybackDriver(), settings, 0, 11_000, active = false))
        val driver = StudyPlaybackDriver()
        assertNull(tick(driver, settings, 2_950, paused = true))
    }

    @Test
    fun linesAreFoundByTheirStartAndEndBeforeTheNextOne() {
        assertEquals(-1, lineAtOrBefore(lines, 999))
        assertEquals(0, lineAtOrBefore(lines, 1_000))
        assertEquals(0, lineAtOrBefore(lines, 3_200))
        assertEquals(2, lineAtOrBefore(lines, 20_000))
        val overlapping = listOf(SubtitleSegment(1, 0, 2_000, "a"), SubtitleSegment(2, 1_500, 3_000, "b"))
        assertEquals(1_500, lineBoundary(overlapping, 0))
        assertEquals(3_000, lineBoundary(overlapping, 1))
    }

    @Test
    fun storedStudySettingsFallBackToTheirDefaults() {
        assertEquals(StudyPlayMode.LISTEN_FIRST, storedStudyPlayMode("listen_first"))
        assertEquals(StudyPlayMode.SHADOWING, storedStudyPlayMode("shadowing"))
        assertEquals(StudyPlayMode.NORMAL, storedStudyPlayMode("karaoke"))
        assertEquals(StudyPlayMode.NORMAL, storedStudyPlayMode(null))
        assertEquals(SkipSilence.JUMP, storedSkipSilence("jump"))
        assertEquals(SkipSilence.OFF, storedSkipSilence("8x"))
        assertEquals(5, storedStudyRepeatCount(5))
        assertEquals("Custom keeps any count from 2 to 99", 4, storedStudyRepeatCount(4))
        assertEquals(99, storedStudyRepeatCount(99))
        assertEquals(DEFAULT_STUDY_REPEAT_COUNT, storedStudyRepeatCount(1))
        assertEquals(DEFAULT_STUDY_REPEAT_COUNT, storedStudyRepeatCount(100))
        assertEquals(STUDY_REPEAT_FOREVER, storedStudyRepeatCount(STUDY_REPEAT_FOREVER))
        assertEquals(STUDY_REPEAT_FOREVER, aiStudyRepeatCount("forever"))
        assertEquals(5, aiStudyRepeatCount("5"))
        assertEquals("Unknown text keeps the default, not Forever", DEFAULT_STUDY_REPEAT_COUNT, aiStudyRepeatCount("lots"))
        val defaults = StudySettings()
        assertEquals(PageTokenMode.AUTO, defaults.pageTokenCaptions)
        assertEquals(false, defaults.blurBox)
        assertTrue("Kanji details start on", defaults.kanjiDetails)
        assertEquals("Off until the user turns it on", KnownWordsMode.OFF, defaults.knownWordsMode)
        assertEquals(10, defaults.knownWordsAfter)
        assertFalse(defaults.knownWords)
        assertTrue(defaults.copy(knownWordsMode = KnownWordsMode.AUTO).knownWords)
        assertEquals(KnownWordsMode.MANUAL, storedKnownWordsMode("manual"))
        assertEquals(KnownWordsMode.OFF, storedKnownWordsMode(null))
        assertFalse("Save to Practice sends nothing else until asked", defaults.sendOnSave)
        assertTrue("Saved words keep their video example, as the old box did", defaults.savedWordVideoExample)
        assertEquals(20, storedKnownWordsAfter(20))
        assertEquals(DEFAULT_KNOWN_WORDS_AFTER, storedKnownWordsAfter(7))
    }

    private fun assertEquals(
        expected: Long,
        actual: Long,
        tolerance: Double,
    ) = org.junit.Assert.assertEquals(expected.toDouble(), actual.toDouble(), tolerance)

    /** Like [play], with the loop button on: [loop] is the transcript panel's, following the driver's moves. */
    private fun playLooping(
        driver: StudyPlaybackDriver,
        fromMs: Long,
        toMs: Long,
        session: String,
        settings: StudySettings = StudySettings(loopButton = true),
        loop: LineLoop = LineLoop().apply { lineId = 1 },
        segments: List<SubtitleSegment> = lines,
        active: Boolean = true,
    ): List<Pair<Long, StudyAction>> {
        val asked = mutableListOf<Pair<Long, StudyAction>>()
        var time = fromMs
        while (time <= toMs) {
            driver
                .tick(StudyTick("abcdefghijk", time, session, false, segments, settings, active = active, loopLineId = loop.lineId))
                ?.let { asked += time to it }
            driver.takeLoopMove()?.let(loop::follow)
            time += 33
        }
        return asked
    }

    @Test
    fun loopButtonPlaysTheLineAgainAndAgain() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        repeat(3) { round ->
            val asked = playLooping(driver, if (round == 0) 900 else 1_000, 3_100, session = "s$round", loop = loop)
            assertEquals(listOf(StudyAction.PlayFrom(1_000)), asked.map { it.second })
            assertEquals(3_000 - STUDY_PAUSE_LEAD_MS, asked.single().first, 33.0)
        }
        assertEquals(1L, loop.lineId)
    }

    @Test
    fun loopButtonWinsOverThePlayMode() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(playMode = StudyPlayMode.PAUSE_AFTER_LINE, loopButton = true)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), playLooping(driver, 900, 3_100, "s1", settings).map { it.second })
    }

    @Test
    fun aSeekElsewhereTakesTheLoopAlong() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        playLooping(driver, 900, 2_000, "s1", loop = loop)
        // The learner drags YouTube's bar into the third line: that line loops now.
        assertEquals(
            listOf(StudyAction.PlayFrom(9_000)),
            playLooping(driver, 9_100, 10_000, "s2", loop = loop).map { it.second },
        )
        assertEquals(3L, loop.lineId)
        // Dragged into the gap before the third line: the third line is the next to loop.
        playLooping(driver, 6_000, 6_100, "s3", loop = loop)
        assertEquals(3L, loop.lineId)
    }

    @Test
    fun aLongSeekWaitsForTheLinesToCatchUp() {
        // The lines are a window that slides with playback: right after a long seek it still holds the old place.
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        val oldWindow = lines.take(2)
        playLooping(driver, 900, 2_000, "s1", loop = loop, segments = oldWindow)
        assertEquals(emptyList<Pair<Long, StudyAction>>(), playLooping(driver, 9_100, 9_300, "s2", loop = loop, segments = oldWindow))
        assertEquals(1L, loop.lineId)
        assertEquals(
            listOf(StudyAction.PlayFrom(9_000)),
            playLooping(driver, 9_333, 10_000, "s2", loop = loop, segments = lines.drop(1)).map { it.second },
        )
        assertEquals(3L, loop.lineId)
    }

    @Test
    fun aSeekPastTheLastLineKeepsTheLoopWaiting() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        playLooping(driver, 900, 2_000, "s1", loop = loop)
        assertEquals(emptyList<Pair<Long, StudyAction>>(), playLooping(driver, 12_000, 13_000, "s2", loop = loop))
        assertEquals(1L, loop.lineId)
        // Tapping a line from there loops that line.
        driver.learnerSeek(3_500)
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), playLooping(driver, 3_500, 5_100, "s3", loop = loop).map { it.second })
        assertEquals(2L, loop.lineId)
    }

    @Test
    fun anAdLeavesTheLoopAloneAndTheLoopFollowsTheVideoAfterIt() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        playLooping(driver, 900, 2_000, "s1", loop = loop)
        // The ad plays from 0 s on the page's clock, past the first line's end: nothing is asked of it.
        assertEquals(emptyList<Pair<Long, StudyAction>>(), playLooping(driver, 0, 5_000, "ad", loop = loop, active = false))
        assertEquals(1L, loop.lineId)
        // The video comes back where the learner had sought to: the third line loops.
        assertEquals(listOf(StudyAction.PlayFrom(9_000)), playLooping(driver, 9_100, 10_000, "s2", loop = loop).map { it.second })
        assertEquals(3L, loop.lineId)
    }

    @Test
    fun tappingAnotherLineLoopsThatLine() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        playLooping(driver, 900, 2_000, "s1", loop = loop)
        driver.learnerSeek(1_000)
        assertEquals(listOf(StudyAction.PlayFrom(1_000)), playLooping(driver, 1_000, 3_100, "s2", loop = loop).map { it.second })
        assertEquals(1L, loop.lineId)

        driver.learnerSeek(3_500)
        assertEquals(listOf(StudyAction.PlayFrom(3_500)), playLooping(driver, 3_500, 5_100, "s3", loop = loop).map { it.second })
        assertEquals(2L, loop.lineId)
    }

    @Test
    fun tappingTheLoopButtonAgainEndsTheLoop() {
        val driver = StudyPlaybackDriver()
        val loop = LineLoop().apply { lineId = 1 }
        playLooping(driver, 900, 2_000, "s1", loop = loop)
        loop.toggle(1)
        assertEquals(emptyList<Pair<Long, StudyAction>>(), playLooping(driver, 2_033, 3_400, "s1", loop = loop))
        assertNull(loop.lineId)
    }

    @Test
    fun anotherVideoEndsTheLoop() {
        val driver = StudyPlaybackDriver()
        playLooping(driver, 900, 2_000, "s1")
        driver.tick(StudyTick("lmnopqrstuv", 500, "s1", false, lines, StudySettings(loopButton = true), loopLineId = 1))
        assertEquals(LoopMove(1, null), driver.takeLoopMove())
        assertNull(driver.takeLoopMove())
    }

    @Test
    fun theLoopFindsTheLineAtATime() {
        assertEquals(1L, loopLineAt(lines, 960)?.id)
        assertEquals(1L, loopLineAt(lines, 2_999)?.id)
        assertEquals(2L, loopLineAt(lines, 3_200)?.id)
        assertEquals(3L, loopLineAt(lines, 6_000)?.id)
        assertNull(loopLineAt(lines, 10_000))
        assertEquals(1L, loopLineAt(lines, 0)?.id)
    }

    @Test
    fun pauseAfterReplayDefaultsOffAndNeverPausesOnLineTap() {
        val settings = StudySettings()
        assertFalse(settings.pauseAfterReplay)
        val driver = StudyPlaybackDriver()
        driver.learnerSeek(1_000)
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 11_000, session = "s2").map { it.second })
    }

    @Test
    fun pauseAfterReplayPausesOnceAfterReplayedLineThenPlaysOn() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(pauseAfterReplay = true)
        // Normal playback without tapping a line never pauses.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 900, 6_000, session = "s1").map { it.second })

        // Tapping line 1 pauses once at line 1's end, then continuing plays through lines 2 and 3.
        driver.learnerSeek(1_000)
        val replayed = play(driver, settings, 1_000, 3_400, session = "s2")
        assertEquals(listOf(StudyAction.Pause), replayed.map { it.second })
        assertEquals(3_000 - STUDY_PAUSE_LEAD_MS, replayed.single().first, 33.0)
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 3_000, 11_000, session = "s2").map { it.second })

        // Tapping line 2 arms a fresh one-shot pause at line 2's end.
        driver.learnerSeek(3_500)
        val second = play(driver, settings, 3_500, 5_400, session = "s3")
        assertEquals(listOf(StudyAction.Pause), second.map { it.second })
        assertEquals(5_000 - STUDY_PAUSE_LEAD_MS, second.single().first, 33.0)
    }

    @Test
    fun pauseAfterReplayCancelsOnManualSeekOrAnotherVideo() {
        val driver = StudyPlaybackDriver()
        val settings = StudySettings(pauseAfterReplay = true)
        driver.learnerSeek(1_000)
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 1_000, 1_600, session = "s2").map { it.second })
        assertTrue(driver.awaitingReplayPause)
        // Manual timeline scrub (new session without learnerSeek) clears the pending replay pause.
        assertEquals(emptyList<StudyAction>(), play(driver, settings, 3_600, 6_000, session = "s3").map { it.second })
        assertFalse(driver.awaitingReplayPause)

        // Switching videos also clears it.
        driver.learnerSeek(1_000)
        assertTrue(driver.awaitingReplayPause)
        driver.tick(StudyTick("lmnopqrstuv", 1_000, "s4", false, lines, settings))
        assertFalse(driver.awaitingReplayPause)
    }

    @Test
    fun pauseAfterReplaySteersOffScreenOnlyWhileAReplayIsArmed() {
        val on = StudySettings(pauseAfterReplay = true)
        val off = StudySettings(pauseAfterReplay = false)
        assertFalse(studySteersPlayback(on, loopLineId = null, awaitingReplayPause = false))
        assertTrue(studySteersPlayback(on, loopLineId = null, awaitingReplayPause = true))
        assertFalse(studySteersPlayback(off, loopLineId = null, awaitingReplayPause = true))
    }
}
