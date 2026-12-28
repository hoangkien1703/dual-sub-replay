# Settings with a TV box's remote

## Status

Implemented. Owner go-ahead 2026-12-28 ("Start both") on a user report. Not tried on a real TV box yet.

## Context & goals

- Trigger: rf4fasten, Discussion #81, 2026-12-28: on a TV box Settings "gets stuck on the search bar", and scrolling
  down "keeps jumping back to the keyboard".
- What reading the code shows:
  1. Settings home starts with Search settings, so with a remote Android's own first focus lands there and opens the
     keyboard.
  2. The field lacked the ▲/▼ exit the TV home and language searches have, and that exit worked only in the TV layout.
     Many TV boxes call themselves a phone or tablet, so they never get it.
  3. Often changed shows only while the field has focus. ▼ onto one of its rows took the list away with the focused
     row on it, and Android gave focus back to the field.
  4. Back meant to leave the field cleared the focus of the player's window, not of the Settings window, so it did
     nothing.
- Goal: with arrow keys, OK and Back alone, reach every row on Settings home and leave the search field at any time.
- Non-goals: a TV layout for boxes that call themselves phones; the text fields inside AI assistant, Practice decks,
  Dictation and other pages.

## User-visible behavior & invariants

- With a remote or keyboard Settings opens on its first section, and coming back from a section lands on that section's
  row. ▲ from there reaches Search settings.
- ▲ and ▼ leave Search settings, the Practice and Whole transcript searches, and the settings sliders, whether or not
  the TV layout is on. ◀ and ▶ still move a slider.
- Often changed stays while the remote is on it.
- Back leaves the search field, then closes Settings.
- A search result opens its page with the remote on that setting, not at the top of the page.
- Touch: nothing moves focus by itself. The one difference is that Back now leaves a tapped search field, as intended.

## Plan

1. `arrowsLeave()` (was `tvArrowsLeave()`) no longer asks for the TV layout; used on the three search fields too.
2. `SettingsHomeFocus`, `rememberKeyStartFocus`, `LeaveSettingsSearchOnBack`.
3. `settingAnchor` takes focus when a search jump lands on it and keys are in use.

## Acceptance criteria

- [ ] `SettingsRemoteControlUiTest` sends real key events and passes; without the fix it fails.
- [ ] `SettingsSearchUiTest` and `SettingsPageMemoryUiTest` still pass (touch).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `SettingsSectionsTest` | PR CI |
| Device tests | `SettingsRemoteControlUiTest` | PR CI, Pixel 2 API 36 emulator |
| Manual | A remote or a Bluetooth/USB keyboard's arrow keys in Settings | Real phone or TV box |

## Release intent

`release:patch` (reaches APK, no label).

## Results (fill after implementation)

- Without the fix (first commit of PR 608) all 8 `SettingsRemoteControlUiTest` tests failed, retry included: the remote
  stayed in or went back to Search settings. With it: see the PR.
