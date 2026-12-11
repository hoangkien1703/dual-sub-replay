# Live AI captions from a live stream's sound (GitHub build)

## Status

Implemented. The owner asked for it on 2026-12-12 (Vietnam time): "add it only for Github app
version and do what you recommend", then "build another version that use Gemini … live transcript
… so we can test both (switch between them in Quick setting → Original language)". Merging waits
for the owner's phone test; this authorizes no release.

## Context / problem

A YouTube live stream often has no captions at all. AI subtitles
([spec](2026-11-08-ai-subtitles-for-videos-without-captions.md)) can't help: Gemini can't open a
live stream from its address. The app already records the page's own sound for sentence clips
(`ui/LineAudioScripts.kt`, Web Audio inside the page, no Android permission), so that sound can go
to Gemini instead.

## Goals

- A captionless live stream can get live captions written by Gemini from the stream's sound.
- Two ways, both listed in Quick settings → Original language so the owner can compare them:
  - **AI captions, live (Gemini)**: the sound streams to Gemini's live transcription
    (`gemini-transcribe-live-1`, Live API WebSocket, v1beta), lines about 1 to 2 s behind.
  - **AI captions, every 10 s (Gemini)**: about 10 s of sound at a time goes to the AI subtitle
    models (Flash-Lite first) as a WAV file, lines about 15 s behind.
- No new Android permission: no `RECORD_AUDIO`, no screen capture (the sideloaded APK's
  "sensitive permissions" warning is why the old mic feature was removed).
- GitHub build only. The Play bundle contains none of this code.

## Non-goals

- Captions for recorded videos (AI subtitles already cover them).
- Speaking or microphone features (planned after the Play Store release).
- A transcript of the whole stream: lines are live only, like Read the text on the video.

## User-visible behavior

- A live stream with no captions: the no-captions card shows **Make live captions with AI** (with a
  Gemini key) or **Add a free Gemini key**, with a line that the sound goes to Google and that on a
  free key Google may use it to improve its products. The tap starts the live mode.
- Original language lists both modes on a live stream; picking one starts it, picking anything
  else stops it.
- While listening, the overlay says "Gemini is listening to the stream…" until the first line, and
  the recovery panel has **Stop AI captions**. Lines then go through the usual live subtitles path:
  translation, word taps and cards work as for the page's own live captions.
- Nothing is sent while the video is paused, off screen or playing an ad.
- Failures stop listening and say why on the card, with Try again: no key or a refused key, the free
  limit, Gemini busy, no connection, Gemini refusing, no sound for 20 s, and (live mode) "Your
  Gemini key can't use live transcription", which points to the every-10-s mode. Nothing crashes.

## Technical constraints / invariants

- Play build (`data/PlayBuild.kt`): code that sends the stream's sound lives in `app/src/github/java`
  (`assistant/AiLiveTranscriber.kt`, `assistant/AiLiveAudioCaptioner.kt`, `data/LiveAudioChunks.kt`,
  `data/LiveTranscriptLines.kt`, `ui/LiveAudioCaptionReader.kt`); `app/src/play/java` has no-op stubs
  and `LIVE_AUDIO_CAPTIONS_BUILT = false`. `tools/check_play_bundle.py` fails a Play bundle that
  holds the socket address, the setup field, the prompt or these classes.
- Why GitHub only: YouTube's Terms of Service forbid accessing, reproducing or downloading Content
  except as the Service permits ([YouTube Terms](https://youtube.com/static?gl=GB&template=terms),
  Permissions and Restrictions 1), and Google Play's Device and Network Abuse policy lists "Apps
  that access or use a service or API in a manner that violates its terms of service"
  ([policy](https://support.google.com/googleplay/android-developer/answer/9888379?hl=en)). Play's
  Intellectual Property policy also rejects apps that facilitate copying copyrighted streams
  ([policy](https://support.google.com/googleplay/android-developer/answer/9888072?hl=en)). Sending a
  stream's sound to a third party is close enough to those lines that the Play build leaves it out.
- The Gemini key never appears in logs or messages (`redactApiKey`); the live socket carries it in
  the URL as the Live API asks, over TLS only.
- Keys take turns through `AiKeyPacer.Shared` (one take per live session, one per 10-s piece).
- The recorder keeps 90 s in page memory; nothing is written to disk.

## Proposed approach / plan

1. `ui/LiveAudioCaptions.kt` (main): `LiveAudioCaptionBridge` holds the request, status and newest
   line; `liveSample` feeds the live subtitles fallback with `aiAudio = true`.
2. View model: `listenToLiveStream(mode)`, `stopLiveAudioCaptions()`, stop on video change, on
   captions arriving and on another Original language pick.
3. GitHub reader: every 250 ms (live) or 1 s (pieces) read the recorder's runs and cut new sound.
   - Live: resample 24 kHz → 16 kHz, send 100 ms frames, show interim and final text through
     `LiveTranscriptAssembler`; renew the session at 9 minutes or on `goAway`; a model this key
     can't use hands over to the next name (`gemini-3.5-transcribe-live`).
   - Pieces: cut at the quietest 100 ms in the last 3 s (never before 6 s), skip silence, send as
     WAV with the AI subtitles JSON schema, and show the lines as far apart as they were spoken.
   - Language: the Original language picked, else Flash-Lite's language for a sample piece, else the
     script (Korean, Japanese, Chinese, Thai, Cyrillic and others).

## Acceptance criteria

- [ ] On a captionless live stream with a Gemini key, the live mode shows lines within about 2 s of
      speech, and the every-10-s mode within about 15 s; translation follows.
- [ ] Switching between the two modes in Original language works without reopening the video.
- [ ] Pausing, going off screen or an ad stops sending; playing again resumes.
- [ ] A key without live transcription shows its message and the every-10-s mode still works.
- [ ] The Play bundle check passes and the Play build shows neither button nor choices.
- [ ] No new permission in the merged manifest.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest`: windows, cuts, resampling, WAV, assembler, live messages, captioner key/model fallback | CI |
| Android lint/build | `formatCheck complexityCheck`, debug and Play builds, `check_play_bundle.py` | CI |
| Managed-device/emulator | Existing UI tests and screenshots still pass | CI |
| Physical-device/manual | Owner tests both modes on a captionless live stream with the preview APK | Owner's phone |
| Live YouTube | Same as above | Owner's phone |
| Performance (baseline/target) | Not applicable: work happens only while listening | n/a |
| Documentation/process | captions.md, ai.md, releases.md, AGENTS.md updated | PR |

## Risks / edge cases

- The live model name may change; the second name is tried, then the message points to the
  every-10-s mode.
- On a free key Google may use the sound; the card says so.
- A stream without speech (music) gives no lines; 20 s with no sound at all stops listening.

## Release intent

`release:patch`: it changes the GitHub APK.

## Implementation result

As planned. Strings in all nine interface languages (`strings_live_audio.xml`).

## Validation result

Local: ktlint (format ratchet) and detekt complexity passed on changed files; `tools/tests`
passed. Unit tests and builds run in CI; see the PR. Phone test by the owner is pending.
