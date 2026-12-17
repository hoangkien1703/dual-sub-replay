# Restore punctuation across auto-caption boundaries

Contributor request (generalized to all spaced languages in review). Treat incoming cue boundaries as
transport boundaries. Send the active chunk as a continuous `transcript`, keep the previous text separate
as `context`, restore punctuation and capital letters, and let the existing validator project punctuation
and case back to the original cues. Retain every repetition, hesitation, cue and timestamp.

## Acceptance

- Use one unified `transcript` + `context` request contract across all spaced languages while keeping capitalization instructions.
- Reject edits, omissions, added words, reordered words and echoed context.
- Respect the existing request budget, opt-in, cache and playback policy.
- Verify progress with synthetic replies using the selected input schema.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2064 tests, one skipped).
