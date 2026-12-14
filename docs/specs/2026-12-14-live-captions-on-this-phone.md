# Live captions on this phone (no AI key)

## Status

Implemented. The owner asked on 2026-12-14 (Vietnam time) whether live-stream real-time translation can work
without an AI key, suggesting Nemotron 3.5 ASR Streaming and a "download model (XX MB)" box under "Start AI
live captions". After a comparison (below) the owner picked a test build with Google's on-device speech
recognition and accepted the recommended UX: "keep one Start live captions button. With no Gemini key it
runs on the phone, and with a key it uses Gemini, plus a Settings choice to switch … yes do that, of course
rename the button", then asked for its own settings section. Merging waits for the owner's phone test; this
authorizes no release.

## Context / problem

AI live captions ([spec](2026-12-11-live-ai-captions-from-page-sound.md)) need a Gemini key. Most people
have none, and live streams often have no captions. The GitHub build already taps the page video's sound
as 16 kHz PCM (`window.__dualSubLiveAudio`) with no Android permission, so any speech recognizer that takes
raw audio from the app can write the captions on the phone.

Options compared (2026-12-14, sources in the thread):

| Option | Size / APK | Languages | Notes |
| --- | --- | --- | --- |
| ML Kit GenAI Speech Recognition, basic mode (picked) | ~1 MB library; Google downloads the model | en + beta ja, ko, zh (both), es, fr, de, it, pt-BR, ru, tr, pl, hi, vi | Android 12+, beta, `AudioSource.fromPfd` takes raw PCM; `RECORD_AUDIO` only for `fromMic` |
| Nemotron 3.5 ASR Streaming 0.6B | ~690 MB int8 model | 40 locales, auto language | built for NVIDIA GPUs, no phone speed numbers; too heavy next to a playing video |
| sherpa-onnx (Zipformer / SenseVoice) | +~15-20 MB native libs, 30-250 MB per language | streaming only en, zh-en, ko, fr | fallback if ML Kit fails on phones |
| Vosk | 30-80 MB per language | ~20 | weaker on fast broadcast speech |
| Android `SpeechRecognizer` | none | many | needs `RECORD_AUDIO`: ruled out (mic removed in PR #343) |

## Goals

- One **Start live captions** button on live streams and one **Live captions (real-time)** choice in
  Original language. With a Gemini key (Automatic) Gemini writes them as before; without one the phone's
  own speech recognition does: no key, no cost, the sound never leaves the phone.
- New Settings section **Live captions** (Subtitles group): **Write captions with** Automatic (default),
  This phone, Gemini; and the phone's spoken language.
- The first start on the phone shows a box: spoken language (guessed from the Original language, the last
  pick, or the title's script), and **Download and start** when Google's model isn't on the phone yet, with
  download progress in MB.
- No new permission (`RECORD_AUDIO` stays out), GitHub build only.

## Non-goals

- Bundling a model in the APK, or Nemotron/sherpa-onnx (kept as later options).
- The Play build (left out like the Gemini live captions; on-device may be allowed there later: owner's call).
- Automatic language detection on the phone (basic mode has none).

## User-visible behavior

- Panel on a live stream (waiting or no-captions card): **Start live captions** with the line "Runs on your
  phone. The video's sound never leaves it." (phone) or the old Gemini privacy line (Gemini). **Add a free
  Gemini key** only when Settings says Gemini without a key, or the phone is older than Android 12.
- Tap with the phone: Original language picked and its model on the phone → starts at once. Otherwise the
  box **Live captions on this phone** (X, spoken language menu, status: checking / download note / MB
  progress / "This phone can't recognize … speech." with **Use Gemini instead** when there is a key).
- While listening: overlay and panel say "Listening to the video…"; lines, Earlier sentences, translation
  and Paused work as with Gemini. Failures: "Speech recognition on this phone stopped.", "This phone can't
  recognize speech in this language right now.", "The speech model didn't download…", or the no-sound text.
- Heading and strings say **Live captions** (was "AI live captions") in all 9 interface languages.

## Technical constraints / invariants

- `app/src/github/java/.../ui/OnDeviceLiveCaptions.kt`: pipe (`ParcelFileDescriptor.createPipe`) → `AudioSource.fromPfd(…, STREAMING)`
  → `SpeechRecognizer` (`MODE_BASIC`, locale = `DeviceSpeechLanguage.tag`); the same page tap, drained every
  120 ms and written at the video's pace; ~0.8 s silence on pause, recognition ends after 12 s paused and
  restarts on play; partial text → `LiveTranscriptAssembler.interim`, final → `final` + rows (a piece
  without punctuation is one row, `devicePieceIsRow`).
- `ui/LiveCaptionsSetup.kt` (github): `LiveCaptionsSetupHost` answers `LiveAudioCaptionBridge.ask` and calls
  `AppViewModel.startLiveCaptions(videoId, engine, deviceLocale)`; settings section `LiveCaptionsSettingsSection`.
- `ui/LiveCaptionsEngine.kt` (main): settings keys, `resolveLiveCaptionsEngine`, `DEVICE_SPEECH_LANGUAGES`.
- Dependency `com.google.mlkit:genai-speech-recognition:1.0.0-beta1` only for debug/release/benchmark
  (not `play`); its manifest adds no permission. `tools/check_play_bundle.py` fails a Play bundle that holds
  the recognizer or these classes. Play stubs in `app/src/play/.../LiveAudioCaptionReader.kt`.
- Settings: `live_captions_engine`, `live_captions_device_language` are BACKUP (never SHARE: Gemini uses a
  key), in Reset all settings, Settings search, and the section summary.

## Acceptance criteria

- [x] No key + Automatic: the panel offers Start live captions with the phone line (device test).
- [x] Settings → Live captions → Gemini without a key: Add a free Gemini key (device test).
- [x] With a key, Automatic starts Gemini at once with no box (device test).
- [x] The box guesses Japanese from a Japanese title; with a key, a phone that can't hear it offers Gemini (device test, emulator has no Google speech service).
- [x] Engine choice, language mapping and problem texts covered by `LiveCaptionsEngineTest`.
- [x] The Play build lists no Live captions section (`PlayBuildTest`).
- [ ] Owner's phone: no key, a live stream, Start live captions → model download → lines appear, no mic prompt, no permission added.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` (`LiveCaptionsEngineTest`, `PlayBuildTest`, settings tests) | Local + CI |
| Android lint/build | CI parity line, Play bundle check | CI |
| Managed-device/emulator | `LiveCaptionsSetupUiTest`, `NoCaptionsCardUiTest` with screenshots | PR CI |
| Physical-device/manual | Preview APK on the owner's phone (ColorOS 16): download, accuracy, battery, no permission prompt | Owner |
| Live YouTube | A live news stream and a recorded video in English and Japanese | Owner |

## Risks / edge cases

- ML Kit GenAI is beta (no SLA, may change); basic mode is "similar to SpeechRecognizer" and may need
  Google's speech service on the phone. Phones without it get the "can't recognize" box (Gemini offered).
- Untested: that `fromPfd` streaming really needs no mic permission on every phone, and accuracy on music
  or overlapping voices. If it fails on the owner's phone, sherpa-onnx is the fallback.
- The model language must match the speech; a wrong pick gives wrong text (the box and Settings let the person fix it).
- Crash safety (owner phone test, build1354 crashed on Start live captions): the speech library's status check
  ended with an undeclared checked exception (a gRPC status from the phone's speech service). Every call into
  the library now catches every `Exception` and `LinkageError`, shows "can't" or "stopped", and notes the reason
  in Report a problem's log (`on-device <step>: …`). Remote switch `live_captions_on_device: off` turns the
  phone's recognition off for everyone without a release (Gemini with a key, else "add a key"), as the crash
  safety spec (2026-12-08) asks of every new optional feature.

## Release intent

Patch (APK change, GitHub build only), ships in the next release.

## Implementation result

See the PR. Validation results are recorded there and in CI.
