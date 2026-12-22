# Neutral account hooks

## Status

Implemented. Replaces [PR 510](https://github.com/hoangkien1703/dual-sub-replay/pull/510).

## Context & goals

- Problem / trigger: the optional account screens for the Google Play build are Play-only, and Play-only
  features never go in this repository (owner, 2026-12-21, AGENTS.md "Ads & Play build").
- Goals: keep only what shared code needs, with no-op stubs in both flavors.
- Non-goals: no sign-in, server address, client ID, account text or new library here.

## User-visible behavior & invariants

- No UI change in either build made from this repository. `CloudWelcome` returns `false`, so first launch goes
  straight to language setup. `CloudAccountButton` and `CloudReminder` draw nothing.
- The entry points are called from first launch, the side menu, Settings (with its search text) and Saved words.
- `SettingsSectionRow` is visible inside the module, so an account row on Settings home can match the other rows.
- `VocabularyRepository.cloudSnapshot` / `applyCloud` read and replace the saved words in one step and stop when
  a word was saved or reviewed in between. Nothing here calls them.
- `SetupScene` lets a welcome screen hand its picture to language setup and the guide. It is always null here.
- The guide keeps Skip and Next clear of the navigation bar.

## Plan

1. Take the shared changes and their tests from PR 510.
2. Leave out its Play sources, texts, artwork, libraries, website and privacy text.
3. Add the same no-op stub to `src/github` and `src/play`.
4. Keep Credential Manager's Play services provider from being removed by R8 when a build includes it.

## Acceptance criteria

- [x] Both flavors compile with only the stubs.
- [x] The Play bundle and manifest checks pass with no new library or permission.
- [x] First launch still shows language setup, then the guide (`WelcomeHandoffTest`, `GuideScreenTest`).
- [x] Merge, ownership and stale-write rules are covered (`CloudCardTest`, `CloudOwnerTest`,
      `VocabularyRepositoryTest`).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `testDebugUnitTest`, `tools/tests` pass | CI |
| CI / device tests | `verify-build`, `build-play-bundle`, `managed-device-tests` pass | CI |
| Manual / live YouTube | Not applicable: nothing visible changes | - |

## Release intent

`release:patch`: reaches the APK, with nothing new to see.
