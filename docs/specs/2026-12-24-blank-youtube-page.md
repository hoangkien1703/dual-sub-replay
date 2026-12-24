# A YouTube page that shows only its video is loaded again

## Status

Implemented

## Context & goals

- Problem / trigger: owner report 2026-12-24 (1.13.0, GitHub build, Android 17). The video plays, but
  YouTube's top bar, title, channel, comments and suggestions are missing. It happens after switching tabs
  and sometimes when a video was just opened. Both load the page anew in the one WebView.
- Proved on the live page (mobile page in a test browser, signed out): YouTube sends an empty shell and fills it
  in on the first drawn frame (`requestAnimationFrame`). The player does not wait for that. With no frame the
  result is the owner's picture: the video at its usual place, everything else empty. It fills in when frames
  come back, or after a reload. A page that knows it is hidden fills in without frames.
- Found in the code: the GitHub build always tells the page it is visible (`WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT`),
  so YouTube cannot take its own way without frames.
- **Not** proved: that missing frames are what happened on the owner's phone, and what stopped them there. YouTube's
  main script not starting gives the same picture.
- Goals: the page around the video comes back by itself; the problem report says what the app saw.
- Non-goals: changing what the page is told about being visible (screen-off playback depends on it).

## User-visible behavior & invariants

- Before / after: an empty page stayed empty until the person reloaded or left it. Now the app loads it once more
  about 5 s after opening, and the video goes on where it was. A healthy page is never touched.
- Report a problem can show `Blank YouTube page: empty page reloaded; frames 0, loaded yes, view shown yes, 5 s
  after opening`, then whether the reload helped. Never which page or video.
- One reload that does not help ends it until a page fills in again, so a change of YouTube's page can never
  make the app reload in circles.
- Only on screen, never behind the full-screen video. Looks stop as soon as the page is filled in (battery).

## Plan

1. `WEB_PAGE_SHELL_SCRIPT` says whether the shell (`ytm-header .ghost-header`, no top bar) is still there, whether
   the page finished loading, and how many frames were drawn since the first look.
2. `BlankPageWatch` decides: 4 s empty after loading, or 60 s while loading, means one reload.
3. `BlankPageRepair` looks once a second after each load. Before the reload it tells WebView anew that the page is
   shown, in case Android and WebView disagree about that.
4. `VideoResumeKeeper.expectReload` keeps the video's time, also when the address names a start time.

## Acceptance criteria

- [ ] A page that gets no frame is loaded once more and fills in.
- [ ] A page that stays empty is not loaded a third time.
- [ ] A healthy or slowly loading page is left alone.
- [ ] The video goes on where it was.
- [ ] On the owner's phone: switching tabs and opening videos no longer leaves an empty page.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `BlankPageWatchTest`, `VideoResumeTest` | CI |
| CI / device tests | `BlankPageRepairTest` (offline page without frames); `PageCpuUseTest` stays in budget | CI emulator |
| Manual / live YouTube | Switch between tabs and open videos; if a page is empty it comes back by itself | Owner's phone |

## Release intent

`release:patch` (reaches the APK, no label): a bug fix. The Play build shares this code.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: the page check told a healthy page, one without frames and a reloaded one apart on the live site
  (test browser, 2026-12-24). CI: see the PR. Owner's phone: not run yet.
- Follow-up 2026-12-24: the first version waited 20 s while loading. On the live page at 400 kbit/s with a slowed
  processor, a healthy page filled in by itself after 25.5 s; reloaded at 22 s it needed 46.3 s. So 60 s now. A page
  without frames still finishes loading, so it is still reloaded 4 s after that.
