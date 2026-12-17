# Follow a paused seek while translation is busy

Contributor request. A paused page seek should bring the destination into view once, even while a
previous subtitle request is outstanding. A later reader drag takes priority.
Automatic replay and a source change must not force this scroll.

Mark page seeks separately from app seeks. Wait for a settled playback sample,
then for the destination window. In a known gap, scroll to the next caption
without marking the gap as spoken. Keep one translator in flight and display
only originals or known translations at the new position. Discard stale results.
Cover seek generations, paused gaps, slow translation, reader drags and both
follow modes in JVM, WebView and Compose tests.

Release intent is a patch in the next regular app release. No version or signing changes.

## Correction priority on window changes

Forward the complete translation resolver to both an immediate seek and
a later cache refresh. Both must honor the same translation policy, even
when installed with sentence references and corrected local slices.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2067 tests, one skipped).
