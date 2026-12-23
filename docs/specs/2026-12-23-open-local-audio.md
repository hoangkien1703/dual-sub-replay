# Open audio files in Explore

## Status

Implemented

## Context & goals

- Problem / trigger: [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81), jhonecard: Explore's
  Open local video does not offer MP3 files, so a podcast cannot be studied with its subtitles.
- Cause: only the file picker was in the way (`video/*`). The player, the subtitle files (`.lrc` too) and the AI subtitles
  already work from a file's sound.
- Goals: pick an audio file, play it with two-language lines, and make its lines with AI like a video's.
- Non-goals: sound that goes on with the screen off or behind other apps, album pictures, playlists.

## User-visible behavior & invariants

- The card says "Open local video or audio" and the list under it "Recent files", in all 9 interface languages.
- An audio file opens in the same player. While the controls are away, a music note stands where the picture would be.
- Everything else (lines, tap to learn, speed, loop, where you stopped) is the same as for a video.
- Explore stays in the GitHub build only. No new permission: the system file picker gives the app that one file.

## Plan

1. `LOCAL_MEDIA_TYPES` for the picker: videos, audio, and `application/ogg`, the type some phones give Ogg files.
2. `isSoundOnly` looks at the file's tracks, because a video can also say it is 0 wide until its first picture.

## Acceptance criteria

- [x] An audio file plays with its translated lines and shows no error.
- [x] A video looks the same as before.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Device tests | `ExploreUiTest.anAudioFilePlaysWithItsSubtitles` plays a real (silent) WAV file | GitHub Actions |
| Manual | Open an MP3 from the phone, add an `.lrc` or `.srt` file, or make lines with AI | Phone |

## Release intent

`release:patch` (reaches the APK, no label).

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: CI; not tried with a real MP3 on a phone yet.
