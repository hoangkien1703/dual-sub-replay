# Saved words: change times and deletion records for future sync

## Status

Implemented. Owner picked "Supabase, after v2.0.0 launch" on 2026-12-07, which includes this small
invisible prep now. Accounts and sync themselves are not part of this change.

## Context / problem

Optional accounts with sync are planned after the public Play launch (research report:
https://claude.ai/artifact/W9WCMkiwdueDbZZhwhU96d). Sync has to know which copy of a word is newer, and
it has to keep a word deleted on one device from coming back from another. Today `vocabulary.db`
keeps only `id` + JSON `payload`, and a removed word leaves no trace.

## Goals

- Every saved-word row records when it last changed.
- Every removed word leaves a record of when it was removed.
- Existing databases upgrade in place with every word kept.

## Non-goals

- No account, network, server or sync code. No UI change.
- Settings, known words, watch time and Anki clips are not touched; they get change times with the
  sync work itself, once the server design is final.
- No pruning of old deletion records (one short id and a number per removed word).

## User-visible behavior

None. Saving, editing, reviewing, moving between decks, importing and removing words behave exactly
as before.

## Technical constraints / invariants

- Word order stays `rowid DESC`; updates keep their rowid.
- Backup, restore and Practice import keep their current results (`PracticeTransfer`, `importWords`).
- Database version 1 -> 2 is additive only (`ALTER TABLE ... ADD COLUMN` + a new table), so a
  failed or partial upgrade cannot lose words.

## Proposed approach / plan

1. `VocabularyRepository`: database version 2. `words.updated_at INTEGER NOT NULL DEFAULT 0`
   (0 = saved before change times were kept) and a `deleted_words (id, deleted_at)` table.
2. `save`, `update`, `updateWhere`, `importWords` write `updated_at = now`. `remove` deletes the row
   and writes a deletion record in one transaction, only when a row was really removed. Saving or
   importing a removed word again clears its deletion record.
3. Clock injected through the constructor (`now`) for tests. Internal `changeTimes()` and
   `deletions()` read the new data for tests and the later sync.

## Acceptance criteria

- [x] Save, review update, deck move, re-save and import set the word's change time to the clock.
- [x] Removing a word records its removal time; removing a missing id records nothing.
- [x] Saving or importing a removed word clears its deletion record.
- [x] A version 1 database (old table, user_version 1) opens with every word, change time 0, and an
      empty deletion table.
- [ ] Existing `VocabularyRepositoryTest`, `SavedWordsScreenTest`, `PracticeDecksUiTest`,
      `PracticeImportTest` still pass in PR CI.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` unchanged and green | PR CI |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest` green | PR CI |
| Managed-device/emulator | `VocabularyRepositoryTest.changeTimesAndDeletionsAreKeptForSync`, `versionOneDatabaseUpgradesWithWordsKept` pass | PR CI (pixel2Api36) |
| Physical-device/manual | Install the preview over the current release: saved words and Practice due dates unchanged | Owner's phone, optional |
| Live YouTube | Not applicable | |
| Performance | Not applicable (one extra column per write) | |

## Risks / edge cases

- Downgrading to an older app version by sideloading would hit SQLite's version check; Android
  already refuses a lower versionCode over a higher one, so normal users cannot do this.
- Android Auto Backup restores `vocabulary.db` whole, deletion table included, which is correct.

## Release intent

`release:patch` (the APK changes; no visible change).
