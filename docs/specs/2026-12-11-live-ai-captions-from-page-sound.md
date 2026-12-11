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
([spec](2026-11-08-ai-subtitles-for-videos-without-captions.md)) can't help: Gemini can't open a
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
  the panel has **Stop AI captions**.
- Gemini 4 Live Translate first (owner pick 2026-12-12, after build 1252 showed long rows, rows cut
  mid-sentence and rows stuck on "Translating…"): one session hears the sound and translates it into
  the target language (`gemini-4-live-translate`, then `gemini-3.5-live-translate-preview`;
  `translationConfig.targetLanguageCode`, `echoTargetLanguage`, `inputAudioTranscription` and
  `outputAudioTranscription`; its spoken answer is ignored). The words heard and their translation
  both fill in as they come. `LiveTranslationPairer` pairs them one sentence each once a sentence has
  ended on both sides, and the rest at the end of a turn; those go to the list with Gemini's own
  translation, so Google translates nothing. The setup is tried with the transcription switches inside
  `generationConfig` (Google's guide) and at the top level (the Python SDK), and the first that works
  is kept. A new target language starts listening again (`LiveAudioCaptionBridge.retarget`).
- Both ways can be compared (owner ask 2026-12-12): Original language lists **AI live real-time
  (Gemini)** (the live transcription with the app's translation) and **AI live translate (Gemini 4)**
  (`LIVE_AI_TRANSLATE_CHOICE`, Live Translate alone: a key that can't use it says so in the panel).
  The panel's Start AI live captions uses Live Translate and falls back to the transcription.
- When the Start button's run can't use Live Translate (every setup refused, or the session refused
  before any word came back), it falls back to the live transcription: the line fills in word by word and is
  never translated word by word (re-translating every new word never caught up). Each finished
  sentence is translated once (`LiveTranscriptAssembler.takeSentences`/`takeRest`): a sentence ends at
  its full stop, or after 20 words if the speaker never ends one. A turn that comes finished all at
  once is still cut into sentences (build 1252 showed whole turns as one row), and there is no pause
  cut (it split sentences in the middle). Translations run one after another and are never dropped
  when the next sentence comes (they used to stay on "Translating…"). The translation under the line
  is the newest finished sentence's.
- The panel lists the finished sentences under **Earlier sentences**, newest first, with their
  translations and tappable words, until the video is left or AI captions stop (100 kept, 50 shown,
  the newest 30 translated).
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
- Keys take turns through `AiKeyPacer.Shared` (one take per live session).
- The recorder keeps 90 s in page memory; nothing is written to disk.

## Proposed approach / plan

1. `ui/LiveAudioCaptions.kt` (main): `LiveAudioCaptionBridge` holds the request, status and newest
   line; `liveSample` feeds the live subtitles fallback with `aiAudio = true`.
2. View model: `listenWithAi()` takes over the video's captions (`takeOverCaptions`, shared with
   Text on the video); `leaveLiveAudio()` stops and reloads the captions; stop on video change and
   on another Original language pick. Captions arriving no longer stop it (that stopped the first
   test build every second on a stream whose player listed a captions menu).
3. GitHub reader: every 250 ms read the recorder's runs, resample 24 kHz → 16 kHz, send 100 ms
   frames, show interim and final text through `LiveTranscriptAssembler`; renew the session at
   9 minutes or on `goAway`; a model this key can't use hands over to the next name
   (`gemini-3.5-transcribe-live`).
   - Language: the Original language picked, else Flash-Lite's language for a sample piece, else the
     script (Korean, Japanese, Chinese, Thai, Cyrillic and others).
4. The choice's code is `track:liveaicaptions` with no dash: the Selected mark compares codes after
   dropping a region (`-…`), so the first build's two `track:live-ai-…` codes were both marked.

## Acceptance criteria

- [ ] On a live stream with a Gemini key, the panel offers Start AI live captions at once, and lines
      show within about 2 s of speech; each finished sentence's translation follows once, and the
      panel keeps the earlier sentences with their translations.
- [ ] On a live stream, Start AI live captions shows while the panel still says Finding captions.
- [ ] On a recorded video, Original language → AI live real-time (Gemini) replaces its captions,
      and Stop AI captions or another pick brings them back; only that choice shows Selected.
- [ ] Pausing, going off screen or an ad stops sending; playing again resumes.
- [ ] A key without live transcription shows its message, with Back to captions.
- [ ] The Play bundle check passes and the Play build shows neither button nor choices.
- [ ] No new permission in the merged manifest.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest`: windows, resampling, WAV, assembler, live messages, captioner key/model fallback | CI |
| Android lint/build | `formatCheck complexityCheck`, debug and Play builds, `check_play_bundle.py` | CI |
| Managed-device/emulator | Existing UI tests and screenshots still pass | CI |
| Physical-device/manual | Owner tests a live stream and a recorded video with the preview APK | Owner's phone |
| Live YouTube | Same as above | Owner's phone |
| Performance (baseline/target) | Not applicable: work happens only while listening | n/a |
| Documentation/process | captions.md, ai.md, releases.md, AGENTS.md updated | PR |

## Risks / edge cases

- The live model name may change; the second name is tried, then the panel says the key can't use
  live transcription, with the model's reason in the detail line.
- Live Translate's heard text and translation may not split into the same sentences; the pairing then
  drifts within a turn and is set right at the turn's end. It also answers with sound (ignored), which
  may use the free key's limits faster than the transcription did.
- On a free key Google may use the sound; the card says so.
- A stream without speech (music) gives no lines; 20 s with no sound at all stops listening.

## Release intent

`release:patch`: it changes the GitHub APK.

## Implementation result

As planned. Strings in all nine interface languages (`strings_live_audio.xml`). The 10-s mode was
built first and removed on 2026-12-12.

## Validation result

Local: ktlint (format ratchet) and detekt complexity passed on changed files; `tools/tests`
passed. Unit tests and builds run in CI; see the PR. Phone test by the owner is pending.
