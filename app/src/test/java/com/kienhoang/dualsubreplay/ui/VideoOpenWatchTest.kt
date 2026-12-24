package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoOpenWatchTest {
    private val lines = mutableListOf<String>()
    private val watch = VideoOpenWatch(lines::add)

    @Test
    fun aPageThatStopsAnsweringIsNotedWithTheStepsAroundIt() {
        watch.onPage("video000001", 10_000)
        watch.onStep(VideoOpenStep.PAGE_TOKEN, 11_000)
        watch.onStep(VideoOpenStep.PAGE_TOKEN, 14_000)
        watch.onStep(VideoOpenStep.CAPTIONS, 12_000)
        watch.onPageAnswer(12_100, 16_200)
        watch.onPageAnswer(12_700, 16_200)
        watch.onAppBack(12_200, 12_210)
        watch.onPage("video000001", 24_000)
        assertEquals(emptyList<String>(), lines)
        watch.onPage("video000001", 25_100)
        watch.onPage("video000001", 60_000)
        assertEquals(listOf("page 4 s from 2 s, app 0 s; page token at 1 s; captions at 2 s"), lines)
    }

    @Test
    fun aPauseOfTheAppItselfIsNotedWhenTheNextVideoOpens() {
        watch.onPage("video000001", 0)
        watch.onAppBack(500, 3_400)
        watch.onPage("video000002", 5_000)
        watch.onPage(null, 6_000)
        assertEquals(listOf("page 0 s from 0 s, app 3 s"), lines)
    }

    @Test
    fun aNormalOpenAndALaterPauseLeaveNoLine() {
        watch.onPageAnswer(0, 9_000)
        watch.onPage("video000001", 10_000)
        // Asked before the video opened: says nothing about this one.
        watch.onPageAnswer(9_000, 13_000)
        watch.onPageAnswer(11_000, 12_500)
        watch.onAppBack(11_000, 11_900)
        watch.onPage("video000001", 26_000)
        watch.onPageAnswer(30_000, 36_000)
        watch.onPage("video000002", 40_000)
        assertEquals(emptyList<String>(), lines)
    }

    @Test
    fun leavingTheScreenDropsTheVideo() {
        watch.onPage("video000001", 0)
        watch.onPageAnswer(100, 5_000)
        watch.stop()
        watch.onPageAnswer(6_000, 12_000)
        watch.onPage("video000001", 13_000)
        watch.onPage("video000002", 14_000)
        assertEquals(emptyList<String>(), lines)
    }

    @Test
    fun aSlowPhoneAddsOnlyAFewLines() {
        repeat(20) { video ->
            watch.onPage("video$video", video * 10_000L)
            watch.onPageAnswer(video * 10_000L, video * 10_000L + 3_000)
        }
        assertEquals(5, lines.size)
    }
}
