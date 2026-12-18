# My transcripts and the Music settings section

## Status

Implemented

## Context & goals

- Problem / trigger: owner request 2026-12-18: "allow add custom transcript for specific video. of by default, if users
  turn on it it will show in quick setting. this feature will help especially for people want to add their transcript
  to music video (should we have new setting section for music, and add the option that suggest use LRCLIB like we
  already did - on by default)". The owner then asked to follow how other apps do it, and picked "Both now" for a
  timing shift saved per video and syncing by tapping.
- What other apps do (checked 2026-12-18): video players load an SRT and offer a subtitle delay in a big step then a
  fine one (users complain when the delay isn't kept); YouTube subtitle add-ons load SRT but mostly forget it per video;
  lyrics apps sync plain lines by tapping as each line starts, then shift them all.
- Goals: a learner adds their own lyrics or transcript to one YouTube video, by pasting or opening a file (.lrc, .srt,
  .vtt, plain text), edits or removes it, moves its timing, and can time plain lines by tapping. A Music section holds
  the existing LRCLIB suggestion as a setting, on by default.
- Non-goals: sharing transcripts, Bilibili videos, word-by-word timing, any new network request.

## User-visible behavior & invariants

- Settings → Subtitles → Music (after Layout): **Suggest synced lyrics** (on by default; off hides "Get real lyrics"
  offers and the no-captions card's lyrics-first try, while "Song lyrics (LRCLIB)" stays in Original language) and
  **My transcripts** (off by default). Both are SHARE settings and reset with Reset all settings.
- With My transcripts on and a YouTube video open, the subtitle panel's gear popup shows **My transcript**. Its dialog
  has the text field, Open a file, Sync by tapping, Save, and Remove (asks first) once one is saved. Typed changes ask
  before they are dropped. The field says how many timed lines, or lines without times, it found.
- Plain lines are spread over the video by their length. LRC and SRT/WebVTT keep their own times.
- A saved transcript shows instead of YouTube's captions while Original language is Auto, and is listed as
  "My transcript" in Original language; picking a YouTube track shows that track instead.
- Timing (only for the saved text, unchanged): −0.5 / −0.1 / +0.1 / +0.5 s buttons, up to ±60 s, kept per video;
  saving new text starts again from 0.
- Sync by tapping: a bar at the bottom over the video plays it from the start; Now marks where the shown line begins,
  Undo goes back one line and seeks there, Done (or the last line) saves the result as LRC. Lines left untapped share
  the rest of the video.
- Stored in the app's files folder (`files/my-transcripts/`: `<id>.json` lines, `<id>.txt` text, `<id>.shift`), at most
  512 KiB and 5 000 lines each. Files are opened with the system picker (no permission). Play build: no network calls.

## Plan

1. `data/MyTranscripts.kt`: parsing, store, shift, tap results.
2. `ui/MusicSettings.kt`, `ui/MyTranscriptDialog.kt`; hook into the gear popup, Original language and the view model.
3. Strings in all 9 languages; settings search, summaries, backup scopes, reset.
4. Unit tests and a device UI test with screenshots (dark and light).

## Acceptance criteria

- [x] Paste or open LRC, SRT, VTT or plain text; save, edit, remove; timing kept per video.
- [x] Off by default; gear popup entry only when on; Suggest synced lyrics on by default without changing saved settings.
- [x] Existing invariants (settings scopes, search anchors, Play build checks) covered by existing tests.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `MyTranscriptsTest`, `SettingsSummariesTest`, `SourcePreferenceTest`, `MyTranscriptDialogTest` | CI |
| CI / device tests | `MyTranscriptUiTest` with screenshots | CI managed device |
| Manual / live YouTube | Paste lyrics on a music video, shift timing, sync by tapping | Owner's phone |

## Release intent

`release:patch`: new feature in the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the PR's checks.
