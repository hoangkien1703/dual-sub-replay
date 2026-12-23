# Fix the place, line loop, Repeat each line and tap bar in Explore's videos

## Status

In progress. The owner asked on 2026-12-23 for bugs to be found and fixed; this pull request still needs the owner's own OK to merge.

## Context & goals

- Problem / trigger: a read through Explore's new code (local videos and the web browser tab, GitHub build only) found these bugs. Built on top of PR 540, which fixes what `@jhonecard` reported in [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81#discussioncomment-20634046) for local videos.
  1. Android destroys the `VideoView`'s surface, and with it the player, when another app is in front. On the way back the video started again from where it was first opened, playing even if it was paused, and the saved place could become 0.
  2. `VideoView.seekTo` goes to the last key frame before the time asked for, often seconds early. A tapped line started in an earlier line, and **Loop line** could slide back to the line before.
  3. `StudyPlaybackDriver` learns that its own seek landed from a new session id. Explore always gave the same one, so **Repeat each line** played each line again once at most, whatever number was picked, on local videos and web pages.
  4. Setting a speed on a paused `MediaPlayer` starts it. Changing the speed of a paused video played it, and after another app the speed was 1x again while the button still showed the old one.
  5. On a web page's video the tap bar used the YouTube player's languages and lines, and neither the tap bar nor a word's card paused the web video.
  6. **Shadowing** played on under an open word card or tap bar.
  7. Subtitle file names with three-letter codes such as `.ara` or `.heb` were not recognized as a language.
  8. Smaller: the "can't play" message stayed after the video opened again, and a recent video removed less than 5 seconds before leaving Explore came back.

  Two more were found by checking saved words and subtitle files. They are shared code, so both builds have them:

  9. **Restore** chose between a saved word and its copy in the backup by the longer interval or the later due time. A word forgotten after the backup was made has a short interval, so the older, longer schedule won and the learner's newer review was lost.
  10. Many `.srt` files carry position codes such as `{\an8}`. They were shown, tapped and translated as words.

  One more, in the GitHub build only:

  11. With an Explore website tab open, a YouTube video shared to the app, offered by the assistant or behind a saved word opened as a page in that website tab: no player controls or subtitle panel for it, while its subtitles loaded unseen.

  Two more come from ads. An ad plays on the page's own video element, so the page reports the ad's time and length:

  12. The sleep timer's **End of video** took the end of an ad for the end of the video and paused it early. Both builds.
  13. AI subtitles started during an ad used the ad's length as the video's: they stopped after the first 5 minutes and were saved as complete. A pasted transcript without times was squeezed into the ad's length. AI subtitles are in the GitHub build only.

  One is in translation, in both builds:

  14. When the connection was lost while Google Translate's reply was still arriving, the app did not count that as "Google can't be reached". It skipped the next address and the retries, and during the check whether Google is back, the subtitles gave way to an error message.

  The last one is in **Skip sponsors**, in the GitHub build only:

  15. When SponsorBlock could not be reached as a video opened, it was not asked again, so that video's sponsor parts all played. While it was slow to answer (up to 10 seconds), the app did not tap YouTube's Skip button on an ad.
- Goals: fix these with the code YouTube playback already uses, with tests.
- Non-goals: new features, `.mp3` files, any other change to YouTube playback, a new backup format.

## User-visible behavior & invariants

- Coming back from another app, a local video is where it was, at the same speed, and plays only if it was playing.
- A tapped line, the arrows, the seek bar and **Loop line** go to the exact time. The loop follows a line the learner taps, as on YouTube.
- **Repeat each line** repeats every line the number of times picked, on local videos and on web pages.
- On web pages the tap bar uses the page's own languages and lines and pauses the page's video, then plays it on if it was playing. A word's card pauses it; the video stays paused after the card, as with a local video.
- No play mode moves the video while a word card or the tap bar is open (nor, for a local video, the AI panel).
- Subtitle names: `movie.ara.srt` is Arabic, but `Big Ben.srt` is not Bengali: the added codes count only after a dot or an underscore.
- **Restore** keeps whichever copy of a word was reviewed last. The interval and due time decide only when that is equal. Nothing else about a restore changes, and older backup files still work.
- Style codes in braces that start with a backslash are not shown; other text in braces, such as `{laughs}`, stays.
- A video from outside the menu opens in its own tab when a website tab is open. With all 10 tabs in use it opens in the last video tab, or in the open tab when all are websites.
- The sleep timer's **End of video** ignores ads: it pauses at the video's own end, or when the next video starts, even with an ad.
- While an ad plays the video's length counts as unknown. AI subtitles then go on until the video has no more parts, as they already did for an unknown length.
- A connection lost during Google Translate's reply is handled like one that could not be opened: the next address, the retries, then the device's translation. It never replaces subtitles that already show.
- SponsorBlock is asked again 5 seconds, 30 seconds and 2 minutes after a failure, then no more for that video. The ad check never waits for it.
- Invariants: 1 to 8, 11 and 15 are in the GitHub build only; the others reach both builds, except the AI subtitles in 13. No new permission or library, no new text, no new automatic AI calls.

## Plan

1. `LocalVideoView` with a pure `LocalPlaybackPlace` keeps place, speed and play state and seeks with `SEEK_CLOSEST`.
2. A pure `SeekSpotter` gives `StudyPlaybackDriver` a new session when the time jumps. The loop button uses the driver's own loop.
3. `StudyTransport` lets the tap bar and play modes steer a local video or a web page's video.
4. Language codes, the message and the removal.
5. `reviewedLater` compares the time of the last review (or the due time minus the interval for words from before that was stored). `SUBTITLE_STYLE_CODE` is removed by both subtitle readers.
6. `BrowserTabs.readyForVideoPage` picks the tab for `BrowserTabController.navigateToUrl`.
7. `reachedEnd` returns false during an ad. `WebVideoPlayback.videoLengthMs` is null during an ad and replaces `durationMs` where the length is saved.
8. `GoogleWebTranslator.readReply` turns an `IOException` into the same `GoogleTranslateException` as a failed connection.
9. `SponsorParts` loads the open video's parts beside the ad loop and asks again after a failure.

## Acceptance criteria

- [ ] `ExplorePlayerBugsTest`, `LocalVideosTest`, `WebBrowserSessionTest`, `BackupSharingTest`, `MyTranscriptsTest`, `BrowserTabsTest`, `SleepTimerTest`, `WebVideoPlaybackTest`, `GoogleWebTranslatorTest` and `SponsorSegmentsTest` pass; the repeat and loop tests fail with a constant session, and the restore, style code and tab tests fail with the old code.
- [ ] CI is green, and the UI screenshots look right.
- [ ] On a phone: the scenarios under Validation.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` | CI |
| Formatting & complexity | `./gradlew formatCheck complexityCheck` | CI |
| Device tests | `ExploreUiTest` | CI |
| Restore | Save a word, mark it Easy, make a backup, then review it as Again and restore the backup: it stays due soon | Owner's phone |
| Place | Play a local video, set 1.5x, open another app for a minute, come back: same place, same speed | Owner's phone |
| Seeks and loop | Tap lines and use **Loop line**: each starts at its first word | Owner's phone |
| Repeat | Study → **Repeat each line** ×3: each line plays the same number of times | Owner's phone |
| Shared video | Open a website from Explore, then share a YouTube video to the app: it opens in a new tab with subtitles, and the website tab is still in the menu | Owner's phone |
| Sleep timer | Set **End of video** on a video that shows ads: it plays on after the ad and pauses at its own end | Owner's phone |
| Web video | Tap a word under a web page's video: it pauses, and the meaning is in the page's languages | Owner's phone |

## Release intent

Reaches the shipped GitHub APK; no release label.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): the new pure tests were run outside Gradle against the same code and passed; with a constant session the repeat and loop tests failed, and with the old restore, subtitle and tab code their four new tests failed. The Google Translate and SponsorBlock tests run only in CI. See the pull request for CI. Not tried on a phone.
