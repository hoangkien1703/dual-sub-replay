# Explore's YouTube videos in the Google Play build

## Status

Approved for implementation (owner, 2026-12-31: "update the Play store version to have features we discussed like
Explore").

## Context & goals

- Problem / trigger: Explore was GitHub only. Its video shelves only list YouTube videos and open them in the app's one
  YouTube page, so they suit Google Play too.
- Goals: the shelves with their filters in the Play build; the Play bundle check refuses the website browser as it
  already does mods.
- Non-goals: phone videos (a later Play update), the website browser and mods (GitHub build only), a new server.

## User-visible behavior & invariants

- Play build, before: no Explore. After: Explore (beta) in the side menu opens the shelves at once, without tabs and
  without the gear, whose settings only concern files and websites. With no video left it says so.
- GitHub build: no change.
- Invariants: one YouTube WebView; no new permission; the list is facts only, read from the project's `main` at most once
  a day without cookies or identifiers; a saved website tab is never opened in the Play build.

## Plan

1. The browser's files (`WebBrowserScreen`, `WebBrowserScripts`, `WebBrowserSession`, `WebHeardLines`, `WebLineList`,
   `WebPageMenu`, `WebSubtitleTracks`) move to `src/github`; `src/play` has an empty `WebBrowserScreen` and
   `WEB_BROWSER_BUILT = false`. What phone videos share with it moves to `ui/SubtitleSync.kt`.
2. `tools/check_play_bundle.py` refuses the browser's scripts and classes, and no longer refuses the video list.
3. The shelves move to `src/main`, and every build packs `remote-config/explore`.
4. `ExplorePage(filesAndWeb = !IS_PLAY_BUILD)` leaves files, websites, mods and the gear out.

## Acceptance criteria

- [ ] The Play bundle builds with the shelves and passes the check; with the browser's code the check fails.
- [ ] The Play look has no tab, gear, file, website or mod entry, also after the files tab was left open.
- [ ] A tapped video opens with subtitles; offline, the shelves still show.
- [ ] The GitHub build's Explore is unchanged.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Bundle rules | `python3 -m unittest discover -s tools/tests -p 'test_*.py'`; `check_play_bundle.py` on the real bundle | Local, CI |
| Saved website tabs | `BrowserTabsTest` | CI |
| Play look, dark and light | `ExploreVideoShelvesUiTest` | CI device tests |
| Videos, filters, offline | The Play test app: one video per language, each filter, airplane mode | Owner's phone |

## Release intent

`release:patch`: reaches the APK. The version number of the Play update is the owner's choice.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the PR; not tried on a phone yet.
