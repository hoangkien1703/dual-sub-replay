# Remote switches

The app reads [`switches.json`](switches.json) from `main` when it opens, at most once an hour (owner
decision 2026-12-08; once a day before), while Settings → App updates → Tell me about new versions is
on (owner decision 2026-10-30, [spec](../docs/specs/archive/2026-10-30-scale-readiness.md)). It can only choose among behaviour already in
the app, so a fix for a YouTube or Google change reaches phones without a new APK. It never carries
code, scripts, selectors or new addresses; at worst it turns something off. A file the app cannot
read, or one with another `schema`, changes nothing, and a phone forgets the switches 30 days after
it last read them.

Change it through a normal PR. A PR that changes only this folder gets `release:skip` (it does not
change the APK), and phones pick the change up the next time they open the app, an hour or more after their last check.

## Format

```json
{
  "schema": 1,
  "rules": [
    {
      "min_version_code": 1,
      "max_version_code": 60,
      "switches": {
        "google_translate_addresses": ["EXTENSION_BATCH", "BATCH", "WEB_BATCH"],
        "background_translate_pause_seconds": 10,
        "skip_ads": "off",
        "skip_sponsors": "off",
        "page_token_captions": "off",
        "notice": "youtube_changed",
        "notice_key": "2026-11-02"
      }
    }
  ]
}
```

Rules apply in order to apps whose version code is within `min_version_code`..`max_version_code`
(both optional); a later rule's value replaces an earlier one. Every switch is optional.

| Switch | Values | Effect |
| --- | --- | --- |
| `google_translate_addresses` | Names from `GoogleEndpoint` in `translation/GoogleWebTranslator.kt`: `BATCH`, `EXTENSION_BATCH`, `SINGLE`, `WEB_BATCH` | The Google Translate addresses to try, in this order; others are not used. Unknown names are ignored; an empty list keeps the app's own order. |
| `background_translate_pause_seconds` | 3 to 60 | A slower pace for translating minutes 2 to 5 in the background (the app's own is 3 s). Out of range: ignored. |
| `daily_practice` | `"off"` or `"default"` | Hides the five-minute exercise in Explore. |
| `skip_ads`, `skip_sponsors`, `page_token_captions` | `"off"` or `"default"` | `"off"` turns that feature off whatever the user chose; `"default"` gives it back to the user's setting. |
| `auto_caption_word_times` | `"off"` or `"default"` | `"off"`: creator-written captions stop loading the auto-generated track for word times and go back to the letter-count highlight. |
| `voice_practice` | `"off"` or `"default"` | Hides the Shadowing and assistant microphones. Timed turns remain available. |
| `read_text_on_video` | `"off"` or `"default"` | `"off"`: the no-captions card and the Original language list stop offering to read the text on the video, and a reading in progress stops (its captions load again). |
| `holiday_effects` | `"off"` or `"default"` | `"off"`: no holiday effects for anyone (New Year fireworks, Christmas snow, Lunar New Year, the Christmas logo hat), whatever the user chose; `"default"` gives it back to their Holiday effects setting. See [docs/project/holiday-effects.md](../docs/project/holiday-effects.md). |
| `notice` | `youtube_changed`, `google_translate_limited`, `update_recommended` | Shows that notice (its text is in the app's strings, in every interface language). An unknown name shows nothing. |
| `notice_key` | Up to 40 letters, digits, `.`, `_` or `-` | Tells one incident apart from an earlier one with the same notice, so a notice closed before shows again. |
| `messages` | A list of ids from `AppMessage` in `data/Mailbox.kt`: `play_testers` | Puts those built-in messages in the menu's mailbox (their text and links are in the app; new messages go in [signed messages](#messages-signed) instead). A newly listed one shows as unread; one no longer listed leaves every inbox at the next check (versions up to 1.13.2 keep it for 180 days after it arrived). Unknown ids are ignored; `[]` clears the list set by an earlier rule. `play_testers` shows only in the GitHub build. |

A rule with `"notice": ""` clears a notice set by an earlier rule.

## Messages (signed)

The mailbox's own messages are written in [`messages.json`](messages.json) (owner pick 2026-12-08,
[spec](../docs/specs/2026-12-08-gmail-style-inbox.md)). Editing the file through a PR changes nothing on phones:
run **Send messages** (`send-messages.yml`, on `main`) to sign it and put it on the `messages` branch. Phones read
it with the switches, check the signature against the key built into the app, and show only what it signed.
`python3 tools/messages.py check remote-config/messages.json` runs the app's rules on the file.

```json
{
  "schema": 1,
  "messages": [
    {
      "id": "christmas-2026",
      "from": "2026-12-23",
      "until": "2026-12-26",
      "keep_until": "2027-01-31",
      "build": "github",
      "min_version_code": 1,
      "title": { "en": "Merry Christmas", "vi": "Giáng sinh vui vẻ" },
      "body": { "en": "Thank you…", "vi": "Cảm ơn…" },
      "links": [{ "label": { "en": "See what's new" }, "url": "https://github.com/hoangkien1703/dual-sub-replay/releases" }]
    }
  ]
}
```

- `id`: 1-40 lowercase letters, digits or `-`; never reuse one (a deleted message stays deleted by id).
- `title` (≤ 100) and `body` (≤ 1500) need `en`; add `vi`, `es`, `pt-BR`, `id`, `ja`, `ko`, `zh-CN`, `az` for the
  other interface languages (phones fall back to English). Plain text only.
- `links`: up to 3, labels ≤ 30, only https pages of the GitHub repository, the site, the Play app or closed test,
  the testers group, or our official Discord invite (`https://discord.gg/qgcYvwvEw6`, supported in app builds with this allowlist; use `https://hoangkien1703.github.io/dual-sub-replay/discord/` when older installed versions must also read the message).
  Write site links with the `hoangkien1703.github.io` address even after the site has its own domain: it forwards,
  and versions up to v1.13.2 drop a whole message that links to `linamiapp.com`.
- `from` / `until`: first and last day it can **arrive** (both included, the phone's own calendar): a phone that
  opens the app on one of those days gets it. Optional.
- Once it has arrived, a message stays in the inbox for 6 months or until the person deletes it (owner rule
  2026-12-08). `keep_until` (optional) ends it earlier: it leaves every inbox after that day.
- `build`: `github` or `play`; leave it out for both. `min_version_code` / `max_version_code`: optional.
- To take a message back after it arrived, add its id to a top-level `"withdrawn": ["id"]` list (and remove it from
  `messages`), then run Send messages: it leaves inboxes at their next check. Removing it alone only stops new arrivals.
- To correct a message after it arrived, change its text and keep its `id`: phones that have it show the new text, with
  no second alert.

## Explore's videos

[`explore/explore-videos.json`](explore/explore-videos.json) lists the YouTube videos Explore sorts by level and topic in
both builds ([spec](../docs/specs/2026-12-24-explore-video-shelves.md)), so a change here also reaches Google Play users
without a review by Google: only videos fine for age 13 and up. It holds only facts about each video, never
code, captions or addresses. The APK carries a copy, so keep that folder to this one file. Phones read the newest one
from `main` when Explore opens, at most once a day, while Tell me about new versions is on, and show it the next time
Explore opens. An entry the app can't use is skipped; a file without any usable video changes nothing.

```json
{ "id": "abcdefghijk", "language": "ja", "level": "N5-N4", "level_from": "maker", "pace": "slow",
  "seconds": 372, "published": "2026-11", "topic": "life", "title": "Morning at home", "channel": "Example Channel" }
```

To add a video:

1. Watch some of it. It should be made by the channel that shows it, be fine for every age, and have captions in its
   own language.
2. `level`: copy what its makers say (title, playlist or channel): `A1`..`C2`, `N5`..`N1`, `HSK1`..`HSK6`, two
   neighbouring steps such as `A2-B1`, or `beginner`, `intermediate`, `advanced`. Never turn one scale into another.
   `level_from` is `maker`. Nobody gives a level? Leave the video out, or for English measure it (`measured`).
3. `pace`: open Show transcript under the video, copy it to a text file outside the repository, and run
   `python3 tools/explore_videos.py measure ja transcript.txt`. Never commit the transcript.
4. `topic`: `life`, `food_travel`, `science`, `work`, `society`, `culture` or `stories`.
5. `published`: the year and month YouTube shows under the video (`2026-11`), or only the year when that is all you
   have (`2024`). Newest first sorts by it and the app shows the year
   ([spec](../docs/specs/2026-12-27-explore-video-filters.md)).
6. Run `python3 tools/explore_videos.py check`.

To take a video out, delete its entry. A PR that changes only the list can have `release:skip`.
