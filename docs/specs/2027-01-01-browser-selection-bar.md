# Browser selection bar

## Status

Implemented after the owner approved the change on 2027-01-01.

## Context and goals

[Browser word taps](2026-12-31-explore-novel-reader.md) already use the subtitle bar.
Long presses leave Pronounce behind Android's overflow menu. Give both gestures the same
controls while retaining WebView selection handles.

## Plan and acceptance criteria

- Use the shared bar for taps and long-pressed prose up to 400 characters. Hide it during
  handle adjustment. Translate the settled selection with the reader language pair,
  reversing it on bilingual translations. Respect automatic speech and the number safeguard.
- Keep Copy, Translate, Pronounce, dictionaries, configured Anki and external lookups.
  Include Share and Select all in the list. Keep Android editing and unsupported selections intact.
- After a scroll or a touch on the page, show the bar again for the same selection without speaking
  or translating it twice. Use the language of the text, not the one the site declares for its menus,
  for speech, translation, dictionaries and Anki. Keep links inside a selection, and the sentence of a held word for Anki.
- Keep clipboard, speech and lookup under Android control. Ignore stale results after a gesture
  or navigation. Explain automatic translation in the privacy notice. No new setting or AI request.

## Validation plan

Run `CHROMIUM=/usr/bin/chromium node tools/test_web_selection.cjs` against offline prose and controls.
Run WebTextSelectionTest for language direction, limits and speech. Exercise the shared bar with
WebTextSelectionUiTest in PR CI. Check drag, speech and system menu behavior on a phone separately.

## Release intent

`release:patch` for the GitHub APK in the next release.

## Results

Offline Chromium fixtures passed for taps, reverse selection across bold text and links, translated
lines, editors and the size limit. A review found that scrolling left selected text with no controls;
WebTextSelectionUiTest now drags the page and waits for the bar. The changed Kotlin files passed ktlint.
Digit-containing text waits for explicit lookup as well as speech to avoid sending account
numbers to an online service. Android checks and physical touch validation remain separate.
