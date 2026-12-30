# Join subtitle parts in Explore's browser

## Status

Implemented

## Context & goals

- Problem / trigger: many players send one subtitle track in parts. The app kept only the newest part, so
  earlier lines were gone. The three-dot menu change (PR 623) added `joinTrackParts` for simple parts. The
  owner asked to keep every line loaded so far ("Join the pieces next", 2026-12-31).
- Goals: cover the parts that joining still lost or mixed up, for any site.
- Non-goals: choosing a track, reading playlists or manifests, JSON metadata, and rules for single sites.

## User-visible behavior & invariants

| Case | Before (with PR 623) | After |
| --- | --- | --- |
| Two people speak at once and the part comes again | Earlier lines disappear | All lines stay |
| Parts whose times each start at zero (`X-TIMESTAMP-MAP`) | Each part replaces the last | Placed one after another |
| A line cut in two where a part ends | Listed twice | Listed once, full length |
| Two tracks in one language, or without a language | Mixed or replacing each other | Kept apart; the one that began last shows |
| One track from a file and from the player, with tags | Can clash | One list |

- Subtitle addresses are kept only without their query, in memory, and never logged.
- At most 20 tracks and 5,000 lines a track. Leaving the page clears them, as before.
- Translations already here stay, and are not asked for again.

## Known limits

- Parts that count from zero without `X-TIMESTAMP-MAP` cannot be placed and still replace each other.
- When a video starts in the middle, such parts count from the first part seen until an earlier one loads.
- Two unnamed tracks whose addresses differ only by a number in the file name, or only after the `?`, are one source.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `WebSubtitleTracksTest`, `WebBrowserSessionTest`, `WebSubtitleParserTest`; `tools/test_explore_web_subtitles.cjs` | JVM / CI; Node with Chromium |
| CI / device tests | Android CI on the pull request | GitHub Actions |
| Manual | A site that streams its subtitles: watch, seek back, lines in the list stay | Owner's phone |

## Release intent

`release:patch`: reaches the APK (GitHub version only for now, as Explore's browser is not in the Play version).

## Results (fill after implementation)

- Before the change, probes of four cases above (all but the last) failed on PR 623's code. `WebSubtitleTracksTest` covers the same
  cases, now with each file's address and clock as the app passes them, and passes.
- `WebSubtitleTracksTest` (10), ktlint and detekt passed locally.
- Not run: the page hook test in a browser (no Chromium here), and a real streaming site on a phone.
