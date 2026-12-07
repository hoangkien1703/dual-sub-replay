# Offline translation languages download only when needed

## Status

Implemented (owner decision 2026-12-07: "do what you recommend"). Merge and release stay with the owner.

## Context / problem

The owner's phone showed seven ML Kit languages in Settings → Translation → Languages on this device
(Arabic, Chinese, Dutch, French, German, Japanese, Portuguese), about 30 MB each per
[Google's ML Kit docs](https://developers.google.com/ml-kit/language/translation/android), while
subtitles translate with Google. "Preload translation models in background" was on by default and
downloaded languages in three places:

1. Onboarding: the learning → native pair (`AppViewModel.warmTranslationModel`, not gated by the setting).
2. Every app start: the same pair, on any network.
3. Every video played on Wi-Fi while Google works (`warmModelOnWifi`): that video's pair. This is
   why languages pile up for anyone who watches more than one language.

## Goals

- New installs download no offline language until one is needed.
- Existing users who never touched the switch stop preloading too.

## Non-goals

- Deleting languages already on the device (the app cannot tell which ones the user downloaded on
  purpose; Settings → Languages on this device has Remove).
- A pop-up before switching to on-device (owner idea; agreed to skip 2026-12-07): the switch
  already happens automatically after Google's retries, with the top-right icon and a status line,
  and YouTube's own translated captions fill rows meanwhile. A pop-up would pause the video for a
  question nearly everyone answers yes.
- Removing ML Kit from the APK (it is the fallback when Google refuses, blank Google lines, "On this
  device only" and the third line).

## User-visible behavior

Before: languages download in the background after onboarding, at start and per video on Wi-Fi.
After: a language downloads only when Google fails (after its retries), a Google line comes back
blank, the user picks "On this device only", uses the third line on device, or taps Download in
Languages on this device. The first such use waits for one download (about 30 MB, 45 s limit), and
the status line names what it downloads ("Downloading French for translation…", in the app's
language; the old generic line shows when the device cannot tell). Turning "Preload translation models in background" on brings back the
old behavior.

## Technical constraints / invariants

- Defaults are the most stable choice (AGENTS.md). Google stays the default translator; the
  on-device fallback path (`followOnDevice`, `translateOnDevice`, `OnDeviceTranslator.withSession`)
  is unchanged and still downloads on demand.
- Stored value: `preload_translation_models` keeps its key; only the fallback for a missing value
  changes, so a user who turned it on explicitly keeps it on.

## Proposed approach / plan

- `preloadModelsEnabled` defaults to false in `DualSubUiState`, the stored-preference read, the
  reset-settings state and composable parameter defaults.
- Onboarding warm-up runs only when the setting is on.
- `OnDeviceTranslator` reports which languages of the pair are missing (`languagesToDownload`,
  English is built in) with the download start; `AppViewModel.showTranslationModelDownload` puts
  their names in `status_downloading_translation_language` (9 app languages).

## Acceptance criteria

- [x] `DualSubUiState().preloadModelsEnabled` is false (`TranslationModelPreloadTest`).
- [x] Onboarding, app start and per-video Wi-Fi warm-ups are all gated by the setting.
- [x] Only missing, non-English languages are named (`TranslationModelPreloadTest`).
- [ ] Unverified on a phone: fresh install → onboarding → a Google video → Languages on this device
      lists only English.

## Validation

`formatCheck`, `testDebugUnitTest`, `lintDebug` and device tests run in PR CI.
