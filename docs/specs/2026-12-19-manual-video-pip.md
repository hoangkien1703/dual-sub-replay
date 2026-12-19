# Manual picture-in-picture for YouTube

## Status

Approved for implementation. Efreet requested PiP on Discord.

## Context and plan

Let a learner follow a video while using another app. Start with the existing fullscreen
YouTube view so the page and study tools stay out of the small window. Move that view
from the dialog to the activity on native PiP entry and back on expansion. Use the
existing caption presentation and playback cursor. Preserve the single WebView.

## Acceptance criteria and validation

- On a supported phone, show a localized PiP action with fullscreen controls. When Android
  denies entry, explain the failure and keep fullscreen usable. Hide the action on TV.
- Verify on a phone that both current subtitle lines fit, hidden lines stay hidden,
  and expanding restores fullscreen without a reload. Check pause, resume and dismissal.
- Verify Home still follows existing background playback behavior. No automatic entry,
  new permissions, second player, or settings changes.
- Run offline tests for caption ordering and visibility, formatting checks and Android CI.
  Live playback and window transitions require a separate device check.

## Release intent

Patch, shipped in the APK. No version or signing changes.
