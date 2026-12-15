# Find a phrase and return to the same line

## Status

Implemented, contributor improvement to [Whole transcript](archive/2026-11-17-tapped-word-first-and-custom-repeat.md).

## Problem and plan

On the emulator a search leaves the keyboard over the results. The matched text looks like
every other word. To return to reading, a learner has to erase the query by hand. A single-line
result has a small touch target and the playing line is distinguished by font weight alone.

Reuse Settings' search conventions, highlight literal matches in the original without modifying
the text, and distinguish the playing row. Keep the unfiltered scroll state separate from results.
Keep disk paging, the 500-row cap, translation policy, export, picks and playback callbacks.

## Acceptance and validation plan

- [x] On API 35 search across a 1,200-row talk. Check repeated mixed-case hits, clearing after
  matches or no matches, IME Search, return to the reading position and jumping to the right time.
- [x] Inspect both themes, picked lines and hour-long timestamps. Verify a minimum 48 dp hit area.
- [x] Run WholeTranscriptUiTest, unit tests, formatCheck, complexityCheck, lint and debug builds.
  No live service or learner data is required.

## Release intent

`release:patch`. Ships in the next release the owner chooses.

## Implementation and validation

Query-scoped results prevent stale matches being applied to the full list while clearing.
The field uses the existing localized Clear search label. Matching words get a tinted
background and bold type. The current line has a subtle surface, timestamps can grow,
and the entire row acts as a checkbox when picking. No new setting or translation request.

- On main the new test failed because IME Search left focus in the field. All six
  WholeTranscriptUiTest cases passed on API 35, including picking across a search and
  jumping to 1:00:00. Repeated the new case at 1.5 font scale and inspected both themes.
- Passed formatCheck (after sorting imports), complexityCheck, both debug builds,
  testDebugUnitTest (1,973 passed, one optional exam skipped) and lintDebug (0 errors).
- The seeded talk and jump callback are offline. No phone or live playback verification.
