# Keep backup choices consistent across save and restore

## Status

Implemented

## Context and goals

[Backup & sharing](archive/2026-11-11-backup-and-setup-sharing.md) puts the daily goal under
Progress and word lists and stories under Practice. The current restore dialog can hide data when
a section has no rows. Android also needs to respect the [local transcript rule](../project/areas/settings-and-first-launch.md).

## Plan and acceptance criteria

- [x] Exclude My transcripts from legacy Android backups and cloud backups. A phone-to-phone transfer
  keeps them, because the app's own backup file leaves them out and a new phone would lose them (owner, 2026-12-28).
  Keep the local files and the shareable switch unchanged.
- [x] Use the same selection rules for writing a file, offering each restore choice and applying it.
  Preserve the version 1 preference keys. A daily goal can travel without other settings or study days.
- [x] Restore known words, ignored words and stories independently of the saved card count.
  Keep valid video references through Practice import and reject unknown formats.
- [x] Merge duplicate progress rows per language using the higher time and video count independently.

## Validation plan

Check the XML rules, round-trip synthetic backups and test partial selections with JUnit.
Exercise the restore dialog with a backup containing no cards in Android CI. No live accounts,
user data or network playback are needed.

## Release intent

Patch in the next release. The Android app changes. No signing, release or version changes.

## Results

An isolated Kotlin/JUnit run passed 35 tests covering backup rules, selection, merge and Practice
transfer. The original code failed the transcript, duplicate progress and video key regressions.
The isolated run omitted the Android settings registry test. The changed Kotlin files passed
ktlint and the new restore label is present in all nine locales. See the PR for Android build
and device results. No physical phone or actual device migration was used.
