package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Explore's recent list and saved subtitles (docs/specs/2026-12-19-explore-local-video.md). */
class LocalVideosTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun video(
        number: Int,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
    ): LocalVideo {
        val uri = "content://media/video/$number"
        return LocalVideo(localVideoId(uri), uri, "Video $number.mp4", positionMs, durationMs)
    }

    @Test
    fun aLocalVideoGetsItsOwnIdThatNeverLooksLikeAYouTubeOne() {
        val id = localVideoId("content://media/video/1")
        assertTrue(id.startsWith("local-"))
        assertEquals("local-".length + 16, id.length)
        assertEquals(id, localVideoId("content://media/video/1"))
        assertNotEquals(id, localVideoId("content://media/video/2"))
    }

    @Test
    fun openingAVideoPutsItOnTopAndKeepsWhereItStopped() {
        val recent = listOf(video(1), video(2, positionMs = 42_000L, durationMs = 600_000L))
        val (kept, dropped) = withOpenedVideo(recent, video(2))
        assertEquals(listOf(video(2).id, video(1).id), kept.map { it.id })
        assertEquals(42_000L, kept.first().positionMs)
        assertEquals(600_000L, kept.first().durationMs)
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun theOldestVideoFallsOffTheListSoItsFileCanBeGivenBack() {
        val recent = (1..MAX_RECENT_LOCAL_VIDEOS).map { video(it) }
        val (kept, dropped) = withOpenedVideo(recent, video(99))
        assertEquals(MAX_RECENT_LOCAL_VIDEOS, kept.size)
        assertEquals(video(99).id, kept.first().id)
        assertEquals(listOf(video(MAX_RECENT_LOCAL_VIDEOS).id), dropped.map { it.id })
    }

    @Test
    fun theStoppingPointMovesForThatVideoOnly() {
        val recent = listOf(video(1), video(2))
        val moved = withVideoPosition(recent, video(2).id, 75_000L, 300_000L)
        assertEquals(0L, moved[0].positionMs)
        assertEquals(75_000L, moved[1].positionMs)
        assertEquals(300_000L, moved[1].durationMs)
    }

    @Test
    fun aVideoWatchedToTheEndStartsAgainFromTheBeginning() {
        assertEquals(60_000L, resumePosition(video(1, positionMs = 60_000L, durationMs = 300_000L)))
        assertEquals(0L, resumePosition(video(1, positionMs = 297_000L, durationMs = 300_000L)))
        // With no length known yet, the saved point is used as it is.
        assertEquals(60_000L, resumePosition(video(1, positionMs = 60_000L)))
    }

    @Test
    fun theRecentListComesBackAsItWasSavedAndKeepsOnlyFilesFromTheFilePicker() {
        val videos = listOf(video(1, 10_000L, 20_000L), video(2))
        assertEquals(videos, decodeLocalVideos(encodeLocalVideos(videos)))
        val other = LocalVideo("x", "file:///sdcard/a.mp4", "a.mp4")
        assertTrue(decodeLocalVideos(encodeLocalVideos(listOf(other))).isEmpty())
        assertTrue(decodeLocalVideos("not json").isEmpty())
    }

    @Test
    fun savedSubtitlesComeBackWithHowFarGeminiGot() {
        val transcript =
            LocalTranscript(
                source = LocalTranscriptSource.AI,
                language = "ja",
                cues = listOf(RawCaptionCue(0L, 1_500L, "こんにちは"), RawCaptionCue(2_000L, 3_000L, "元気？")),
                aiDoneUntilMs = 180_000L,
                complete = false,
            )
        assertEquals(transcript, decodeLocalTranscript(encodeLocalTranscript(transcript)))
        assertNull(decodeLocalTranscript("{}"))
    }

    @Test
    fun theStoreKeepsTheListAndForgetsSubtitlesOfARemovedVideo() {
        val store = LocalVideoStore(folder.newFolder("explore"))
        assertTrue(store.recent().isEmpty())
        store.saveRecent(listOf(video(1)))
        assertEquals(listOf(video(1)), store.recent())
        val transcript = LocalTranscript(LocalTranscriptSource.FILE, "en", listOf(RawCaptionCue(0L, 1_000L, "Hi")))
        store.saveTranscript(video(1).id, transcript)
        assertEquals(transcript, store.transcript(video(1).id))
        store.deleteTranscript(video(1).id)
        assertNull(store.transcript(video(1).id))
    }

    @Test
    fun aSubtitleFileNameCanSayItsLanguage() {
        assertEquals("ja", subtitleFileLanguage("Movie.ja.srt"))
        assertEquals("ja", subtitleFileLanguage("Movie.jpn.srt"))
        assertEquals("en", subtitleFileLanguage("Movie_eng.vtt"))
        assertEquals("ko", subtitleFileLanguage("Movie.KO.srt"))
        assertNull(subtitleFileLanguage("Movie.srt"))
        assertNull(subtitleFileLanguage("Movie.final.srt"))
    }

    @Test
    fun threeLetterCodesCoverMoreLanguagesButNotWordsOfATitle() {
        assertEquals("ar", subtitleFileLanguage("Movie.ara.srt"))
        assertEquals("he", subtitleFileLanguage("Movie_heb.srt"))
        assertEquals("tr", subtitleFileLanguage("Movie.TUR.vtt"))
        assertEquals("nl", subtitleFileLanguage("Movie.dut.srt"))
        assertNull(subtitleFileLanguage("Big Ben.srt"))
        assertNull(subtitleFileLanguage("Tam.srt"))
    }
}
