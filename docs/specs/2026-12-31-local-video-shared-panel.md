# One subtitle panel for YouTube and local files

The same learner currently has to learn a second toolbar and a second way to return to the
playing sentence in Explore. Use the main player's subtitle header, timeline and quick settings
for local files. Keep playback, language selection and file operations tied to the open file.

## Plan and acceptance criteria

- Extract the portrait header and reuse the timeline with a local cursor, line loop, translations
  and replay action. Tapping a word or sentence must still act on the file. Scrolling back uses
  the floating Now playing control. Keep the resize handle. Close into the logo bubble and tap it to reopen the list.
- The gear opens the usual language, third line and visibility controls. Keep file management,
  confirmed removal, timing and explicit AI continuation available there. With no transcript,
  keep import and generation immediately available. Never spend AI quota on opening a menu.
- Move Fit, Fill and Original to the video menu. Keep line navigation, study modes, practice and
  text sizing accessible. Remember speed and sync per file alongside the existing size and position.
  Clear sync on replacement and removal. Keep fullscreen and picture-in-picture independent.
- Keep the Play build's Explore restrictions and the browser's controls unchanged.

## Validation and release

Exercise the offline Explore fixtures in dark and light themes, shared popup and timeline, hide and
restore, file controls, persisted playback preferences and existing player tests. Check the PR build
and device screenshots. Real playback, timing and gesture feel need a phone check.
This changes the GitHub APK in the next release. No version or signing changes.
