# AI live captions from a video's sound (GitHub build)

## Status

Implemented. The owner asked for it on 2026-12-12 (Vietnam time): "add it only for Github app
version and do what you recommend", then "build another version that use Gemini … live transcript
… so we can test both (switch between them in Quick setting → Original language)". After testing
(2026-12-12) the owner asked for one mode only: "now i want to use gemini transcript live 1 only
(remove the other option), show it right in the panel when user open live stream videos instead of
making them wait, and allow this "AI live real-time (Gemini)" (yes rename it) can be use in any video
as an option in "Original language"", and agreed that the panel offers a button rather than starting
by itself. Merging waits for the owner's phone test; this authorizes no release.

## Context / problem

A YouTube live stream often has no captions at all. AI subtitles
([spec](archive/2026-11-08-ai-subtitles-for-videos-without-captions.md)) can't help: Gemini can't open a
live stream from its address. The app already records the page's own sound for sentence clips
(`ui/LineAudioScripts.kt`, Web Audio inside the page, no Android permission), so that sound can go
to Gemini instead.

## Goals

- Any video, live or recorded, can get live captions written by Gemini from its sound:
  **AI live real-time (Gemini)** streams the sound to Gemini's live transcription
  (`gemini-transcribe-live-1`, Live API WebSocket, v1beta), lines about 1 to 2 s behind.
- A live stream offers it in the panel at once, without waiting for YouTube's captions.
- No new Android permission: no `RECORD_AUDIO`, no screen capture (the sideloaded APK's
  "sensitive permissions" warning is why the old mic feature was removed).
- GitHub build only. The Play bundle contains none of this code.

## Non-goals

- Starting by itself: the sound goes to Google, so only a tap starts it.
- A second, slower mode (10-s WAV pieces): removed on the owner's ask (2026-12-12).
- Speaking or microphone features (planned after the Play Store release).
- A transcript of the whole stream: lines are live only, like Read the text on the video.

## User-visible behavior

- A live stream: as soon as the page player says the video is live (`PageTranscriptSource.liveVideos`),
  the panel offers it above the "Finding captions" spinner, so nobody waits for the caption search
  (owner ask 2026-12-12). While the panel waits for YouTube's captions, and on the no-captions card, it shows
  **Start AI live captions** (with a Gemini key) or **Add a free Gemini key**, with a line that the
  sound goes to Google and that on a free key Google may use it to improve its products.
- Any video: Original language lists **AI live real-time (Gemini)**; picking it starts it in place
  of the video's own captions (as Text on the video does), picking anything else, **Stop AI
  captions** or **Back to captions** brings the video's captions back.
- While listening, the overlay says "Gemini is listening to the video…" until the first line, and
  ~~the panel has **Stop AI captions**~~ (removed 2026-12-12 with Copy; the panel's X only hides them, another Original language ends them, see
  [simpler panel spec](2026-12-12-simpler-ai-live-captions-panel.md)).
- **2026-12-12 real-time word-by-word upgrade (owner OK: "ok do all what you recommend"):**
  - **Default engine:** **Start AI live captions** now defaults to `gemini-transcribe-live-1` (true
    word-by-word `interimInputTranscription` ~0.5 s behind, 88 languages, `languageCode` in
    `inputTranscription`, ~6× lower cost/quota burn than `gemini-4-live-translate` because it outputs
    text only). ~~**AI live translate (Gemini 4)** stays selectable in Original language~~ Removed
    later the same day, see "Gemini 4 Live Translate removed" below.
  - **No 10–13 s Latin-script blackout:** live lines display immediately even before a language code is
    known; `inputTranscription.languageCode` updates the detected language without an extra Flash-Lite
    WAV call, and Google Translate accepts `"auto"` until a language is detected.
  - **Low-latency audio tap + Hybrid VAD:** GitHub-only `window.__dualSubLiveAudio` captures 16 kHz PCM
    in 2048-sample (~128 ms) blocks and drains in a single `evaluateJavascript` call every 120 ms
    (leaving `LineAudioScripts.kt`'s 16384-sample buffer untouched for Anki clips). Short pauses (~450 ms
    below speech RMS) send `{"realtimeInput":{"audioStreamEnd":true}}` (Google's Hybrid VAD) so turns
    finalize promptly during continuous livestreams; brief pauses/buffering (< 12 s) pause sending
    without tearing down the WebSocket.
  - **Incremental translation & clean assembly:** `LiveTranscriptAssembler` also hands out completed
    sentences or stabilized clauses from `interim` during long nonstop speech, deduplicates revised
    final turns and post-final overlap, and caps long overlay lines with `lineTail`.
  - **Word-by-word styling & live transcript:** tentative/interim tail words render softly dimmed on the
    overlay and panel while finalized words render crisp; `AppViewModel` collects `LiveAudioCaptionBridge.line`
    directly without waiting for the playback poll; `LiveSentenceHistory` uses a `LazyColumn` with a Copy
    button and DVR tap-to-seek when `mediaTimeMs > 0`.
  - Built-in YouTube roll-up live captions are unchanged (PR 391's roll-up change reached the Play
    build too and was left out of PR 390).
- **Fixes after testing PR 391 (owner screenshots 2026-12-12, "adapt it in your PR 390"):**
  - The translation under the live line is the translation of the finished sentences that are on the
    line now (`lineTranslation`), never the previous line's; until one is translated it says
    "Translating…".
  - Words Gemini sends again are shown once (`mergeSpoken`): "look to my to" then "to my right" is
    "look to my right", "shareholders" twice is one.
  - A short pause ends Gemini's turn in the middle of a sentence (the Hybrid VAD): the unfinished end
    (no full stop, under 20 words) now begins the next turn's line and goes out with its sentence
    (`LiveTranscriptAssembler.endTurn`), and goes out alone when listening stops.
  - `LiveSentenceDeduper` (one per listening run) drops a row when most of its words just went out,
    and trims words that only repeat the end of the last row, so a sentence's end never shows again
    as its own row.
- Nothing is sent while the video is paused, off screen or playing an ad.
- Failures stop listening and say why in the panel, with Try again, Back to captions and a short
  detail line for reports (the model's close reason, or the page recorder's state): no key or a
  refused key, the free limit, Gemini busy, no connection, Gemini refusing, no sound for 20 s, and
  "Your Gemini key can't use live transcription right now". Nothing crashes.

## Technical constraints / invariants

- Play build (`data/PlayBuild.kt`): code that sends the stream's sound lives in `app/src/github/java`
  (`assistant/AiLiveTranscriber.kt`, `assistant/AiLiveAudioCaptioner.kt`, `data/LiveAudioChunks.kt`,
  `data/LiveTranscriptLines.kt`, `ui/LiveAudioCaptionReader.kt`); `app/src/play/java` has no-op stubs
  and `LIVE_AUDIO_CAPTIONS_BUILT = false`. `tools/check_play_bundle.py` fails a Play bundle that
  holds the socket address, the setup field, `__dualSubLiveAudio`, the prompt or these classes.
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
- Keys take turns through `AiKeyPacer.Shared` (one take per live session).
- The live audio tap keeps at most a few seconds in page memory and tears down when stopped; nothing is written to disk.

## Proposed approach / plan

1. `ui/LiveAudioCaptions.kt` (main): `LiveAudioCaptionBridge` holds request, status, newest line
   (with `tentativeStart` for dimmed interim words) and live sentences; `AppViewModel` collects `line` reactively without waiting for the 100 ms playback poll.
2. `assistant/AiLiveTranscriber.kt` (github): parse `inputTranscription.languageCode`, support
   `sendAudioStreamEnd()`, pass `languages` hint when user picked an Original language, try top-level
   `inputAudioTranscription`/`outputAudioTranscription` first for Live Translate.
3. `data/LiveTranscriptLines.kt` (github): handle incremental sentences/clauses from `interim`,
   revised final turns without duplication, post-final overlap trimming, `tentativeStart` calculation,
   and `lineTail` capping for `LiveTranslationPairer`.
4. `ui/LiveAudioCaptionReader.kt` (github): low-latency `window.__dualSubLiveAudio` tap (16 kHz,
   2048-sample blocks, single `drain()` every 120 ms), client-side RMS Hybrid VAD sending
   `audioStreamEnd` on short pauses, keep WebSocket open across brief pauses/buffering (< 12 s),
   and remove the 8 s Flash-Lite WAV language-guess bottleneck.
5. `ui/LiveSubtitleRecovery.kt`, `ui/SubtitleWordHighlight.kt`,
   `ui/CaptionPresentation.kt`, `ui/LearningPlayerRoot.kt` (main): display `liveOriginal` even before
   a language code is known (Google translates with `"auto"`), dim tentative tail words, show under
   the line only the translations of its own sentences (`lineTranslation`), and render `LiveSubtitlePanel` with a `LazyColumn` transcript, Copy button, and DVR seek.

## Acceptance criteria

- [ ] On a live stream with a Gemini key, Start AI live captions uses `gemini-transcribe-live-1` by
      default; Latin-script lines appear immediately without waiting for a separate language guess,
      tentative words show dimmed, and translations + Earlier sentences update even during continuous speech.
- [ ] On a live stream, Start AI live captions shows while the panel still says Finding captions.
- [ ] On a recorded video, Original language lists **AI live real-time (Gemini)** and no longer
      **AI live translate (Gemini 4)**; picking it replaces captions, and Stop AI captions or another
      pick brings them back.
- [ ] Pausing (< 12 s) pauses sending without dropping the session; longer pauses, off screen or an
      ad close and resume cleanly when playing again.
- [ ] A key without live transcription shows its message, with Back to captions.
- [ ] The translation under the live line belongs to the words on it; no row repeats words of the
      row before it, and a sentence cut by a short pause shows as one row.
- [ ] Built-in YouTube roll-up live captions work as before on both builds.
- [ ] The Play bundle check passes and the Play build contains no live AI audio code (`__dualSubLiveAudio`,
      `BidiGenerateContent`, `inputAudioTranscription`, etc.).
- [ ] No new permission in the merged manifest.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest`: live audio tap parser, Hybrid VAD, assembler interim/final/overlap/tentative, repeated words merged, carried sentence ends, row dedupe, line translation, auto-language live translation | Local + CI |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest`, Play bundle check, `tools/tests` | Local + CI |
| Managed-device/emulator | `NoCaptionsCardUiTest` (including live word-by-word overlay + live transcript Dark & Light screenshots) | PR CI |
| Physical-device/manual | Owner tests a live stream and a recorded video with the preview APK | Owner's phone |
| Live YouTube | Same as above | Owner's phone |
| Performance (baseline/target) | Low-latency tap runs only while listening; `PageCpuUseTest` stays green | PR CI |
| Documentation/process | captions.md, ai.md, releases.md, AGENTS.md, spec updated | PR |

## Risks / edge cases

- The live model name may change; the second name (`gemini-3.5-transcribe-live`) is tried, then the
  panel says the key can't use live transcription, with the model's reason in the detail line.
- On a free key Google may use the sound; the card says so.
- A stream without speech (music) gives no lines; 20 s with no sound at all stops listening.

## Release intent

`release:patch`: it changes the APK (GitHub AI live captions; the live panel's list layout in both builds).

## Gemini 4 Live Translate removed (2026-12-12)

Owner, after testing build 1260: "also remove the "AI live translate (Gemini 4)", since we won't use
that in latest version anymore". Original language now lists only **AI live real-time (Gemini)**
(`gemini-transcribe-live-1` plus the app's translation), which the panel's Start AI live captions
already used. Removed with it: `LIVE_AI_TRANSLATE_CHOICE`, `LiveAudioWay`, the request's `target` and
`fallback`, `LiveAudioCaptionBridge.retarget`, Gemini's own translation on lines and sentences
(`translated`), `LIVE_TRANSLATE_MODELS`, `liveTranslateSetup`, the `Heard`/`Translated` events,
`LiveTranslationPairer`, `growText`, the reader's Live Translate session, and the
`live_audio_translate_choice` string in all 9 interface languages. The choice was never saved
(picking it only started listening for the open video), so no migration is needed: a user who had it
running gets the video's captions back when the app restarts or the video changes, and can pick
AI live real-time (Gemini) again.

Tests: `LiveAudioSentencesTest` checks the list marks the one AI live choice while listening or stopped
and that no strings file still has the choice; `AiLiveTranscriberTest` checks an output transcription
is ignored. Not verified here: a phone test of the preview APK (owner).

## Implementation result

Pending implementation on `antigravity/realtime-live-captions` (building on PR #390).

## Validation result

Pending.
