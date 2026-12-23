# English pronunciations take less memory

## Status

Implemented (waiting for the preview build and a phone check; owner asked for a faster app on 2026-12-23)

## Context & goals

- Problem: the first English word a learner opens loads the whole pronunciation list, about 40,000 words, as a map
  that stays in memory: 5.8 MB for a file of under 1 MB.
- Goals: the same pronunciations from about 1 MB of memory, ready sooner.
- Non-goals: changing the list, or which words have a pronunciation.

## User-visible behavior & invariants

- No UI change, no text change. The same pronunciations show for the same words.
- `en-ipa.txt` stays sorted by word in UTF-8 order; a test looks up every one of its words.

## Plan

1. `data/SortedLines.kt` keeps the file's bytes and where each line starts, and finds a word by halving the list.
2. `readEnglishIpa` returns it instead of a map.

## Acceptance criteria

- [x] Every word of the bundled file gives the same pronunciations as before (`SortedLinesTest`, `EnglishIpaTest`).
- [x] The table takes under a fifth of the memory.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `SortedLinesTest`, `EnglishIpaTest` pass | Desktop JVM, CI |
| CI / device tests | `verify-build`, `build-play-bundle`, `managed-device-tests` pass | CI |
| Manual | Tap English words in a video: the pronunciation shows as before | Phone, before merging |

## Release intent

Reaches the APK; no release label.

## Results

Measured on a desktop JVM on 2026-12-23, not on a phone: 5,798 KB before and 990 KB after; loading took 18 ms before
and 3 ms after.
