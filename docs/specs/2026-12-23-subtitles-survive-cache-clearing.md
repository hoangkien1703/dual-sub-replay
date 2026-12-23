# Subtitles survive Android clearing the cache

## Status

Implemented

## Context & goals

- Problem / trigger: a person using 1.12.5 on Android 14 reported subtitles that
  disappear partway through a video. The panel showed
  `…/cache/subtitle-transcripts/transcript-….bin: open failed: ENOENT`. Retry brought them back, then
  they disappeared again.
- Cause: `SubtitleStore` keeps a video's transcript in the app's cache folder and opened the file again
  by its path for every read. Nothing in the app deletes that file while a video plays, but Android
  does. When free space is below 150% of its low-storage limit, `DeviceStorageMonitorService` asks for
  apps' cached files to be deleted, and it checks about once a minute
  ([AOSP change](https://android.googlesource.com/platform/frameworks/base/+/27eb8a8%5E%21/),
  [cache files may be deleted](https://developer.android.com/training/data-storage/app-specific)).
- How sure: the weakness and the exact error are certain (the new test gives the same error without
  the fix). That low storage set it off on that phone is likely, not proven. `SubtitleStore.kt` is the
  same in 1.11.1, so 1.12.5 did not introduce it.
- Goals: subtitles keep working for the whole video when the cache is cleared, by Android or by hand.
- Non-goals: moving the transcript out of the cache; keeping other cached files.

## User-visible behavior & invariants

- Before: the panel shows a file error until **Retry captions**. After: nothing happens, subtitles go on.
- Invariants kept: only timestamps and offsets in memory, bounded windows, cancellation, and no
  transcript file left after a video closes.

## Plan

1. `SubtitleStore` writes and reads through one file handle that stays open until `close()`. On Android
   and Linux a deleted file stays readable while it is open, whoever deleted it.
2. Each read keeps its own position, so the playing line, Whole transcript, search, export and Key words
   can read at the same time.

Rejected: loading captions again after the error (needs the network, loses the place, and repeats every
time Android clears the cache), and moving the file to `filesDir` (leaves up to 64 MB behind after a
crash, on phones that are already full).

## Acceptance criteria

- [x] Reads still work after the transcript folder is deleted mid-video.
- [x] Overlapping reads return the right rows.
- [x] Closing a store still deletes its file, and later reads still fail with an `IOException`.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `SubtitleStoreTest`: the cache-cleared test fails without the fix, all pass with it | JVM, CI |
| CI / device tests | Android CI green | GitHub Actions |
| Manual | Play a video with subtitles, App info > Storage > **Clear cache**, go back and keep watching or seek: subtitles stay | Phone |

## Release intent

`release:patch` (reaches the APK, no label): fixes subtitles that disappear. The Google Play build uses
the same file, so it gets the fix from the same code.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: `SubtitleStoreTest` run on a plain JVM with both versions: without the fix 1 of 10 fails with
  `FileNotFoundException: … (No such file or directory)`, with it all 10 pass. Not tried on a phone yet.
- Known and left alone: after a clear, the saved-translation caches stay off until the app restarts.
  They only miss (translations are asked for again); nothing is shown wrong.
