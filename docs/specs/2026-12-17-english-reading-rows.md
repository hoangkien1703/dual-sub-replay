# Keep English reading rows natural in existing caption formats

Contributor request. Improve short phrases and long whole sentences on naturally grouped English
tracks. Prefer clause boundaries and avoid dangling articles, possessives
and isolated final words. Keep short whole sentences intact. Preserve case
on a verified continuation across a pause and retain actual word times.

## Acceptance

- Keep one translation parent and all word anchors across display splits.
- Compare in-memory and on-disk output across preparation batch boundaries.
- Allow an unfinished sentence to accept a single short closing word but
  respect a complete new sentence and a long pause.
- Exercise both existing modes. Keep non-English and cue-by-cue layout.
- No AI calls, model assets, preference migration or replay policy changes.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2068 tests, one skipped).
