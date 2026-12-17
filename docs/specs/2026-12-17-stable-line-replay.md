# Keep the playback range stable during line practice

Contributor request. When a verified punctuation result replaces the caption window, line IDs
can refer to different words. Capture the selected range until the learner
moves or cancels the loop. Apply any deferred punctuation reload once at the
end of practice, and discard it if the load or video has changed.

Verify a change of IDs during a loop, a paused second pass in a three-pass
exercise, a stale generation and a learner seek. Keep existing play-mode
holds and timing thresholds in effect.

Release intent is a patch in the next regular app release. No version or signing changes.

## Follow-up criteria

Cancel outstanding delayed resumes when a learner scrubs the paused player.
Keep waits for app-initiated seeks and preserve word-card holds. For English
sense groups only, allow a little more seek latency before a connector after
a long final anchor. The last counted pass and standard formats keep 100 ms.
Verify both loop and counted replay, same timings, a manual scrub and own seeks.
The optional format uses its stable storage key so this branch can be reviewed
independently of the sense groups option.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2069 tests, one skipped).
