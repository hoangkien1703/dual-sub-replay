# GIFs in YouTube comments

## Status

Implemented; physical-device and live-YouTube checks pending. The owner asked "can we support
GIFs?" on 2026-12-08 with a screenshot of a comment showing "GIFs are not supported on this device"
in the app's YouTube page.

## Context / problem

YouTube rolled out GIF comments in autumn 2026, but only its own Android and iOS apps draw them.
m.youtube.com, which the app shows, writes "GIFs are not supported on this device" in their place
(Brave on Android shows the same). The comment replies the mobile site receives still carry the GIF
as an animated picture on YouTube's image server, in
`frameworkUpdates.entityBatchUpdate.mutations[].payload.commentSurfaceEntityPayload.imageAttachmentViewModel.commentImageAttachmentViewModel`
(`image.sources[]` with `url`/`width`/`height`, plus the `unavailableText` the site shows). Another
open-source YouTube client reads the same field to show them (OpenTubeX PR 2105).

## Goals

- A GIF comment shows its GIF in the app's YouTube comment sheet, in place of YouTube's
  "not supported" text, in every interface language.

## Non-goals

- Posting GIFs. YouTube rejects GIFs sent from its website (`HTTP 400 INVALID_ARGUMENT`, reported by
  the desktop_gifs extension, issue 93), and the mobile site has no GIF picker.
- A setting. The GIF only replaces text that says it cannot be shown.

## User-visible behavior

- Before: "GIFs are not supported on this device" under the comment.
- After: the GIF plays under the comment (at most 240 px wide and tall, rounded corners). If the
  picture fails to load, YouTube's text comes back.

## Technical constraints / invariants

- Page scripts re-verify the origin (`https:` + `*.youtube.com`) and never change a request or a
  reply ([player area](../project/areas/player.md)); the script only reads a clone of
  `/youtubei/v1/next` replies, as `WEB_CAPTION_CAPTURE_SCRIPT` does for caption replies.
- Pictures come only from YouTube's image hosts (`*.ytimg.com`, `*.ggpht.com`,
  `*.googleusercontent.com`) over https. Nothing leaves the page.
- CPU: a reply without `commentImageAttachmentViewModel` is not parsed. The page watches added
  elements only after it has read a GIF, and looks through the page text only when an added
  element carries a GIF's `unavailableText`.

## Proposed approach / plan

1. `ui/CommentGifScripts.kt` `WEB_COMMENT_GIFS_SCRIPT`: wrap `fetch`/XHR like the caption capture,
   read the comment and surface mutations, link them through `commentViewModel`'s
   `commentKey`/`commentSurfaceKey` (author `displayName` + first 30 characters of the text).
2. Find text nodes equal to a GIF's `unavailableText`, climb to the smallest box holding the same
   author and text (never past another GIF message), hide the text and add an `<img>` after it.
   A GIF already on screen is not added twice; a redrawn sheet gets them again.
3. `SingleYouTubePage` adds the script at document start and again when a YouTube page finishes.

## Acceptance criteria

- [x] On an offline copy of the comment sheet, each GIF replaces the text of its own comment
  (also a reply, and with mutations in another order than the comments); a comment without a GIF
  is unchanged; the sheet drawn again shows the GIFs again (`CommentGifsWebViewTest`).
- [x] Non-https and non-YouTube picture addresses are skipped (same test).
- [x] The script only reads `/youtubei/v1/next` reply clones and runs only on YouTube
  (`CommentGifScriptsTest`).
- [ ] On the owner's phone, a video whose comments show "GIFs are not supported on this device"
  shows the GIFs instead.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `CommentGifScriptsTest` | cloud + PR CI |
| Script logic | Playwright Chromium on an offline routed copy of m.youtube.com: GIFs placed in the right comments, redraw works, failed picture restores the text | cloud, 2026-12-08 |
| Managed-device/emulator | `CommentGifsWebViewTest` | PR CI |
| Physical-device/manual | Preview APK, open comments on a video with GIF comments | owner's phone |
| Live YouTube | Not checked: the cloud session cannot load YouTube's comment replies. The field names come from OpenTubeX's parser, not from a reply we saw | owner's phone |

## Risks / edge cases

- If m.youtube.com's replies lack the attachment (unlike the web client's), nothing changes and
  YouTube's text stays. The owner's phone test settles this.
- If YouTube renames the fields, the script finds nothing and YouTube's text stays.
- Large GIFs use mobile data only when the comment sheet is open.
