package com.kienhoang.dualsubreplay.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageWorkTest {
    @Test
    fun pageHelpersRunOnScreenOrWhileTheVideoPlaysOffScreen() {
        assertTrue(pageWorkWanted(onScreen = true, videoPlaying = false, playsOffScreen = true))
        assertTrue(pageWorkWanted(onScreen = false, videoPlaying = true, playsOffScreen = true))
        assertFalse(pageWorkWanted(onScreen = false, videoPlaying = false, playsOffScreen = true))
        // The Google Play build has no background play, so off screen nothing runs.
        assertFalse(pageWorkWanted(onScreen = false, videoPlaying = true, playsOffScreen = false))
    }

    @Test
    fun aPollingLoopStopsWhenThePageGoesOffAndStartsAgainWhenItComesBack() =
        runTest {
            val active = MutableStateFlow(true)
            var polls = 0
            val job =
                launch {
                    active.whileOn {
                        while (true) {
                            polls++
                            delay(1_000)
                        }
                    }
                }
            advanceTimeBy(2_500)
            assertEquals(3, polls)
            active.value = false
            advanceTimeBy(60_000)
            assertEquals("no polls while the page is off", 3, polls)
            active.value = true
            runCurrent()
            assertEquals(4, polls)
            job.cancel()
        }

    @Test
    fun aBlockThatEndsByItselfIsNotStartedAgainUntilThePageComesBack() =
        runTest {
            val active = MutableStateFlow(true)
            var runs = 0
            val job = launch { active.whileOn { runs++ } }
            advanceTimeBy(10_000)
            assertEquals(1, runs)
            active.value = false
            runCurrent()
            active.value = true
            runCurrent()
            assertEquals(2, runs)
            job.cancel()
        }
}
