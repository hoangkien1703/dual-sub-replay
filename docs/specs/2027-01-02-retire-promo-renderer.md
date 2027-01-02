# Retire the promotional video renderer

## Context and plan

Dependabot alert #18 names `ws` in the legacy promotional tool. Remotion's renderer
pins it to 8.23.0. The current README demo uses Python and FFmpeg. The site reads
a checked-in social card, so it needs no renderer at build time.

1. Remove the Remotion project and its npm update job. Preserve the standalone link checker.
2. Keep published files at their existing URLs and document how to find the original sources.
3. Remove the old folder from the device-test exemptions. Keep dependency review in place.

## Acceptance and validation

- Compare the tracked dependency files before and after. Keep the existing monthly Gradle
  and GitHub Actions groups and seven-day cooldowns.
- Compare all six media files with the parent commit, inspect them with ffprobe, and check
  local README links and the site tests.
- Run the device-test selection and PR review flag tests.

## Release intent

`release:skip` because this affects only repository tooling and documentation. No app UI change.

## Results

The original lockfile contained 330 package entries below the root. The tracked tree now
has no npm manifests or lockfiles. Both remaining Dependabot groups kept their schedules.
All six assets matched the originals and passed ffprobe inspection. All 51 focused Python
tests passed. The standalone checker passed 41 local links and rejected a missing image
in an isolated fixture. It skips email links. External URLs were outside this check.
