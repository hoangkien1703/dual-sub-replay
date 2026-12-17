# Prioritize sentence breaks near playback

Contributor request (trimmed in review to playback-prioritized scheduling without extra Settings UI).
On a long auto-caption track, prioritize incomplete batches near the current playback position,
re-check the position after each request, and reload captions as soon as the part covering the
current playback position is verified and saved. Keep the existing opt-in, pacing, and validation.

## Acceptance

- Prioritize incomplete chunks nearest `positionMs`, skipping already-cached and completed chunks.
- Re-check `positionMs` after saving each answered chunk so an in-flight reply from before a seek
  does not consume the reload for the new playback position.
- Stop after 3 consecutive failures leaving untouched rows intact; propagate coroutine cancellation.
- Keep Settings UI, strings, and request schema unchanged.

Release intent is a patch in the next regular app release. No version or signing changes.
