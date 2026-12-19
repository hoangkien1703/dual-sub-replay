# Explore local and streaming video

Add Explore between Practice and Progress in the GitHub Android drawer. Use the system file picker and a native player for local video. For websites, keep playback in the user's browser. Android 10+ playback capture requires permission and may return silence for protected players. Never bypass restrictions.

## Plan and acceptance

- Keep YouTube's page and Play build independent. Reuse the Gemini live transcriber, key pacing, transcript assembly and translation pipeline with separate session state.
- Require an explicit start and disclosure before sending audio. Restrict local capture to our UID and exclude our UID for streaming. Stop on dismissal, projection revocation, error or user stop.
- Show dual captions, recent transcript, language choice, local fullscreen and an optional overlay with a floating fallback for streaming.
- Check debug compilation, tests and app strings. On a device try a picked video, pause, seek, cancel permission, switch to a browser, test protected and unprotected streams and stop from the notification.

## Release intent

GitHub APK in the next release. No Play capture or release automation changes.

## Validation

The debug APK assembled, the instrumentation suite compiled, and 2,129 local unit tests passed with one skipped. The merged Play manifest passed the project check and has no Explore service or capture permissions. Initial CI lint flagged the service class annotation on Android 8 and 9. The service now checks Android 10 at entry and only its recorder factory requires API 29. Device audio quality, DRM behavior, provider quota and latency need a manual test.

The APK inspection permits recording, projection and overlay permissions only when both Explore component names appear in the binary manifest. The Play manifest check rejects all three permissions and both components. The targeted APK and Play checks passed locally (12 tests).
