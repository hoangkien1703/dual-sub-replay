# Explore local and streaming video

Add Explore between Practice and Progress in the GitHub Android drawer. Use the system file picker and a native player for local video. For websites, keep playback in the user's browser. Android 10+ playback capture requires permission and may return silence for protected players. Never bypass restrictions.

## Plan and acceptance

- Keep YouTube's page and Play build independent. Reuse the Gemini live transcriber, key pacing, transcript assembly and translation pipeline with separate session state.
- Require an explicit start and disclosure before sending audio. Restrict local capture to our UID and exclude our UID for streaming. Stop on dismissal, projection revocation, error or user stop.
- Show dual captions, recent transcript, language choice, local fullscreen and an optional overlay with a floating fallback for streaming.
- Check debug compilation, tests and app strings. On a device try a picked video, pause, seek, cancel permission, switch to a browser, test protected and unprotected streams and stop from the notification.

## Release intent

GitHub APK in the next release. No Play capture or release automation changes.
