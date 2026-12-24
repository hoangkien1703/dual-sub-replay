# A video keeps its place when its page is loaded again

## Status

Implemented

## Context & goals

- Problem / trigger: bug hunt before the next release (owner, 2026-12-24). PR 568 reloads an empty YouTube page and
  promises that the video goes on where it was. It did not: the app reads the page once a second, and the old page
  still answers for a moment after the reload was asked for. That answer used up the one check for a saved time, so the
  new page started at YouTube's own time, and that early time was then saved over the good one.
- The same cause also broke two older cases: a page loaded again after a connection problem lost its place, and a
  link that names a start time (`t=`) was ignored for a video watched before, when another video was still on the page.
- Proved with unit tests that fail on the old code. Not seen on a phone.
- Non-goals: when a page is reloaded (`ui/BlankPageRepair.kt`).

## User-visible behavior & invariants

- After any reload of the page the video goes on where it was.
- A link's own start time still wins over the saved time.
- Going back within a page is the learner's choice and never jumps forward again.

## Plan

1. `WEB_VIDEO_STATE_SCRIPT` also says which load of the page it read (`performance.timeOrigin`, as `pageId`).
2. `VideoResumeKeeper` checks the saved time once per video and page load, not once per video.
3. While the old page still answers, a link's start time is kept for the new one.

## Acceptance criteria

- [x] A reload goes on where the video was, also when the old page answers first.
- [x] A link's start time is kept when the last page answers first.
- [x] Existing rules (ads first, live streams, watched videos, short videos) are unchanged.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `VideoResumeTest`, `WebVideoPlaybackTest` | CI |
| Manual / live YouTube | While a video plays, share a link with a start time of a video watched before: it starts at the link's time | Owner's phone |

## Release intent

`release:patch` (reaches the APK, no label): a bug fix. The Play build shares this code.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: the three new tests fail on the old code and pass on the new code. CI: see the PR. Phone: not run yet.
