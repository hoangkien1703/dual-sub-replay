# Shadowing without the microphone

## Status

Implemented. Supersedes the Shadowing part of
[Shadowing play mode and fairer Dictation](2026-12-08-shadowing-and-fairer-dictation.md). The owner
asked on 2026-12-08 to remove the recording ("the recording one make our app become suspicious") and
agreed to keep Shadowing as pause-and-repeat. He asked for the app to be updated right after.

## Context / problem

v1.9.58 added `RECORD_AUDIO` for Shadowing's record-and-play-back turn. On the owner's phone
(ColorOS 16) installing it showed "Sensitive permissions requested", which makes the app look
suspicious. A language app that plays YouTube videos should not need the microphone.

## Goals

- No `RECORD_AUDIO` in the merged manifest, and no recording or playback code.
- Shadowing still gives the learner a turn after each line to say it aloud.

## Non-goals

- Pronunciation scoring or speech recognition (those need the microphone too).

## User-visible behavior

- Settings → Study tools → Play mode → Shadowing: "After each line, the video waits while you say
  the line aloud, then plays on." Picking it asks for nothing.
- After each line the video pauses and "Your turn: say the line" shows under the transcript with
  **Done**. The video plays on after the line's length and a half plus a second (at least 2 s, at
  most 15 s), or at once on Done. Pressing play, tapping another line, or leaving the video ends
  the turn without playing on twice.
- The "Your voice" and "Shadowing needs the microphone / Allow" rows are gone.

## Technical constraints / invariants

- Keep the stored value `shadowing` and the AI assistant's `shadowing` choice, so the setting and
  old chats keep working.
- `PRIVACY.md` no longer mentions the microphone; the app asks for no microphone access.

## Proposed approach / plan

- Delete `ui/ShadowingVoice.kt` and the turn detector; `ui/ShadowingTurn.kt` now holds a small
  `ShadowingTurn` state (waiting, finish, cancel) and `shadowingWaitMs`.
- `StudyPlaybackRunner.shadow` pauses, starts the turn, and posts its end after `shadowingWaitMs`,
  guarded by the same resume token as Pause between repeats.
- Remove `RECORD_AUDIO`, the `android.hardware.microphone` feature line, the permission request in
  Study tools settings, the unused strings (9 locales) and the `STUDY_TOOLS` problem area.

## Acceptance criteria

- [x] The debug app requests no `RECORD_AUDIO` (`ShadowingUiTest.theAppDoesNotAskForTheMicrophone`).
- [x] The wait is the line and a half plus a second within 2 to 15 s, and Done or cancel end a
  turn once (`ShadowingTurnTest`).
- [x] The Your turn row shows with Done while waiting and nothing between turns (`ShadowingUiTest`,
  evidence `shadowing-your-turn`, `shadowing-your-turn-light`).
- [ ] On the owner's phone: installing shows no sensitive-permission warning, and a Shadowing turn
  pauses, then plays on.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `ShadowingTurnTest`, `StudyPlaybackTest`, `AiActionsTest` pass | Cloud container |
| Android lint/build | `lintDebug`, merged manifest has no `RECORD_AUDIO` | Cloud container |
| Managed-device/emulator | `ShadowingUiTest` passes and saves screenshots | PR CI |
| Physical-device/manual | Install the release; no permission warning; try Shadowing | Owner's phone |

## Risks / edge cases

- People who allowed the microphone in v1.9.58 keep that grant in Android until they uninstall,
  but the app no longer requests or uses it.
