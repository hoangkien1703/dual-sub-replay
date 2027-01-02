# Small bug fixes: subtitle fonts, damaged audio decoding, and Anki sentence clips

## Status

Approved for implementation (owner request 2027-01-02).

## Context / problem

Four confirmed bugs on `main`:

1. **Leftover subtitle font files (`ui/SubtitleFont.kt`):** `rememberSubtitleFont()` skips `SubtitleFonts.load(context)` when `stored == null && font == null`, and `SubtitleFonts.load()` does not clean up extra files in `files/subtitle-font` when a font is set. Files left behind after an app kill during a copy or after resetting the setting stay on disk forever.
2. **Crash when picking a subtitle font (`ui/SubtitleFont.kt`):** `SubtitleFonts.pick()` catches `IOException` and `SecurityException`, but an `IllegalArgumentException` from another app's file provider escapes and crashes instead of returning `false` ("can't use this font").
3. **Crash or infinite loop on damaged local audio (`playback/LocalAudioDecoder.kt`, `data/AudioClips.kt`):** `LocalAudioDecoder.decode()` calls `MediaFormat.getInteger(KEY_SAMPLE_RATE / KEY_CHANNEL_COUNT)` without checking presence or positivity, throwing uncaught `NullPointerException` on missing keys or passing `<= 0` into `MonoResampler` (which allocates a negative/huge array or loops forever when `step <= 0`).
4. **Anki sentence sound after mid-line pause/replay (`data/LineAudio.kt`, `ui/LineAudioCapture.kt`, `ui/LineAudioScripts.kt`, GitHub build only):**
   - Reproduced in headless Chromium: pausing mid-line (`5.0s` of `4.0..6.0s`) and resuming leaves pause silence at the front of the next ScriptProcessor block, stamping its start backward (`4.53s`), breaking the run (`[[-0.03,5.02],[4.53,7.94]]`), and returning `null`.
   - Reproduced in headless Chromium: pausing `0.11s` before `lineEnd` (`5.89s` for `6.00s`) returns a truncated `2.127s` clip because `runEnd` accepts `blocks[at].end >= lineEnd - 0.15` without verifying the video actually paused/ended at or after `lineEnd` (or that the run is not an older broken run before a replay).
   - Tapping a line to replay seeks to `line.startMs` (without the 0.25s lead), which `clip()` rejected.
   - `PageCardMedia.check()` gated `waiting` cards on `lineAudioReady(line, playback.positionMs, playback.paused)` and a 5s retry delay, so a waiting card stayed without sound while paused or replaying mid-line even when the recorder already held the clip.

## Plan

1. **Subtitle font cleanup (`ui/SubtitleFont.kt`):** Add `cleanSubtitleFontFolder(folder, keepId)` and call it inside `@Synchronized SubtitleFonts.load(context)` (both when no font is set and when one is set, keeping `picked.id`). Always run `SubtitleFonts.load(context)` in `rememberSubtitleFont()`'s `LaunchedEffect(stored)`. Because `load()` and `pick()` synchronize on `SubtitleFonts` and `load()` reads the committed preference inside the lock, neither the active font nor a font being copied is ever deleted.
2. **Subtitle font pick error (`ui/SubtitleFont.kt`):** Catch `IllegalArgumentException` in `SubtitleFonts.pick()` (via a testable helper `copySubtitleFont`) alongside `IOException` and `SecurityException`, deleting the temporary copy and returning `false`.
3. **Damaged local audio (`data/AudioClips.kt`, `playback/LocalAudioDecoder.kt`):** Validate `fromRate > 0 && toRate > 0` in `MonoResampler` and `channels > 0` in `downmixToMono`. Validate `KEY_SAMPLE_RATE` and `KEY_CHANNEL_COUNT` (present and `> 0`) in `LocalAudioDecoder` before configuring the decoder and on `INFO_OUTPUT_FORMAT_CHANGED`, throwing `IOException` so `ExploreSession.makeWithAi()` shows the existing `R.string.explore_sound_failed` error.
4. **Anki sentence sound (`data/LineAudio.kt`, `ui/LineAudioCapture.kt`, `ui/LineAudioScripts.kt`):**
   - Track `state.resumed` on `play`/`playing`/`seeked` in `WEB_LINE_AUDIO_RECORDER` and trim pre-resume/pre-seek samples from the first block after `state.last === null` so mid-line pauses stay one unbroken run.
   - Pass `lineStart` to `recorder.clip(...)`: prefer a full lead+tail run, then a full `lineStart`+tail run; accept a no-tail run only when not `arriving()` and either `blocks[at].end >= lineEnd` or (`!next` and the video is ended or paused at `currentTime >= lineEnd` with `blocks[at].end >= lineEnd - 0.15`). Keep `endSecond = line.windowEndMs` so clips never include the next line.
   - Add `lineAudioCandidates(...)` in `data/LineAudio.kt` so `PageCardMedia.check()` always checks `waiting` cards for the current video without waiting for `playback.positionMs >= line.endMs` or the 5s non-waiting retry delay.

## Acceptance criteria

- [ ] Leftover files in `files/subtitle-font` are removed on startup/load when no font is set and when another font is active, never removing the active font or one being copied.
- [ ] `IllegalArgumentException` during `SubtitleFonts.pick()` returns `false`, cleans up its temp copy, leaves the previous font intact, and shows the normal error message.
- [ ] Missing, zero, or negative sample rate or channel count in `LocalAudioDecoder` or `MonoResampler` throws `IOException` / `IllegalArgumentException` (never `NullPointerException`, `NegativeArraySizeException`, or infinite loop) and surfaces the existing error in "Make subtitles with AI".
- [ ] Pausing mid-line and resuming, or replaying from `line.startMs`, yields a clip without waiting for another full playthrough; pausing up to 0.15s before `lineEnd` returns `null` rather than cutting the line short; pausing at `lineEnd` still captures without including the next line; waiting cards are checked even when paused/replaying mid-line.
- [ ] Each fix has unit and/or instrumented tests that fail without the fix.

## Release intent

`release:patch`: fixes app bugs in `app/src/main/**`.

## Validation plan

| Category | Check | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "*SubtitleFontTest" --tests "*AudioClipsTest" --tests "*LocalAudioDecoderTest" --tests "*LineAudioTest" --tests "*LineAudioScriptsTest"` | Local |
| Script check | Headless Chromium Playwright harness reproducing mid-line pause/resume, mid-line replay, and early pause | Local |
| Full CI + Managed Device Tests | `verify-build`, `managed-device-tests` (including `SubtitleFontUiTest`, `LocalAudioDecoderAndroidTest`, `LineAudioWebViewTest`), `CodeQL` | PR CI |
| Phone verification | Owner tests preview APK on phone | Physical device |
