# CodeQL scan with a light Kotlin build

## Status

Implemented (waits on the owner switching CodeQL to Advanced setup)

## Context & goals

- Problem / trigger: GitHub's CodeQL default setup failed `Analyze (java-kotlin)` on PR 504 (2026-12-20).
  Its "autobuild" could not download the Kotlin Compose Gradle plugin; the same PR passed 12 minutes
  earlier. 7 of the last 100 default-setup runs failed: out of heap packaging the benchmark APK
  (PRs 484, 502), Kotlin compile failures (PRs 492, 493) and this download. Autobuild builds every
  variant (debug, release, Play, benchmark) to read the code once. No failure was a security alert.
- Goals: a CodeQL scan of the same four languages that only does the build step CodeQL needs.
- Non-goals: changing the app, Gradle files or other workflows; making CodeQL a required check.

## User-visible behavior & invariants

- No app change. Code scanning results keep the same categories (`/language:<lang>`).
- Workflow rules: actions pinned by SHA, read-only `contents`, no `pull_request_target`.

## Plan

1. Add `.github/workflows/codeql.yml` (advanced setup): `actions`, `javascript-typescript`, `python`
   with `build-mode: none`; `java-kotlin` with `build-mode: manual` running only
   `./gradlew :app:compileDebugKotlin` (no build cache, Kotlin compiler in process, 6g heap).
   Debug includes `src/main` and `src/github`; `src/play` holds only no-op stubs.
2. Owner: Settings > Code security > Code scanning > CodeQL analysis > switch to Advanced (GitHub
   rejects advanced uploads while default setup is on).

## Acceptance criteria

- [ ] After the switch, all four `Analyze` jobs pass on a PR and on main.
- [ ] `java-kotlin` finishes faster than autobuild's ~12 minutes and reports Kotlin files scanned.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | local |
| CI | CodeQL jobs on this PR compile the app; upload works only after the switch | GitHub Actions |

## Release intent

`release:skip`: only a workflow and this spec change.

## Results (fill after implementation)

- Implementation & deviations:
- Validation (passed / failed / not run): tool tests passed locally (267).
