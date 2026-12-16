# Free big in-memory data when the app is in the background

## Status

Implemented, waiting for CI and the owner's phone test. Owner pick 2026-12-16 ("Add the fix") after a check of the
app against Google Play's December 2026 policy update.

## Context & goals

- Problem / trigger: from Feb 15, 2027, Google Play requires apps to "stay below 90th percentile thresholds for
  anonymous RSS, swap, and bitmap memory" ([Play policies](https://developer.android.com/distribute/play-policies)).
  The app has no `onTrimMemory`: once loaded, the Japanese analyzer (Kuromoji, about 50 MB), the English, Spanish,
  German and Chinese analyzers, the English IPA table and the Tabs list's pictures stay in memory for the life of the
  process, also while Android keeps the app cached in the background.
- Goals: when Android puts the app in its background list (`TRIM_MEMORY_BACKGROUND` or higher), free that data. It
  loads again the next time it is used.
- Non-goals: no change while the app is on screen or only hidden for a moment (`TRIM_MEMORY_UI_HIDDEN`), and none
  while it plays with the screen off (the GitHub build's foreground service keeps the app out of the background
  list). No change to the WebView. Real numbers come from Play Console's Android vitals once the app has users.

## User-visible behavior & invariants

- Behavior before / after: no UI change. After the app has sat in the background, the first lines shown when it comes
  back may be split by the simple rules for a moment (about a second for Japanese) while the analyzer loads again,
  then are split as before. Tab pictures load again from YouTube when the Tabs list opens.
- Invariants: learner data stays bundled ([learner-languages.md](../project/areas/learner-languages.md)); the
  downloaded Japanese dictionary file stays on the phone, only its loaded copy is freed.

## Plan

1. `data/BackgroundMemory.kt`: a `Releasable` interface and a registry (weak references) that frees every holder on
   `TRIM_MEMORY_BACKGROUND` and higher. `DualSubApplication.onTrimMemory` calls it.
2. `BackgroundLoaded` (every analyzer and table), `JapaneseMorphology` and `TabThumbnails` implement `Releasable` and
   register themselves.
3. Rule for agents in AGENTS.md and [quality-and-performance.md](../quality-and-performance.md#memory-in-the-background).

## Acceptance criteria

- [x] `TRIM_MEMORY_UI_HIDDEN` frees nothing; `TRIM_MEMORY_BACKGROUND` frees every registered holder.
- [x] A freed `BackgroundLoaded` value and the freed Japanese analyzer load again on next use (unit tests).
- [ ] CI green; preview APK works as before after coming back from the background.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `BackgroundMemoryTest` | CI |
| CI / device tests | Full Android CI | CI |
| Manual | Open a Japanese video, switch to other apps for a while (or `adb shell am send-trim-memory com.kienhoang.dualsubreplay BACKGROUND`), come back: words are split as before after a moment | Owner's phone |

## Release intent

`release:patch` (no label): changes the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: ktlint and detekt passed locally on the changed files; unit tests, build and device tests run in CI
  (no Android SDK in the agent's environment).
