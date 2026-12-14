# Mailbox: opening the inbox clears the dot, and Mark all as read

## Status

Implemented, waiting for the owner's phone test. Owner requests 2026-12-14:

- "the dot should disappear when after user click into mail box to see, even they just look as title, because if we
  don't do that they have to click to all message from the last to now just for the dot to disappear"
- "add 'mark all as read' option as an icon in mail box too (show dialog to ask if they really want to do that)"

Builds on the [Gmail-style inbox](2026-12-08-gmail-style-inbox.md) and
[long-press and Trash](2026-12-10-inbox-long-press-and-trash.md).

## Reading of the request

"The dot" is the red dot on ☰ and the number on the menu's envelope: both say "something new arrived". Opening the
inbox clears both, like a phone's notification badge. Each unread message stays **bold** with its own dot in the list
until it is opened or marked read: that is the per-message state the owner wanted to keep.

## Goals

- The ☰ dot and the envelope's number count only unread, not-quiet inbox messages that were **not yet listed while
  the inbox was open** (`Mailbox.newCount`, `hasNew`).
- Opening Messages marks every message in it as seen (`MailboxState.markSeen`), and again whenever a message arrives
  while it is open. Seen is saved (`seen` in the `mailbox` preferences), so the dot stays gone after a restart.
- A new message after that brings the dot and number back until the inbox is opened again.
- A ✓✓ icon (Material DoneAll) in the inbox's top bar, shown only while some inbox message is unread, asks
  "Mark all messages as read?" (Cancel / Mark all read). Confirming marks every inbox message read; Trash is left
  alone. The dialog is a confirmation, so it has no X (AGENTS.md UI rule).

## Non-goals

- Mark as unread does not bring the dot back: the dot is for new arrivals only (as with Gmail's app icon badge).
- No Undo bar for Mark all as read: the confirm dialog is the safety step the owner asked for.

## Technical notes

- Upgrading users have no `seen` yet, so their unread messages keep the dot until they open the inbox once.
- `seen` is trimmed to ids still in the mailbox on every `MailboxState.update`.
- New strings in all 9 interface languages: `mailbox_mark_all_read`, `mailbox_mark_all_read_question`,
  `mailbox_mark_all_read_confirm`, `mailbox_cancel`. New icon `Icons.Outlined.DoneAll` in `ui/AppIcons.kt`.

## Acceptance criteria

- [x] Seen messages add nothing to the number/dot but stay unread; a later arrival is new (`MailboxTest`).
- [ ] Opening the inbox and closing it without reading clears the ☰ dot and envelope number, rows stay bold, and it
      survives an update (`MailboxUiTest.openingTheInboxClearsTheDotWhileMessagesStayBold`).
- [ ] ✓✓ asks first; Cancel changes nothing; confirm marks all read and hides the icon
      (`MailboxUiTest.markAllAsReadAsksFirst`).
- [ ] Owner: phone test of the preview build.

## Validation plan

| Category | Command/scenario and expected result | Environment |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*.MailboxTest" --tests "*.AppIconsTest"` | Local + CI |
| Quality | `formatCheck complexityCheck lintDebug compileDebugAndroidTestKotlin` | Local + CI |
| Device tests | `MailboxUiTest` (screenshots: drawer after a look, ✓✓ button, confirm dialog, all read) | CI |
| Manual | Preview APK on the owner's phone | Owner |

## Release intent

Patch (changes the APK); ships in the next release.

## Validation result

- 2026-12-14 local: `MailboxTest`, `AppIconsTest`, `formatCheck`, `complexityCheck`, `lintDebug`,
  `compileDebugAndroidTestKotlin` passed. Device tests and screenshots: see the PR's CI.
