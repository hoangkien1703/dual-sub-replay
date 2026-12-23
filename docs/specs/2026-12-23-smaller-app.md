# Smaller app: packed learner data

## Status

Implemented (waiting for CI, the preview build and a phone check; owner asked for a smaller app on 2026-12-23)

## Context & goals

- Problem: the v1.12.5 APK is 31.0 MB. Its largest part after the translation engine is learner data (11.0 MB
  packed), and about a third of the resource table is library texts in languages the app has no interface in.
- Goals: take megabytes off the download without losing a feature, a language or anything that works offline.
- Non-goals: dropping 32-bit phones, downloading data on demand, per-phone APKs. Each saves more but costs
  something the owner has to weigh; they are in the PR's notes.

## User-visible behavior & invariants

- No UI change. The same words get the same dictionary forms and colors, and the character page draws the same strokes.
- Everything still ships in the APK and works offline ([learner-languages.md](../project/areas/learner-languages.md)).
- The credits stay and say the packed files are changed forms of the originals.

## Plan

1. **Part-of-speech models** (English, Spanish, German): the build repacks OpenNLP's models
   (`app/learner-data-packing.gradle.kts`): names sorted, each keeping only what differs from the one before it;
   weights as 16-bit numbers of 1/2048. `data/PosModel.kt` reads them into flat arrays.
2. **Stroke lists** (Chinese characters, kanji): the build turns the readable `.txt` lists into `.bin` files, coding
   each number after what it stands for (which path command, x or y, how long the step before was), with an index
   by character. `data/PackedStrokes.kt` reads one character without going through the whole list.
3. **Library texts**: `androidResources.localeFilters` keeps the app's nine interface languages.
4. **Guide pictures**: WebP instead of JPEG.

## Acceptance criteria

- [x] Every Chinese character's strokes come out of the packed file exactly as they are in the list; kanji strokes
      are within 0.01 of a 109-unit box (KanjiVG's own two decimals).
- [x] The packed models tag like the originals: at most 1 word in 1,000 differs on random word lists.
- [x] A test fails when an interface language is missing from `localeFilters`.
- [ ] The release APK is at least 5 MB smaller, all CI green.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Packed data equals the sources | `StrokePackingTest`, `PosModelTest` | JVM |
| Existing learner tests | English, Spanish, German, Chinese and kanji tests, unchanged expectations | JVM |
| Interface languages | `AppLanguageTest.theBuildKeepsTheTextsOfEveryInterfaceLanguage` | JVM |
| APK size | `tools/report_apk.py` in `build-preview-release` | CI |
| Character page, word colors | Open a Chinese and a Japanese word's character page; watch an English, Spanish or German video | Phone, owner |

## Release intent

`release:patch` (reaches the APK, no label).

## Results

- Packed sizes inside the APK: models 4.19 MB to 1.17 MB, Chinese strokes 3.13 MB to 1.90 MB, kanji strokes 1.07 MB
  to 0.70 MB, guide pictures 0.36 MB to 0.20 MB. Library texts: about 1 MB.
- Measured on a desktop JVM (not a phone): the three models load 2 to 5 times as fast and take about a third of the
  memory (English 6.2 to 0.8 MB, Spanish 9.1 to 2.8 MB, German 6.9 to 2.3 MB); finding a character's strokes takes about
  a tenth of the time, because the list is no longer read from its start.
- On 253,190 words of WordNet's example sentences 7 English tags differ from the original model's; on the app's own word
  lists, 7 of 27,371 for Spanish and 5 of 47,940 for German. These are near ties between two tags.
- Tried and dropped: plain bytes instead of coded numbers for strokes (saves 1.0 MB instead of 1.6 MB); LZMA for all
  learner data (1.7 MB more, but slower to open and a new library).
- The first update to this version is a larger patch than usual, once, because these files change form.
