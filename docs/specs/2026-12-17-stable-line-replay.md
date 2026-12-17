# Keep the playback range stable during line practice

Contributor request. When a verified punctuation result replaces the caption window, line IDs
can refer to different words. Capture the selected range until the learner
moves or cancels the loop. Apply any deferred punctuation reload once at the
end of practice, and discard it if the load or video has changed.

Verify a change of IDs during a loop, a paused second pass in a three-pass
exercise, a stale generation and a learner seek. Keep existing play-mode
holds and timing thresholds in effect.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2066 tests, one skipped).
