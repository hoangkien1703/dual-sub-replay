# Explore: videos saved on the phone with dual subtitles

## Status

Approved for implementation (owner pick "Start fresh PR", 2026-12-19, after the PR 484 review). Replaces PR 484's
approach; PR 484 stays open until the owner decides.

## Context & goals

- **Problem / trigger:** PR 484 added an Explore page with local video playback, website streaming and live capture
  of other apps' sound. It asked for three new permission prompts (microphone/recording, screen capture, display
  over other apps), captured every app's sound, stopped after 20 s of silence because streaming always reported
  "playing", and guessed replay times 2.5 s back. The owner wants as few permission prompts as possible.
- **Goals:**
  1. Watch a video saved on the phone with dual subtitles, opened from the side menu (GitHub build only).
  2. Subtitles from the video's own subtitle file first (SRT, VTT, LRC and the other timed formats My transcripts
     reads), translated with the app's translator, with word taps opening the usual word card.
  3. For a video with no subtitle file, "Make subtitles with AI" sends the file's own sound to the same Gemini
     subtitle request YouTube AI subtitles use, a clip at a time, with real times, only on that tap.
  4. A recent videos list that remembers where each video stopped and opens it again after the app restarts.
- **Non-goals:** website streaming, live capture of other apps' sound, any new permission, the Play build, a second
  WebView or Media3, saving local-video words with replay links (they have no YouTube id).

## User-visible behavior & invariants

- **Side menu:** Explore (globe icon) between Practice and Progress, GitHub build only. Opening it pauses YouTube.
- **Home:** "Open a video on this phone" card (Android file picker, `video/*`), then Recent videos: name and
  "Stopped at 1:05" or "Not started yet", with a remove button that gives the file's permission back and deletes its
  saved subtitles. At most 20 videos; the oldest falls off the same way.
- **Video page:** back arrow, name, close. The video plays in a framework `VideoView` (16:9, or full screen with
  the full-screen button) from where it stopped (from the start again within 5 s of the end), with the playing
  line and its translation over the video. Under it: Add subtitle file, Make subtitles with AI (Continue AI
  subtitles when Gemini stopped part way), the note that AI subtitles use the learner's Gemini key and send the sound
  only on a tap, the Spoken and Target language buttons, Remove subtitles, and the lines list (tap a line to play
  it, tap a word for the word card).
- **AI subtitles:** the sound is decoded on the phone into 3-minute, 16 kHz mono WAV clips (about 5.8 MB, under
  Gemini's 20 MB inline limit). Silent clips are skipped. Each clip's lines move to video time, a line heard at the
  end of one clip and again at the start of the next is kept once, and the subtitles are saved after every clip, so
  Stop or a closed page continues later from the clip it stopped in. Gemini's spoken language replaces the guessed one
  on a new AI transcript. Problems use the existing AI subtitles texts (no key, limit, busy, network, refused, no
  speech).
- **Storage:** the recent list and each video's subtitles are JSON in `noBackupFilesDir/explore`, left out of
  backups. The video stays where it is; only its `content://` address is kept, with a persistable read grant.
- **Invariants:**
  - No new manifest permission (`docs/agents/ui-rules.md`, Explore).
  - One WebView, no Media3; Explore's `VideoView` is not a second online player (`docs/project/areas/player.md`).
  - Gemini runs only on an explicit tap (`docs/project/areas/ai.md`).
  - All new strings in all 9 interface languages (`strings_explore.xml`).

## Plan

1. `data/AiSubtitles.kt`: share the subtitle request between the YouTube body and a new
   `aiAudioSubtitleRequestBody(wav)` (inline `audio/wav`, prompt with clip-relative times).
   `assistant/AiVideoSubtitles.kt`: `audioPart(wav, lengthMs)` using the same model fallback and pacing.
2. `data/AudioClips.kt` (clip ranges, downmix, resampler, WAV, silence, joining clips) and
   `playback/LocalAudioDecoder.kt` (MediaExtractor + MediaCodec).
3. `data/LocalVideos.kt`: recent list, positions, saved transcripts, subtitle file language from its name, store.
4. `ui/ExplorePage.kt`, `ui/ExplorePlayer.kt`, `ui/ExploreSession.kt`; drawer item in `ui/AppNavigation.kt`;
   wiring in `ui/DualSubApp.kt` and `ui/AppViewModel.kt`; `readTranscriptFile` shared from `MyTranscriptDialog.kt`.
5. Strings in 9 languages; PRIVACY.md; `docs/agents/ui-rules.md`; area docs.

## Acceptance criteria

- [ ] Explore shows in the GitHub build's side menu only and asks for no permission.
- [ ] A picked video plays, its subtitle file shows translated lines, and the recent list reopens it where it stopped.
- [ ] Make subtitles with AI sends the sound clip by clip and saves after each clip; Stop and Continue work.
- [ ] Unit tests for clips, WAV, resampling, joining, recent list, storage and the request body pass.
- [ ] UI screenshots (dark and Light) of the home and video pages look right.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `LocalVideosTest`, `AudioClipsTest`, `AiAudioSubtitlesTest`, `ExploreLinesTest` pass | CI `verify-build` |
| CI / device tests | `ExploreUiTest` (home and video page, dark and Light screenshots) | CI managed device |
| Manual | Install the preview APK, open an MP4 with and without an `.srt`, make AI subtitles for a few minutes, reopen from Recent | Owner's phone |

## Release intent

`release:patch` — new GitHub-build feature in the APK.

## Results (fill after implementation)

- Implementation & deviations:
- Validation (passed / failed / not run):
