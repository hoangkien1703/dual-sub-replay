# Automatic picture-in-picture for YouTube

## Status and plan

The owner saw the sample instead of the video and requested automatic entry.
This supersedes manual entry. Keep one WebView. Use the existing fullscreen custom
view or temporarily fill the inline page with its playing video. Remove the sample
and player button. Enable system auto-entry on Android 12+ and use the user-leave
callback on Android 8–11. Efreet suggested PiP on Discord.

## Acceptance criteria and validation

- Settings → Video → Picture-in-picture & playback has an opt-in automatic entry
  switch. No new permissions. Home with a playing YouTube video enters PiP in
  portrait, landscape and fullscreen. Paused, ended, unrelated and TV pages do not.
- Expansion restores the same player. Existing background audio behavior stays
  available with auto-entry off. The floating window never shows dummy content.
- Default and reset show only Original. Keep optional translation, third line,
  position, order, size and opacity. Respect hidden lines.
- Cover eligibility and captions in JVM tests, settings and video isolation in
  offline emulator tests. Check live playback, gestures, expansion and disabling
  Android PiP access separately on a phone.

## Release intent

Patch. No signing or version changes.

## Native controls

On tap Android provides expand, close and system settings. Add native remote actions
for play/pause, YouTube next video when available, and background audio on builds
which support it. Route transport through the current player. Test action selection,
origin checks and next-video dispatch with offline fixtures.

## Play stops immediately on the owner's phone

The owner reproduced a brief start followed by pause from both portrait and fullscreen.
Address the shared PiP transport path. Ask the page player to resume the visible video,
check playback after the transition and bound recovery to the same user request and video.
Pause, Next, navigation and leaving PiP must cancel pending recovery. Never loop on pause.

Keep the headphones action available when paused on background-capable builds, prioritizing
it over Next with two slots. When tapped, resume and confirm playback before moving the
task behind other apps. Test the paused action list, explicit cancellation, a simulated
immediate pause and fallback in offline fixtures. Verify the phone separately.
