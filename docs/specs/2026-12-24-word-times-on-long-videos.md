# Word times on long videos no longer hold the subtitles back

Opened by: Claude. Date: 2026-12-24. Part of a check for slow spots before the next release.

## Problem

A creator-written caption track shows only after `borrowWordTimes` has given its lines the word times of
YouTube's auto-generated track ([spec](2026-12-06-auto-caption-word-times.md)). For every line it read all
the letters of the whole video to keep the few heard within 2.5 s of that line. Twice as long a video
therefore took about four times the work, all of it before the first subtitle.

## Change

The letters are nearly in time order, so the ones around a line are found with a binary search
(`HeardSounds`). Letters of overlapping words can be slightly out of order; the search uses the latest
time so far and the earliest time still to come, so it keeps exactly the letters the full read kept.

## Measured

Made-up tracks at 150 words a minute, on a desktop JVM (a phone is slower, not measured), three runs each:

| Video | Before | After |
| --- | --- | --- |
| 10 minutes | 23 to 70 ms | 14 to 67 ms |
| 1 hour | 290 to 410 ms | 56 to 70 ms |
| 3 hours | 1,210 to 1,750 ms | 120 to 146 ms |

The word times came out the same in every run (same hash of all cues and rows).

Also tried and dropped, because nothing measurable was gained: keeping the caption parser's and the
merger's whitespace patterns instead of building them for each word.

## Test

`AutoCaptionWordTimesTest.everyLineOfALongVideoFindsTheSameWordsAsOnItsOwn` compares every line of a long
track, with letters out of time order, with the same line worked out from only its neighbours. It guards
the result; the speed is in the table above, since a time limit in a test would fail on a busy machine.
