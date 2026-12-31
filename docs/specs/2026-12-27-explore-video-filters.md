# Filters for Explore's YouTube videos

## Status

Implemented in PR #602, merged 2026-12-27 after the owner tried build 1927 on a phone; in the Play build with
[the shelves](2026-12-31-explore-shelves-in-play-build.md).

## Context & goals

- Problem / trigger: "All" in Explore narrows by three levels and by topic only. lion737 asked for level, length,
  newest and channel in [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81). Owner,
  2026-12-27: "Build the filters", with level buttons instead of an A1 to C1 slider.
- Goals: find a video by level step, length, newest or channel in two taps, on a page no taller than before.
- Non-goals: a server or a YouTube API key, most viewed (the numbers go stale), more languages, the Play build.

## User-visible behavior & invariants

- Before: two rows of chips, three levels and seven topics. After: a row of level buttons (Beginner, Intermediate,
  Advanced, then the steps this language's videos have: A1 to C2, N5 to N1 or HSK 1 to 6), and a row of menus: order,
  topic, length, channel.
- One level choice at a time. A video between two steps ("A2-B1") is found under both. A video whose maker says only
  "beginner" has no step, so it is found under Beginner alone; we never guess a step.
- Length: under 5, 5 to 10, 10 to 20, 20 minutes or more; a 10:00 video is in the 10 to 20 group. Channel: the
  ones with the most videos first; not shown when the language has one channel.
- Order: easiest first (as before) or newest first. Newest means newest on YouTube, not newest in our list; each row
  shows the year so the order explains itself. The same month or year stays easiest first, and a video with only a year
  comes after the ones of that year with a month.
- Choices work together. One that would show nothing is grey, so the list is never empty. When YouTube takes
  down the last video a choice finds, the choices are cleared and the order stays; when it was the last of its
  language, Explore goes back to the shelves of another language.
- A menu chip shows what is picked, and the row scrolls so the whole chip is on screen.
- Invariants: shelves, language chips and tapping a video work as before; no new requests or permissions; Explore's
  list stays out of the Play build.

## Plan

1. `published` in `remote-config/explore/explore-videos.json`: a year, or a year and month. The first 187 come from the
   ages YouTube showed on 2026-12-27 ("2 years ago" is 2024, "3 months ago" is 2026-09), so a month can be one off and
   videos older than a year have only the year. Added by hand for new videos; `tools/explore_videos.py check` wants it.
2. Installed versions ignore the new field. A list saved before this version has no dates: those videos come last under
   Newest first and show no year, until the phone reads the new list.
3. `VideoFilter` gets step, length and channel; `newestFirst` sorts. The menus are `MenuChip` in
   `ui/ExploreVideoShelves.kt` (GitHub sources only), so the Play stub doesn't change.

## Acceptance criteria

- [ ] Each of level step, length, channel and newest changes the list as described, alone and together.
- [ ] No choice leads to an empty list.
- [ ] The page works in dark and light and in the longest language without cut-off menus.
- [ ] Existing invariant/regression covered by tests: opening All from a shelf keeps its level or topic; Back returns.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| List rules | `python3 tools/explore_videos.py check`; `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | Local, CI |
| Filtering, order, dates | `ExploreVideosTest` | CI |
| Screens, dark and light | `ExploreVideoShelvesUiTest` | CI device tests |
| Real list on a phone | Explore, All, each menu in two languages | Owner's phone |

## Release intent

Reaches the APK, no label.
