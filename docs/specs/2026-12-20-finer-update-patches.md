# Finer update patches: patch inside changed files (format 2)

## Status

Implemented (owner pick 2026-12-20 in the "Make app updates much smaller to download" task:
"Patch inside files"). Waiting for CI, the device test and the owner's phone test.

Rejected in the same research (owner agreed): downloading only new code without an APK (Google Play
forbids apps that download their own code, and it would be a silent path to every phone), and
storing `classes.dex` uncompressed (simpler, but every full download about 3.6 MB bigger). This
replaces the "byte-level diffs" non-goal of the
[2026-11-08 spec](archive/2026-11-08-smaller-app-updates.md).

## Context & goals

- Problem / trigger: the owner saw "Version PR 502 build 1614 is available (4.3 MB)" and asked for
  updates under 1 MB that stay small. The 4.3 MB was already a format 1 patch: it copies unchanged
  files from the installed APK, but sends each changed file whole, and `classes.dex` (3.55 MB
  compressed) and `resources.arsc` (2.84 MB stored, about 0.7 MB in the patch) change in every build.
- Goals: send only the changed bytes inside those files. Measured on the published APKs:
  v1.12.2 → v1.12.3 4,313,700 B → **1,800,625 B**; v1.12.1 → v1.12.3 1,905,100 B. No change to
  the APK, its size, or the Play build.
- Non-goals: under 1 MB every time. About 1.4 MB of the dex patch is code R8 renames or reorders
  between builds; stable R8 names (`-applymapping` or no obfuscation) could cut that, but change the
  APK and need their own measurement and owner decision.

## User-visible behavior & invariants

- Behavior: the update dialog shows the smaller size, for example 1.8 MB instead of 4.3 MB.
  Everything else is as before.
- Fallbacks, in order: the format 2 patch, then the format 1 patch, then the whole APK. The problem
  log records `FINE_PATCH_FAILED` (format 2) or `PATCH_FAILED` (format 1). A phone that once could
  not rebuild a format 2 patch remembers its `Build.FINGERPRINT` and downloads format 1 until a
  system update changes it, so the dialog shows the size it will really download.
- Invariants kept: the rebuilt APK must have the release's SHA-256 and pass the package/version
  check, so a patch can never make anything else. Downloads only from GitHub hosts. Apps from before
  this change ignore format 2 (its names end in `-v2.patch`, which their name checks refuse) and keep
  using format 1, so both formats are published.

## Technical design

- Format 2 (`tools/apk_patch.py` docstring) is format 1 plus operation 3: the old file's place and
  compression (stored or deflated), the unpacked sizes, the new file's stored length, then
  bsdiff-style steps (add, copy, seek), all added bytes, then all new bytes.
- The phone unpacks the old file, adds the difference, fills in the new bytes and, for a deflated
  file, compresses it again with zlib level 6, raw deflate. Gradle's APK packager uses exactly that
  setting: Python's zlib reproduces the v1.12.3 `classes.dex` byte for byte, and so does the desktop
  JVM's `Deflater(6, true)`. Android's zlib (AOSP `external/zlib`) keeps zlib's original hashing to
  "match zlib DEFLATE output exactly"; `ApkDeflateDeviceTest` checks it on the CI emulator.
- The tool writes operation 3 only when its own zlib gives back the new file's exact bytes and the
  operation compresses smaller than the file; signature files and the manifest stay whole.
- A file patched inside is unpacked in memory; both sides refuse files over 64 MiB (dex is ~7 MB).
  On a JVM the real v1.12.2 → v1.12.3 patch rebuilds in about 0.4 s.
- Making a format 2 patch needs `bsdiff4` 1.4.4 (BSD), pinned by hash in
  `tools/requirements-patches.txt` and installed into a venv in `release-on-main.yml`,
  `pr-preview-auto.yml` (main's copy) and the tools tests. Without it, only format 1 is made.
  A release patch takes about 6 s more per old release (15 releases ≈ 1.5 min).
- `update-info.json` stays schema 1; format 2 entries add `"format": 2` and the name
  `update-from-vX.Y.Z-v2.patch`. Preview assets: `DualSub-Replay-PR<N>-build<new>-from-build<old>-v2.patch`,
  published only when smaller than the format 1 patch; cleanup removes both.
- `pr-preview-auto.yml` runs the patch tool from `main`, so format 2 preview patches start after merge.

## Plan

1. `tools/apk_patch.py` format 2 (`make --fine`, `release` makes both) + tests and fixture
   (`app/src/test/resources/update-patch/fine-*`).
2. `data/UpdatePatches.kt`: apply format 2, parse `format` and `-v2` names, best patch first.
3. `AppUpdates.kt` (`UpdatePatch.format`, `AppUpdate.fallbackPatch`, `withoutFinePatch`) and
   `update/AppUpdater.kt` (try both patches, remember a failed format 2 per fingerprint).
4. Workflows: install `bsdiff4` by hash; publish format 2; preview cleanup knows `-v2`.
5. Unit tests (`FineUpdatePatchesTest`) and device test (`ApkDeflateDeviceTest`).

## Acceptance criteria

- [x] Real v1.12.2 → v1.12.3 format 2 patch is 1.80 MB (format 1: 4.31 MB) and rebuilds the exact APK in Python and in a JVM port of the Kotlin steps.
- [x] Python tests: format 2 round trip, a file the tool's zlib can't reproduce is sent whole, format 1 readers refuse operation 3, damaged patch refused, release makes both formats.
- [ ] JVM unit tests: the fixture rebuilds exactly; cut patch and format 1 header refused; update-info and preview parsing pick format 2 first and keep format 1 as fallback.
- [ ] Device test: Android's `Deflater` gives the same bytes as Python's zlib level 6.
- [ ] Owner phone test: a preview build updates to the next one with the `-v2` patch (after merge).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'`; `./gradlew testDebugUnitTest` | CI |
| CI / device tests | `ApkDeflateDeviceTest` passes on the managed emulator | CI |
| Manual | After merge, two preview builds of one PR: the dialog shows the smaller size and the update installs; problem log has no `FINE_PATCH_FAILED` | Owner's phone |

## Release intent

`release:patch` (no label): the app's updater changes.

## Results (fill after implementation)

- Implementation & deviations:
- Validation (passed / failed / not run):
