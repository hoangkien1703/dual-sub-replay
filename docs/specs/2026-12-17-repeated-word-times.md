# Keep the first timed occurrence after capitalization

Contributor request. When formatting changes an initial word from lower case to title case, an exact
search can skip forward to a repeated word. This loses valid timings in the
merger and maps the first highlight to a later occurrence.

Use the first case-insensitive match after the cursor in both paths. Preserve
the minimum coverage and malformed-input fallbacks. Validate with uneven word
timestamps and two identical words with different display case in
SubtitleMergerTest and SubtitleWordHighlightTest.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2066 tests, one skipped).
