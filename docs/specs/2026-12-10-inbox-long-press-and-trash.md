# Inbox: long-press actions and Trash

## Status

Implemented. Owner request 2026-12-10: "allow users to hold the mail and do things like mark as read, unread,
delete, move to garbage (the mail will be removed automatically after 7 days, unless they go to garbage to remove it
immediately)". Builds on the [Gmail-style inbox](2026-12-08-gmail-style-inbox.md).

## Reading of the request

"Delete" and "move to garbage" are one action: a deleted message goes to **Trash**. Only Trash empties itself after
7 days; the inbox keeps its own rules (180 days or `keep_until`). Delete forever in Trash removes a message at once.

## Goals

- Holding a message in the inbox opens a small menu under it: **Mark as read** or **Mark as unread** (whichever
  applies) and **Move to Trash**. The held row is tinted while the menu is open.
- Swiping a row and the reader's trash icon now move the message to Trash ("Moved to Trash · Undo").
- The reader also has **Mark as unread** (back to the list, the message bold again).
- A trash icon at the top of Messages opens **Trash**: ← back, Empty Trash, X; most recently deleted first. Holding
  a message there offers **Restore** and **Delete forever**; swiping deletes it forever; its reader has Restore and
  Delete forever. Delete forever and Empty Trash show an Undo bar, no confirm dialog.
- A message 7 days in Trash is deleted for good on the next mailbox check (app open, then hourly). Like any deleted
  message it never comes back while it is still sent.
- Messages in Trash add nothing to the envelope's number or the ☰ dot.

## Non-goals

- No "pick several" mode: the inbox holds a few messages, so a per-message menu is enough.
- No hint text about the 7 days (owner rule: no explanatory hint text in the UI).

## Technical notes

- `mailbox` preferences gain `trash` (`id@movedToTrashMs`, same format as `entries`). Trash entries stay in
  `entries`; `Mailbox.inbox` / `Mailbox.trash` split them. `keptTrash` drops ids no longer in the mailbox and ones
  7+ days old; `MailboxState.update` moves expired ones to `deleted`.
- `MailboxState.setRead`, `setTrashed`, `deleteForever` (returns what it removed) and `undoDelete` replace `delete`,
  `restore` and `markRead`.
- New icons in `ui/AppIcons.kt` (Material, Apache-2.0): Outlined DeleteForever, Drafts, MarkEmailUnread,
  RestoreFromTrash. New strings in all 9 interface languages; the unused `mailbox_delete` is removed.

## Acceptance criteria

- [x] Trash is out of the inbox and the unread count; newest-deleted first; 7 days then gone (`MailboxTest`).
- [ ] Hold menu marks read/unread; reader marks unread (`MailboxUiTest.holdingAMessageMarksItReadOrUnread`).
- [ ] Move to Trash + Undo, swipe to Trash, Restore, Delete forever + Undo, Empty Trash (`MailboxUiTest`).
- [ ] A week in Trash deletes for good and it doesn't come back (`MailboxUiTest.aWeekInTrashDeletesAMessageForGood`).
- [ ] Owner: phone test of the preview build.

## Validation plan

| Category | Command/scenario and expected result | Environment |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*.MailboxTest" --tests "*.AppIconsTest"` | Local + CI |
| Quality | `formatCheck complexityCheck lintDebug compileDebugAndroidTestKotlin` | Local + CI |
| Device tests | `MailboxUiTest` (screenshots: hold menu, Trash, Trash menu, emptied) | CI |
| Manual | Preview APK on the owner's phone | Owner |

## Release intent

Patch (changes the APK); ships in the next release.

## Validation result

- 2026-12-10 local: `MailboxTest`, `AppIconsTest`, `formatCheck`, `complexityCheck`, `lintDebug`,
  `compileDebugAndroidTestKotlin` passed. Device tests and screenshots: see the PR's CI.
