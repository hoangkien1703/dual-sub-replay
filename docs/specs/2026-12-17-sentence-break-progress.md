# Prioritize punctuation near playback and show resumable progress

Contributor request. On a long auto-caption track, prioritize incomplete batches near playback, continue
through the track and make partial results useful without a manual reload.
Keep the existing opt-in and existing validation. A stopped task should explain
the failure and offer a confirmed retry, including a quota warning.

## Acceptance

- Verify out-of-order scheduling, cache reuse, cancellation, persistence and
  recovery from failures with a synthetic provider and a temporary directory.
- Preserve verified text on failures and never replace a newer video or job.
- Check progress, retry availability, dismiss and confirm in the Compose test.
- Exercise alongside a pending replay and a paused seek in integration.
- Keep the request schema separate from this change.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2069 tests, one skipped).
