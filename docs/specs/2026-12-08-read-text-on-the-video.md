# Read the text burned into the video

## Status

Implemented, waiting for CI and the owner's phone test. Owner said "you could try it" on 2026-12-08 in the
project thread "Find features that make users say wow" (idea 1 of the research report). Merge and release need the
owner's OK.

## Context / problem

Many videos learners watch have no caption track but show their subtitles painted into the picture: Chinese and
Korean dramas and variety shows, many Shorts, fan uploads. A Reddit user hit this with a Chinese video on 2026-11-24
([no-captions spec](archive/2026-11-24-no-captions-on-the-video.md)). Today the app can only offer AI subtitles, which need a
Gemini key and listen to the speech, not the text on screen. Desktop learners use OCR tools (YomiNinja) for this; no
phone learning app reads burned-in subtitles.

The app already draws the page video into a canvas for Anki card pictures
([spec](archive/2026-11-10-anki-card-picture-and-front.md), `webLinePictureScript`), so the frame is readable without a
permission.

## Goals

- On a video with no captions, one tap on **Read the text on the video** turns the text at the bottom of the picture
  into the live subtitle line: original, translation, tappable words, word card and Save, like live captions.
- Everything happens on the phone: no key, no account, no server, nothing saved or sent.
- It costs nothing while the video is paused or the app is off screen, and little while it plays.

## Non-goals

- No transcript, tap-to-replay or Whole transcript for read lines yet (lines show live, like live captions). Keeping
  read lines as a track is a possible follow-up.
- No automatic start (no setting). On videos with captions it starts only when picked in the Original language list
  (follow-up below).
- No Bilibili yet (its video comes from another site, so the canvas may be locked).
- No reading text anywhere else in the picture (signs, slides): only the bottom band, where subtitles sit.

## User-visible behavior

- **No captions:** the no-captions card (panel) and the box on the video show **Read the text on the video** next to
  the AI subtitles button. It needs no key.
- **Reading:** the card gives way to the live subtitle line. While no text is on the picture the status says
  "Reading the text on the video…". A read line shows with its translation and works like a live caption.
- **First use:** Google Play services downloads the text reader once; the status says "Getting the text reader
  ready…" meanwhile.
- **Can't read:** without Google Play services, or when the reader fails, the status says "This phone can't read
  text on videos." and the card's buttons return.
- Opening another video stops reading; each video needs its own tap.
- **Videos with captions (follow-up, owner OK 2026-12-08 "yes try it"):** burned-in subtitles are usually written by a
  person and beat YouTube's automatic captions, so the Original language list offers **Text on the video** after
  the video's tracks. Picking it reads the picture in place of the captions for this video only (the choice is not
  saved). Picking a track, Auto, the song lyrics or the AI transcript brings the captions back; so does a phone that
  can't read text, and the choice then leaves the list for that video.

## Technical constraints / invariants

- One WebView; the script only draws the page video into its own canvas and reads it back. It checks `https:` +
  `*.youtube.com`, the page's video id and ads like `webLinePictureScript`, and never changes the video or the page.
- Frames stay in memory only; nothing is written to disk or sent anywhere.
- ML Kit text recognition v2, **unbundled** (`play-services-mlkit-text-recognition*`, about 260 KB per script in the
  APK; the model comes from Google Play services on first use). Bundled models would add about 4 MB per script per
  ABI ([ML Kit docs](https://developers.google.com/ml-kit/vision/text-recognition/android)).
- No new permission. `SYSTEM_ALERT_WINDOW` and `RECORD_AUDIO` stay out.
- User-visible text in `strings_ai_subtitles.xml` with all 9 interface languages.

## Proposed approach / plan

- `ui/ScreenTextScripts.kt`: `webScreenTextFrameScript(videoId)` draws the bottom 40% of the video at most 960 px
  wide, compares a 48 × 12 grey signature with the last one, and returns `{same:true}` or the band as a JPEG data
  URL with the video time.
- `data/ScreenText.kt` (pure, unit-tested): which recognizer to use from the video title's script; which OCR lines
  are the subtitle (centred, bottom-most group, confident, the model's own script when lines mix scripts); joining
  lines; the language code from the script or ML Kit's guess; `ScreenTextStabilizer` keeps a line through OCR noise
  (similarity ≥ 0.7) and clears it when the band empties.
- `ui/ScreenTextReader.kt`: runs inside `SingleYouTubePage` while the open video is being read, the page is active
  and the video plays: every 600 ms it asks for a frame, runs ML Kit on changed bands one at a time, and publishes the
  stable line in `ScreenTextBridge`.
- The playback ticker passes the read line as the live caption sample when the page has none, so the live subtitle
  path (`updateLiveSubtitle`, translation, word taps) works unchanged.
- `AppViewModel.readScreenText()`; `DualSubUiState.screenText` (video id + phase); `showsNoCaptions()` is false
  while reading; status lines from the phase.
- Follow-up: `SCREEN_TEXT_CHOICE` in `sourceLanguageChoices`; `AppViewModel.readScreenTextOverCaptions()` switches
  the open video to live mode and starts a request with `replacesCaptions`, which makes the ticker use only the read
  line and makes `loadVideo` for that video keep reading (settings changes only reset live translation).
  `leaveScreenText()` (any other pick in the list) stops it and loads the captions again.

## Acceptance criteria

- [x] The line picker keeps centred bottom lines, joins a two-line subtitle, drops corner logos, low-confidence and
  one-letter noise, and keeps only Han lines when a Chinese subtitle has an English line under it (unit tests).
- [x] Script detection picks Korean, Japanese, Chinese, Devanagari or Latin from the title, and the language code
  from the text (unit tests).
- [x] The stabilizer keeps one revision through small OCR differences, starts a new one for a new line and clears on
  an empty band (unit tests).
- [x] The frame script keeps the origin and video id checks and only draws into its own canvas
  (`PlaybackArchitectureTest`-style literal checks in a unit test).
- [ ] The no-captions card shows the new button (Compose test screenshot on CI).
- [x] Owner phone test (2026-12-08, PR #346 build1113, OnePlus Ace 5): Text on the video read Japanese subtitles in
  the phone WebView with correct translations. Furigana and a small gloss line over the subtitle were read in front
  of it; lines under 70 % of the tallest picked line are now left out.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` incl. `ScreenTextTest`, `ScreenTextPresentationTest` | Cloud container |
| Android lint/build | `./gradlew formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest` | Cloud container |
| Managed-device/emulator | `NoCaptionsCardUiTest` with the read button; screenshot | PR CI |
| Physical-device/manual | Owner opens a captionless video with burned-in subtitles on the preview build | Owner's phone |
| Live YouTube | Frame read in the phone WebView is part of the phone test (only checked in desktop Chromium so far) | Owner's phone |
| Performance | OCR runs only on changed bands, never while paused or off screen | Code review; phone test |

## Risks / edge cases

- The canvas read has worked only in desktop Chromium; if the phone WebView returns a black or locked frame, the
  status stays on "Reading…" with no lines. The phone test must check this first.
- Phones without Google Play services can't get the model; the status says so.
- Stylised fonts, karaoke colours and busy backgrounds read badly; timing is only as fine as the 600 ms sampling.
- Text that is part of the picture (titles, signs) in the bottom band may show as a line.

## Release intent

Patch (APK change).

## Results

- Cloud container (2026-12-08): `formatCheck`, `complexityCheck` (0 smells), `testDebugUnitTest`, `lintDebug`,
  `assembleDebug` and `assembleDebugAndroidTest` pass. The merged manifest asks for no new permission; ML Kit text
  recognition is the unbundled Play services version, so the APK carries no model.
- PR #344 merged 2026-12-08 (owner: "merge if you're confident"; no phone test yet).
- Follow-up PR: "Text on the video" in the Original language list (unit tests in `ScreenTextPresentationTest`,
  screenshot `original-language-text-on-the-video`).
- Still open: CI screenshots of the three new Compose tests, and the owner's phone test (the frame read in the phone
  WebView has not been seen yet).

## Off by default (owner, 2026-12-09)

The owner found "Text on the video" in the Original language list not useful enough to show to everyone ("let's turn
off that by default"). It moved behind **Settings → Beta → Text on the video** (pref `beta_read_text_on_video`,
assistant setting `text_on_the_video`), off by default and in both builds. Off, the Original language list leaves out
Text on the video, and the no-captions card and box leave out "Read the text on the video". Turning it off while it
replaces the captions brings the captions back. The remote switch `read_text_on_video` still turns it off for
everyone. Shipped in the combined PR #361.
