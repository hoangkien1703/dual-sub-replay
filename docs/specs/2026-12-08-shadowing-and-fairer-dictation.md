# Shadowing play mode and fairer Dictation

## Status

Implemented; the Shadowing part is superseded by
[Shadowing without the microphone](2026-12-08-shadowing-without-microphone.md) (no recording, no
`RECORD_AUDIO`). The Dictation part stands. The owner asked on 2026-12-08 to "do what you recommend" after a scan of forks and similar
projects: Shadowing (record and compare) first, then fairer Dictation checking. The third pick, one
AnkiDroid subdeck per language, was dropped because it already exists (`ankiDeckName`,
`DualSub Replay::<language>`). Merge and release need the owner's OK.

## Context / problem

- New apps are built around shadowing: LinguaCap "Shadowing Reactor" (iOS, record yourself, word match,
  Pro $7.99 a month), [english-trainer](https://github.com/Oliviaviaviavia/english-trainer) (MIT) and
  [lingotube](https://github.com/cpyau2/lingotube). DualSub Replay could pause for shadowing
  (Repeat each line → Pause between repeats) but could not let the learner hear themselves.
- Dictation counted "do not" wrong for "don't" and "five" wrong for "5", and had no help between
  dots and Show. The [z2846852 fork](https://github.com/z2846852/dual-sub-replay) accepts contractions
  and has graduated hints.

## Goals

- Settings → Study tools → Play mode → **Shadowing**: after each line the video pauses, the app
  listens while the learner says the line, plays their voice back once, and the video plays on.
- Hands-free: the turn ends by itself after the learner stops speaking; nothing new on the main
  screen. The subtitle panel shows one status row only while something happens.
- The microphone is asked for only when Shadowing is picked (Settings) or Allow is tapped in the
  panel. The voice lives in memory for one turn: never saved, never sent.
- Dictation (English): a contraction and its full form count the same ("don't" = "do not",
  "he's" = "he is" or "he has", "can't" = "cannot"), and so do numbers 0 to 999 and their words
  ("5" = "five", "25" = "twenty-five"). A **Hint** button turns the hidden row's dots into each
  word's first letter.

## Non-goals

- No pronunciation score or word match (needs the phone's speech recognizer, often online; a later
  step after a test on the owner's phone). No phoneme scoring (needs a paid service).
- No saved recordings, history or statistics.
- No status row in full screen, the overlay or TV: the turn still runs there (audio only).
- Contractions and numbers only for English; other languages keep checking words as typed.

## User-visible behavior

- **Shadowing turn:** the line plays, the video pauses at its end, and the panel shows "Your turn:
  say the line" with **Done**. The turn ends 1.1 s after the learner stops speaking, at Done, or at a
  limit of twice the line plus 2.5 s (4 to 20 s). With nothing said for 6 s the video simply plays on.
  Then "Your voice" shows while the recording plays back (made up to 4 times louder when quiet, with
  0.2 s before and 0.25 s after the voice), and the video plays on.
- Pressing play, tapping a line, seeking or opening another video ends the turn at once, without a
  playback and without playing the video on.
- **No microphone:** Shadowing pauses after each line like Pause after each line, and the panel
  shows "Shadowing needs the microphone" with **Allow** (when Android no longer shows its dialog,
  Allow opens the app's system settings).
- **Dictation Hint** (before Check or Show): "W• b•••• t• m••• a s••••••". Per-character languages show
  the first character and dots.

## Technical constraints / invariants

- One WebView; the play modes still only send pause, seek, speed and play scripts to the page video.
  The microphone is recorded with `AudioRecord` while the video is paused, so the video's sound is not
  recorded. Playback uses one `AudioTrack` without audio focus, so YouTube's page keeps its session.
- `RECORD_AUDIO` with `uses-feature android.hardware.microphone required=false`, so Google Play still
  offers the app to TVs and phones without a microphone. PRIVACY.md says what the microphone is used for.
- All new text in the 9 interface languages. The AI assistant can pick `shadowing`.

## Proposed approach / plan

- `StudyPlayMode.SHADOWING`; the driver's line end returns `StudyAction.Shadow(lineMs)`.
- `StudyPlaybackRunner` pauses, starts `ShadowingVoice` and plays the video on in its end callback if
  nothing moved (`resumeToken`); a learner seek or play cancels the turn.
- `ui/ShadowingTurn.kt` (pure, unit-tested): `ShadowingTurnDetector` (noise from the first 210 ms,
  speech = 3 frames over 3× noise and 0.012 RMS), limits, playback range, gain.
- `ui/ShadowingVoice.kt`: 16 kHz mono recording thread, `AudioTrack` static playback, Compose phase.
- `ui/ShadowingStatus.kt`: the panel row (`ShadowingStatusContent`), microphone check and request.
- `data/DictationCheck.kt`: `EnglishForms` (typed words to canonical atoms; line words accept every
  form) and `hintText`; `DictationState.hint`.

## Acceptance criteria

- [x] Shadowing asks the runner for a turn at each line end with the line's length (`StudyPlaybackTest`).
- [x] The turn ends after silence, ignores clicks and room noise, and stops at its limit (`ShadowingTurnTest`).
- [x] A cancelled turn never plays the video on; Done ends a real turn on the emulator (`ShadowingUiTest`, CI).
- [x] Contractions and numbers count as the same in English only; Hint shows first letters (`DictationCheckTest`, `DictationUiTest`).
- [ ] On the owner's phone: the turn starts after a line, ends after speaking, plays the voice back, and the video goes on.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `ShadowingTurnTest`, `StudyPlaybackTest`, `DictationCheckTest`, `AiAssistantActionsTest`, `SettingsSearchTest` pass | Cloud container, passed 2026-12-08 |
| Android lint/build | CI `verify-build` | PR CI |
| Managed-device/emulator | `ShadowingUiTest`, `DictationUiTest` with screenshots | PR CI (no KVM in the container) |
| Physical-device/manual | Pick Shadowing, allow the microphone, play a video, speak after a line | Owner's phone, preview APK |
| Live YouTube | Same as above on a real video | Owner's phone |

## Risks / edge cases

- Phones with heavy noise suppression may record quietly: the gain makes up to 4×.
- Bluetooth headphones: Android records from the phone's microphone and plays back through the
  headphones, which is fine for shadowing.
- A turn in full screen has no visible status; the phone's own microphone indicator shows.
