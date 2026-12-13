# Keep progress and sentence boundaries when fixing auto captions with AI

## Status

Implemented for review. Contributor bug report [#404](https://github.com/hoangkien1703/dual-sub-replay/issues/404)
follows [the original feature](2026-12-09-controller-word-buttons-and-ai-sentence-breaks.md).

## Problem and plan

A valid JSON echo passed word matching and permanently filled the cache. A partial file ending
in an unfinished cue lost its last row on read. After three successful chunks and three failures,
the only scheduled reload could therefore see no progress. Even a correct long sentence could be
split before the whole-sentence translation and replay were prepared.

1. Require a new sentence end for sparsely punctuated chunks after word alignment, including when loading old cache entries.
   Keep valid chunks and terminate every saved line. Release the in-memory attempt when no model exists.
2. Preserve contiguous AI coverage through natural merging until the next known end, respecting
   pauses, missing results and separate limits on sentence and segment size.
3. For Gemini Flash Lite Latest with translation thinking off, omit the rejected effort field.
   Keep the JSON schema and the existing pacing and fallback paths.

## Acceptance criteria

- For chunks below one end per 40 words, echoes, case changes and commas alone leave the chunk retryable.
  A punctuated outro survives reload without another request. A changed word is still refused.
- At cue boundaries, limit AI joins to 260 characters and 18 seconds per unfinished sentence
  and 60 words per merged segment. Test missed breaks and chains of interior stops separately.
- Round-trip an empty cache and rows with embedded carriage returns or line feeds.
  Match the Flash Lite alias regardless of case and surrounding whitespace.
- A partial cache survives the first reload, and revalidation retains adjacent valid chunks.
- Timed words stay ordered across long AI sentences. Unfinished, unprocessed and raw captions
  retain their existing limits. Short display rows still share their parent sentence.
- Explicit thinking choices and other models keep their existing request settings.

## Risks and release intent

A model can still miss a break or return a changed word. An unfinished tail with no new end can
be retried on another run. No automatic retry loop, new permission, new setting or key is added.
The Gemini option also applies to translation using this alias. This reaches the APK
(`release:patch`). No version, signing or publication change.

## Validation

On Windows with JDK 21, the original four tests in `AiSentenceBreakProgressTest` failed against
unmodified main (12c18bc5) and passed with this change. They cover retrying an echo,
the three-success then three-failure reload, bounded joining, and whole/short rows through
the on-disk store with repeated words and uneven timings. An additional cache test checks
that a legacy echo can be dropped without losing an adjacent valid chunk.

- The follow-up to review on [#405](https://github.com/hoangkien1703/dual-sub-replay/pull/405)
  reproduced seven failures in 45 focused tests on 81a1257. These cover missed and interior
  stops, slow speech, a punctuated outro, empty files, embedded line breaks and model spelling.
  All 45 passed after the changes. A cue containing an interior stop supplies the conservative
  start time of the next sentence. No individual cue is split to satisfy the merge limits.
- `testDebugUnitTest` passed with 1,963 passed, one assistant exam skipped and zero failures.
- `formatCheck`, `complexityCheck`, `assembleDebug`, `assembleDebugAndroidTest` and the two
  contributor metadata checks passed.
- In an isolated investigation using the app transport, Gemini Flash Lite Latest returned
  400 with and without the schema when effort was set to `none`. The same request with
  the schema and no effort returned 200. Even successful responses sometimes changed
  a word or missed a break. No live service is needed for the regression tests.
- A local JVM check used the reporter's exported English auto transcript. With and without
  sound descriptions the track qualified for 19 chunks. A mock reply omitting a music
  cue failed word alignment when the cue was present. No model output for that track
  was captured. The export has second-level starts and lacks the app's exact timings.
- No phone or configured emulator was available. Playback and in-app YouTube extraction
  remain unverified. See the PR for CI and review status.
