# Full transcript when YouTube's captions come back empty

## Status

Implemented; a phone check is still open.

## Context & goals

- Problem / trigger: a report by mail (v1.13.5, Android 12, video `8cl_QtWEeb4`): the page lists two Japanese
  tracks, yet no captions ever load. The details say captions downloaded 0, step `panel-missing`, page token `empty`.
- Reproduced on 2026-12-29 in a desktop browser with a phone's user agent, by emptying every
  `/api/timedtext` answer: the same details appear, and YouTube's own player shows no captions either.
  With normal answers the same scripts load the video in about 2 seconds.
- The last resort, YouTube's transcript panel, no longer works on YouTube's rebuilt mobile page: the
  page has no transcript button there. So one refused caption address leaves the learner with nothing.
- Goals: a way to the full transcript that needs no caption address and no token, and details in
  reports sent by mail.
- Non-goals: finding why YouTube refuses one phone (network, account, old WebView: not known); the
  Google Play build, which never calls YouTube's private endpoints
  ([spec](2026-12-17-play-page-captions-only.md)).

## User-visible behavior & invariants

- Before: "No full captions" after about 25 seconds. After: the whole transcript appears, with line
  timing only (YouTube's panel has no word times).
- No new setting or text. Videos whose captions load normally never send the request.
- The page sends the request, once per attempt, with its own context; nothing leaves the page except
  the lines and a short state code. Another track's lines are never taken.
- Report a problem holds fixed words and counts only: never a video, title, address or caption.

## Plan

1. `PageTranscriptRequestScript.kt` (GitHub flavor; the Play stub never asks): `POST /youtubei/v1/get_panel`
   for `PAmodern_transcript_view`, naming the track by the id the page lists for it (`vssId`: `.ja`
   creator-written, `a.ja` auto-generated). The reply doesn't say which track it holds, and an unknown
   id gets the video's default, so a listed track without an id is not asked for. A page that lists no
   track at all asks for the default, and the app finds the language in the lines.
2. The page job asks before it presses anything for the panel, and waits at most 8 seconds.
3. The page counts how YouTube answered caption requests; the problem's details and the mailed
   report (`captionProblemCode`) carry the failing step and those counts.
4. `tools/check_play_bundle.py` refuses a Play bundle that holds the request.

## Acceptance criteria

- [x] With every caption answer empty, the page delivers the wanted track's whole transcript.
- [x] Another language's lines, or the auto-generated ones for the creator's (and back), are never used.
- [x] A line without a time is left out, never placed at 0:00.
- [x] A report never holds a piece of YouTube's answer: every state is one of a fixed list of words.
- [x] A mailed report names the failing step and how caption requests were answered.
- [x] The Play build has none of the request.
- [ ] A normal video still loads its captions on a real phone.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Tool tests | `python3 -m unittest tools.tests.test_check_play_bundle` passes | Local |
| Unit tests | `PageTranscriptScriptsTest`, `ProblemLogTest` pass | CI |
| Device test | `PageTranscriptWebViewTest.thePageAsksForTheTranscriptWhenEveryCaptionAnswerIsEmpty` passes, fails without the fix | CI emulator |
| Live YouTube | Scripts run on the reported video with caption answers emptied: full transcript | Cloud browser |
| Manual | A normal video, and the reported one, load full captions | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label): a caption fix.

## Results (fill after implementation)

- Implementation & deviations: the first version asked by interface language. A review found that this
  can't tell a creator-written track from an auto-generated one; live, it gave the reported video's
  auto-generated lines as the creator's, and sometimes another language's. The track's id replaced it.
- Validation: see the pull request.
