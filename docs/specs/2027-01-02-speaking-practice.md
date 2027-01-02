# Speaking practice and assistant dictation

Owner request supersedes the December no-microphone decision. ColorOS may show an install warning again.
Release intent is a feature in both builds, subject to device checks and updated Play disclosures.

## Plan and acceptance

- Keep timed Shadowing without permissions. A microphone tap on Your turn opens a practice dialog
  pinned to the line that ended. Record explicitly, stop within 15 seconds, replay or retake locally.
  Leave the dialog to finish. Discard on cancellation or background. No recording in persistent storage.
- Only an explicit send shares the take and target with Gemini using the learner's key and shared pacing.
  Show a short coaching suggestion with no score or assistant actions. A missing key never blocks replay.
- Android speech recognition fills an editable assistant draft, never sends it. Explain network use.
- Validate turn holds, target selection, request and response handling, translations and UI in CI.
  Check denial, interruptions, audio routing, recognition and real Gemini on a physical device before release.

## Both builds

Owner confirmed both builds on 2027-01-02. Keep recording available even in builds without the
assistant. Show the send action only with an enabled assistant. Use the selected Gemini credential
and a build hook to reject indirect routes before encoding any audio. No automatic key fallback.
