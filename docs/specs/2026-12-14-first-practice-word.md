# Make the first saved word easy to find

## Status

Implemented. Small contributor improvement to the [Practice screen](2026-12-07-motion-and-practice-polish.md).

## Problem and plan

The first visit offers search, export, a zero count and a disabled review button. Its hint
ends with “Save to vocabulary”, while the word card now says “Save to Practice”. That mismatch
appears across the nine translations. Show a short, scrollable guide and Import for an empty
collection. Insert the actual translated action labels into the hint.

Keep the transfer controller, launchers and messages in composition across the first import.
The empty state is for an empty repository only. A filter returning zero rows, a finished
review session and a storage warning must not be mistaken for the first visit.
No change to storage, scheduling, transfer formats or settings.

## Acceptance and validation plan

- [x] With an empty test database check the actual action names, Import and lack of inactive controls.
- [x] Add the first word while open and verify that search, export and practice return.
- [x] Check both themes, a compact viewport, localized resources and the document picker.
- [x] Run SavedWordsScreenTest, PracticeDecksUiTest, JVM tests, both debug builds and quality checks.

## Release intent

`release:patch` in the next release chosen by the owner.

## Implementation and validation

The empty view reuses the document launcher, controller and current localized action names.
A short viewport omits the decorative icon. Text can wrap and the contents scroll if needed.

- API 35 emulator. The new assertion could not find the actual save label on main.
  SavedWordsScreenTest, PracticeDecksUiTest and PracticeImportTest passed (11 tests).
  Inspected dark and Light, Simplified Chinese, and landscape at 150% font size.
  Cancelled the Android picker, reopened it, previewed and imported three synthetic TSV rows,
  checked that the list appeared and started reviewing.
- Passed formatCheck, complexityCheck, both debug builds, lintDebug and testDebugUnitTest
  (1,973 passed, one optional exam skipped). After a final line break in the Chinese hint,
  rebuilt both APKs, reran AppLanguageTest and inspected the resulting screen.
- No physical phone test or native review of every locale. This flow needs no live video.
