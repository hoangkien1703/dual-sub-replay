package com.kienhoang.dualsubreplay.ui

import android.webkit.WebViewClient
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InternetConnectionTest {
    /** Emits each value after waiting its delay in ms, then stays quiet. */
    private fun network(vararg steps: Pair<Long, Boolean>) =
        flow {
            steps.forEach { (wait, online) ->
                delay(wait)
                emit(online)
            }
        }

    @Test
    fun beingOnlineAtTheStartRetriesNothing() =
        runTest {
            var runs = 0
            network(0L to true).onInternetBack(settleMs = 1_500) { runs++ }
            assertEquals(0, runs)
        }

    @Test
    fun theInternetComingBackRetriesOnceItSettles() =
        runTest {
            val runAt = mutableListOf<Long>()
            network(0L to true, 1_000L to false, 5_000L to true).onInternetBack(settleMs = 1_500) { runAt += currentTime }
            assertEquals(listOf(7_500L), runAt)
        }

    @Test
    fun startingOfflineRetriesWhenTheInternetArrives() =
        runTest {
            var runs = 0
            network(0L to false, 3_000L to true).onInternetBack(settleMs = 1_500) { runs++ }
            assertEquals(1, runs)
        }

    @Test
    fun aNetworkThatDropsAgainAtOnceRetriesNothing() =
        runTest {
            var runs = 0
            network(0L to false, 1_000L to true, 500L to false).onInternetBack(settleMs = 1_500) { runs++ }
            assertEquals(0, runs)
        }

    @Test
    fun theOfflinePageReloadsAsSoonAsThePhoneIsOnline() =
        runTest {
            val runAt = mutableListOf<Long>()
            val job = launch { network(0L to false, 4_000L to true).whileOnline(settleMs = 1_500) { runAt += currentTime } }
            advanceUntilIdle()
            job.cancel()
            assertEquals(listOf(5_500L), runAt)
        }

    @Test
    fun theOfflinePageReloadsAtOnceWhenTheInternetIsAlreadyBack() =
        runTest {
            var runs = 0
            network(0L to true).whileOnline(settleMs = 1_500) { runs++ }
            assertEquals(1, runs)
        }

    @Test
    fun onlyConnectionFailuresWhileOfflineSayNoInternet() {
        assertTrue(pageFailedOffline(WebViewClient.ERROR_HOST_LOOKUP, online = false))
        assertTrue(pageFailedOffline(WebViewClient.ERROR_CONNECT, online = false))
        assertTrue(pageFailedOffline(WebViewClient.ERROR_TIMEOUT, online = false))
        assertTrue(pageFailedOffline(WebViewClient.ERROR_UNKNOWN, online = false))
        // Online, a failure is the site's own problem and keeps its real words.
        assertFalse(pageFailedOffline(WebViewClient.ERROR_HOST_LOOKUP, online = true))
        // A broken certificate is not a missing connection.
        assertFalse(pageFailedOffline(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE, online = false))
    }

    @Test
    fun nothingIsRetriedWithoutAVideoOrAProblem() {
        assertEquals(InternetBackRetry.NONE, internetBackRetry(DualSubUiState()))
        assertEquals(InternetBackRetry.NONE, internetBackRetry(DualSubUiState(activeVideoId = "abc", stage = LoadStage.READY)))
    }

    @Test
    fun subtitlesThatFailedToLoadLoadAgain() {
        val failed = DualSubUiState(activeVideoId = "abc", stage = LoadStage.ERROR, errorMessage = "Unable to resolve host")
        assertEquals(InternetBackRetry.CAPTIONS, internetBackRetry(failed))
    }

    @Test
    fun captionsThatFellBackToTheLiveLineLoadAgainButNotAVideoWithoutCaptions() {
        val waiting = DualSubUiState(activeVideoId = "abc", stage = LoadStage.READY, liveFallback = true)
        assertEquals(InternetBackRetry.CAPTIONS, internetBackRetry(waiting))
        assertEquals(InternetBackRetry.NONE, internetBackRetry(waiting.copy(noCaptions = true)))
        assertEquals(InternetBackRetry.NONE, internetBackRetry(waiting.copy(liveStream = true)))
        assertEquals(InternetBackRetry.NONE, internetBackRetry(waiting.copy(retryingTranscript = true)))
    }

    @Test
    fun aStoppedTranslationStartsAgainWithoutReloadingTheCaptions() {
        val stopped =
            DualSubUiState(
                activeVideoId = "abc",
                stage = LoadStage.READY,
                translationError = "Translation is unavailable right now.",
                segments = listOf(SubtitleSegment(1, 0, 1_000, "Hello", "")),
            )
        assertEquals(InternetBackRetry.TRANSLATION, internetBackRetry(stopped))
    }

    @Test
    fun theDeviceFallbackAsksGoogleAgainAtOnce() {
        val fallback =
            DualSubUiState(
                activeVideoId = "abc",
                stage = LoadStage.READY,
                translationEngine = TranslationEngine.GOOGLE_WEB,
                onDeviceFallback = true,
            )
        assertEquals(InternetBackRetry.GOOGLE, internetBackRetry(fallback))
        // On-device chosen in Settings: nothing to go back to.
        assertEquals(InternetBackRetry.NONE, internetBackRetry(fallback.copy(translationEngine = TranslationEngine.ON_DEVICE)))
    }

    @Test
    fun offlineRetryStaysCoveredAcrossReloadStartAndClearsWhenStoppedOrOnlineError() {
        val offline = PageProblem("No internet connection", offline = true)
        val onlineError = PageProblem("HTTP 500", offline = false)

        // Reload from an offline screen covers the old page; onPageStarted (after pageError clears) keeps it covered.
        val afterReload = nextRetryingOfflinePage(false, offline, OfflineRetryEvent.START_LOAD)
        assertTrue(afterReload)
        assertTrue(nextRetryingOfflinePage(afterReload, null, OfflineRetryEvent.START_LOAD))

        // Commit, finish, error, renderer crash, or stopped navigation always clears the cover.
        assertFalse(nextRetryingOfflinePage(afterReload, null, OfflineRetryEvent.STOPPED_OR_SETTLED))
        assertFalse(nextRetryingOfflinePage(afterReload, offline, OfflineRetryEvent.STOPPED_OR_SETTLED))

        // Starting a reload from a non-offline error never leaves an offline retry cover active.
        assertFalse(nextRetryingOfflinePage(true, onlineError, OfflineRetryEvent.START_LOAD))
    }
}
