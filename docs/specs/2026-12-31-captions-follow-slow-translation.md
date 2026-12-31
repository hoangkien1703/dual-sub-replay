# Captions keep following playback while a translation is slow

## Status

Implemented; waiting for the owner's phone test.

## Context & goals

- Problem / trigger: a user report on 2.0.0 (2026-12-31). Far into a long video the subtitle line stayed on
  "Waiting for the next caption…" while the panel still listed translated lines, none of them highlighted.
- Cause found in code: `translatePlaybackWindow` (`ui/PlaybackTranslation.kt`) shows a window of one minute behind and
  one minute ahead, and moved it only between translations. While it waited for one translation only a seek moved the
  window. When that wait outlasted the shown minute (a language model downloading or translating slowly on a weak phone,
  or an online translator on a bad connection), no row covered the playing time, so the line had nothing to show.
  Video length does not matter. That this is what happened on the reporter's phone is likely, not confirmed.
- Goals: the original captions follow playback however long one translation takes.
- Non-goals: making translation faster; a limit on how long one translation may take; the blank YouTube page.

## User-visible behavior & invariants

- Before: captions stopped after about a minute of playback under one slow translation.
- After: the original line keeps following, and its translation appears when it is ready.
- Invariants: one translation in flight at a time; a window holds at most `MAX_WINDOW_SEGMENTS` rows; a late result is
  never shown at another position ([captions.md](../project/areas/captions.md)).

## Plan

1. The helper that follows seeks during a wait also follows ordinary playback.
2. A late translation is kept, but its window is shown only when it is still the one playing.

## Acceptance criteria

- [x] With one translation pending, three minutes of playback always have a row for the playing time.
- [x] The late answer does not bring back the old window, and translation goes on at the playing line.
- [x] Seek, pause, failure and cancellation tests of the same loop still pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `CaptionTranslationCancellationTest`, `TranslationFailureTest` | standalone Kotlin/JUnit, PR CI |
| Manual / live YouTube | Slow connection, on-device translation, more than two minutes of playback | the owner's phone |

## Release intent

`release:patch` (reaches APK, no label): a bug fix.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: the new test fails on the old code (times out) and passes with the fix. 20 tests of the two classes pass in
  a standalone Kotlin/JUnit run; the full suite is left to PR CI. Not tried on a phone.
