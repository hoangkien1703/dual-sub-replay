# Explore subtitles in embedded web players

## Status

Implemented at the owner’s request. Android validation pending.

## Context and goals

The reported player draws captions on a canvas. Its frame fetches ASS dialogue
and a separate WebVTT timeline preview. Explore can mistake the latter for a
transcript and translate image coordinates. Learners should get timed dialogue
in the existing panel.

## Plan and constraints

1. Extend the existing HTTPS document-start fetch and XHR hooks for ASS/SSA.
   Use the player's own requests, with no new requests, permissions or site rules.
2. Parse timed dialogue in the existing bounded web parser. Ignore sprite cues
   in downloaded documents and browser text tracks. Keep file priority and the
   existing translation path described in [translation](../project/areas/translation.md).
3. Exercise the parser, session and frame hook with synthetic data. No UI change,
   OCR, new playback controls, local file formats or YouTube changes.

## Acceptance criteria and validation plan

- [x] A preview alone supplies no dialogue. It cannot replace a real track in
      either arrival order. Mixed cues keep real text.
- [x] ASS and SSA retain timing, commas and readable dialogue. Skip comments,
      formatting, drawings and invalid rows. Existing VTT/SRT/TTML tests pass.
- [x] An embedded frame can forward ASS through fetch and SSA through XHR
      without changing the response the player receives.

Run WebSubtitleParserTest and WebBrowserSessionTest, a synthetic Chromium frame
fixture and PR CI. On a phone, select English in the reported episode with
Vietnamese as the target. Check Docked and Study after seeking.

## Release intent

`release:patch` because the web parser ships in the app.

## Results

- Seven WebSubtitleParserTest cases passed in standalone Kotlin/JUnit with the
  shared timing and style helpers. Four failed against the original parser.
  The new session test for both arrival orders awaits Android CI.
- `CHROMIUM=/usr/bin/chromium node tools/test_explore_web_subtitles.cjs` passed
  with a synthetic cross-origin frame. Ktlint and detekt passed on changed files.
- A browser smoke check with a mock bridge on the reported episode saw playback
  time, 235 ASS dialogue rows and 309 WebVTT preview references. No live subtitle
  content was saved. This does not exercise the Android bridge or translation.
- Local Gradle could not resolve the Android plugin. Android CI and the physical
  phone check remain outstanding.

## Owner-approved follow-up — languages and controls

The first preview could use the last track fetched and treat the page language
as its source. The owner also wants the video area back. This extends the scope
above to the Explore web UI. The default patch release intent still applies.

1. Use track metadata and subtitle filenames to identify detected languages.
   Keep a bounded selection per page and honor the saved source and target.
   An explicit file still wins. Keep article reader choices independent.
2. Default to Floating. Tapping the background opens the shared Quick settings
   dialog. Keep word selection, replay and drag distinct. Put layout, sync, file
   and optional AI actions inside the dialog with a link to full settings.
   Keep a small captions button when the panel is unavailable.
3. Verify with session tests for arrival order, immediate language changes and
   reader isolation, a browser fixture for embedded tracks and Compose tests for
   the floating panel, replay, settings, layout and empty state in dark and light.
   Run PR CI and inspect the resulting screenshots. Manual phone checks should
   include switching source and target without reloading the player.

The browser fixture also verifies that replay and pause reach a direct HTTPS
player frame. The updated fixture passed locally. The real player exposed
`eng` and `vie` filename tags when both tracks were enabled.
