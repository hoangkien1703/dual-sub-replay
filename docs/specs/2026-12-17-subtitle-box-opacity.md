# Adjust the backdrop of the subtitle box over video

Contributor request. A chosen background can still cover details on the video. Allow zero to
100 percent opacity in Colors & theme with an optional text shadow for
bright footage. Keep the current preset alpha until the slider is used.
Keep the video controls readable and the transcript cards unchanged.

## Acceptance

- Normal and fullscreen subtitle boxes use the same live setting. A zero
  value removes the surface and its elevation. Text stays fully visible
  and tappable. Keep the theme or explicitly selected RGB color.
- Use the existing settings peek while dragging. Persist both choices in
  settings transfer. Reset colors restores the default alpha. Undo puts
  the previous value back. As with other switches, the text shadow has
  its own toggle and resets with the full settings reset.
- Cover the default, both endpoints, partial alpha and the controls in
  tests. Capture preview evidence over a synthetic image without opening
  a video or reading learner content. No new permissions or network use.

Release intent is a patch in the next regular app release. No version or signing changes.

Local debug and Android test APK assembly passed. The Compose scenarios
were compiled only. Managed-device screenshots and phone validation are
pending. All nine locales contain the slider and shadow strings.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2066 tests, one skipped).
