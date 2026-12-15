# Hide sound descriptions on by default again

## Status

Implemented, waiting on the owner's phone test and merge. Owner request 2026-12-11 (project chat, with a
screenshot of Settings → Captions & translation): "I want "Hide sound descriptions" turns on by default".

## Context / problem

The switch started on by default ([2026-10-25 spec](archive/2026-10-25-persian-rtl-and-sound-cues.md), issue #152)
and was turned off by default on 2026-12-09 ([spec](2026-12-09-controller-word-buttons-and-ai-sentence-breaks.md)).
The owner now wants it on by default again. It uses no AI key, so the "AI off by default" rule does not apply.

## Goals

- "Hide sound descriptions" defaults to on: new state, the saved-preference read, Reset all settings and the
  settings dialog's default all use one constant, `DEFAULT_HIDE_SOUND_CUES` (`ui/DualSubUiState.kt`).
- A choice the user saved (on or off) is kept.

## Non-goals

- No migration and no rewrite of saved values. The Chrome extension has no such setting, so it is unchanged.

## User-visible behavior

- New installs, and installs where the switch was never touched (no saved `hide_sound_cues`), hide [Music],
  [Applause] and similar notes after the update. Anyone who turned the switch on or off keeps that choice.
- Reset all settings turns it back on.

## Acceptance criteria

- [x] With nothing saved, the loaded state has `hideSoundCues = true` (`HideSoundCuesDefaultTest`).
- [x] A saved `false` or `true` is kept (`HideSoundCuesDefaultTest`).
- [x] Reset all settings gives `true` (`HideSoundCuesDefaultTest`).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*HideSoundCuesDefaultTest"` passes; full suite in PR CI | Local + CI |
| Android lint/build | PR CI `verify-build` | CI |
| Managed-device/emulator | PR CI `managed-device-tests` | CI |
| Physical-device/manual | Owner: on the preview APK the switch shows on, unless it was saved before | Owner's phone |

## Release intent

Patch (changes the APK). Ships in the next release the owner decides on.

## Implementation result

One constant replaces the four `false` defaults; docs updated (`docs/project/areas/captions.md`,
`data/SoundCues.kt` comment).

## Validation result

See the PR checks for the full unit suite, lint and device tests. Not tested on a phone.
