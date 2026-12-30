# YouTube videos by level and topic in Explore

## Status

Implemented in PR #569 for the GitHub build, merged 2026-12-25 after the owner tried the test build. The Play build
follows in [its own spec](2026-12-31-explore-shelves-in-play-build.md), which replaces what this one says about Play.

## Context & goals

- Problem / trigger: a learner who opens the app has to find a video that fits their level alone. Owner, 2026-12-24:
  "how about do all of that now, and add to Github build first, in Explore?". lion737 asked for videos by level in
  [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81).
- Goals: shelves of YouTube videos by level and by topic, with labels a learner can trust and a method we can explain;
  a list that grows without a new APK; a tapped video opens where subtitles and study tools already work.
- Non-goals: a server, a YouTube API key, downloading videos, recommendations from what somebody watches, anything
  with the microphone, the Play build.

## User-visible behavior & invariants

- Before: Explore opens on files from the phone and the web browser. After: Explore has two tabs, **YouTube videos**
  and **Files & web** (the page as it was). The tab left open last time opens next time.
- YouTube videos starts in the language you study; chips switch to another one. Shelves come by level (Beginner,
  Intermediate, Advanced), then by topic. "All" opens every video of that language, with level and topic chips.
- A search button at the right edge of the language buttons finds a language by typing (owner, 2026-12-29).
- A card shows YouTube's own picture, whole and unchanged, the title, the level, the length, how fast people speak
  and the channel. A tap opens the normal YouTube page of the app.
- A video YouTube has taken down leaves the shelves when its picture is gone (404). Being offline hides nothing.
- Invariants: one YouTube WebView; no new permission; Explore stays out of the Play build
  ([player](../project/areas/player.md)); requests to GitHub follow Tell me about new versions
  ([updates](../project/areas/updates-and-reports.md)).

## Plan

1. **Levels: the maker's own, never ours in disguise.** A video needs a level said by the people who made it, in its
   title, playlist or channel ("N4", "A2-B1", "HSK 3", "beginner"). The app shows it on that scale. JLPT, HSK and
   CEFR don't convert cleanly, so we never turn one into another. The shelf goes by the harder step: A2-B1 is
   Intermediate.
2. **English without a stated level is measured** (27 of the 48 English videos), because good English videos rarely
   name one. The level is the easiest one whose words, in the word list the app already carries (CEFR-J 1.5), are at
   least 90% of the words said. At 90% the result agrees best with videos whose makers do state a level; 95% called
   too many of them hard. A measured level is never below B1, and fast speech counts one step harder. `level_from`
   in the list says which kind each video has.
3. **Pace is measured** from the times of the video's captions: words a minute, or letters for Japanese, Chinese and
   Korean, sorted into slow, normal and fast per language. `tools/explore_videos.py` holds the numbers.
4. **The list** is `remote-config/explore/explore-videos.json`: our own picks, only facts about each video. Captions
   are read to measure and never stored. `tools/explore_videos.py check` holds the rules; the app repeats them and
   skips a broken entry.
5. **Growing it:** a normal PR. The APK carries a copy; phones read the newest one from `main` when Explore opens,
   at most once a day, and show it the next time Explore opens.
6. UI in `ui/ExploreVideoShelves.kt` (GitHub sources) with a stub in the Play sources, and markers in
   `tools/check_play_bundle.py` so the list and its code can't slip into a Play bundle.

## Acceptance criteria

- [ ] A learner of Japanese opens Explore and sees Japanese videos, easiest first, with level, length and pace.
- [ ] A tap opens the video in the app's YouTube page with subtitles; Back and All work.
- [ ] Offline, Explore still shows the shelves; a broken list never empties them.
- [ ] The Play build has none of it and its Explore code is unchanged.
- [ ] Existing invariant/regression covered by tests: files, web and mods work as before on the second tab.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| List rules, pace, levels | `python3 tools/explore_videos.py check`; `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | Local, CI |
| Parsing, shelves, language | `ExploreVideosTest` | CI |
| Screens, dark and light | `ExploreVideoShelvesUiTest`, `ExploreUiTest` | CI device tests |
| Play build | `tools/check_play_bundle.py` on the bundle | CI |
| Real pictures, tap to video, subtitles | Open Explore, tap a video in two languages | Owner's phone |

## Release intent

Reaches the APK, no label. Later PRs that change only the list can use `release:skip`: phones read it from `main`.

## Later

- lion737's other wishes: level steps, length, newest and channel came with
  [the filters](2026-12-27-explore-video-filters.md); Russian came on 2026-12-29 (see
  Results); still open are most viewed and more languages.
- Sorting by "Known %", the share of words you already know; playlists; videos suggested by people who use the app.
- The Play build, after the launch and on the owner's word.

## Results (fill after implementation)

- Implementation & deviations: 187 videos in 7 languages (English, Japanese, Chinese, Korean, Spanish, French,
  German). Each was opened, and has captions in its own language, on 2026-12-24.
- Validation (passed / failed / not run): see PR #569.
- Russian, asked for by lion737 in Discussion #81: 36 videos from 8 channels, A1 to C1, every level the makers' own.
  Each one played signed out and offered Russian captions on 2026-12-28; pace is measured from those captions. Left
  out: talks that touch on war, politics, drugs or suicide, and levels off our steps, such as "B1+". Versions that
  already have the shelves (v1.13.2 and later) show the new language without an update: their code accepts it, not
  tried on a phone.
