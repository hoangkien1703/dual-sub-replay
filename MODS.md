# Making mods for DualSub Replay

This page is for people and for AI agents who want to build a mod for DualSub Replay. It lists every file, field and
limit the app checks, so a mod written from it imports on the first try.

Only want to use mods? See [How to use mods](https://hoangkien1703.github.io/dual-sub-replay/mods/), with two ready-made
mods to download.

To ask an agent for a mod, give it this page and say what you want, for example:

> Read https://github.com/hoangkien1703/dual-sub-replay/blob/main/MODS.md and make me a tier 1 mod with a warm sepia
> theme and an AI question that explains the line's slang. Give me the files and the zip command.

Mods (beta) is in the **GitHub build only** (from the [releases page](https://github.com/hoangkien1703/dual-sub-replay/releases)).
The Google Play build has no mods. The design and the reasons behind each rule are in
[the spec](docs/specs/2026-12-20-explore-mods-beta.md). Four working mods are in [docs/examples/mods](docs/examples/mods).

## The three tiers

In the app, Settings → Explore (beta) → **Mods** sets what mods may do. Each choice includes the ones above it.

| Setting | A mod can use | Runs code? |
| --- | --- | --- |
| Off (default) | nothing | no |
| Themes and AI questions | `theme`, `actions` | no, JSON only |
| Widgets | also `widget` | yes, in a sandboxed panel with no network |
| Page scripts | also `site_adapter`, `userscript` | yes, on sites the learner allows, in a separate browser |

A mod needs the tier of its highest capability. If the setting is lower, the import is refused with a message that
names the tier it needs, and a mod added earlier stops running until the setting goes back up.

## Package

A mod is a zip file, named `.dsrmod` or `.zip`, with `manifest.json` at the top (a zip that holds one folder with the
files inside also works).

```sh
cd my-mod && zip -r ../my-mod.dsrmod . && cd ..
```

Import it with Settings → Explore (beta) → Mods → **Open Mods** → **Import mod**. A mod with the same `id` as one already
added replaces it. A refused import changes nothing.

Rules for the zip:

- Allowed file types: `.json`, `.html`, `.css`, `.js`, `.svg`, `.png`, `.webp`, `.txt`, `.woff2`. Anything else
  refuses the mod.
- At most 50 files, 2 MB per file and 5 MB in all (measured after unzipping).
- Paths are plain and relative: at most 200 characters, no leading `/`, no `\`, no `:`, no `.` or `..` parts and no
  hidden files or folders (names starting with `.`). `__MACOSX/`, `.DS_Store`, `Thumbs.db` and `desktop.ini` are
  skipped for you.
- Files inside `widget/` and `script/` use only letters, digits, `.`, `_` and `-` in each name.

## manifest.json

```json
{
  "schemaVersion": 1,
  "id": "yourname.sepia_reading",
  "name": "Sepia reading",
  "version": "1.0.0",
  "author": "Your name",
  "description": "A warm page and an AI question about slang.",
  "capabilities": ["theme", "actions"],
  "permissions": []
}
```

| Field | Rule |
| --- | --- |
| `schemaVersion` | Required. The number `1`. A higher number says the mod needs a newer app. |
| `id` | Required. 3 to 64 characters: lower-case letters, digits, `.`, `_`, `-`, starting with a letter or digit. Use `yourname.modname`. |
| `name` | Required. 1 to 60 characters. |
| `version` | Required. 1 to 24 characters, such as `1.0.0`. |
| `author` | Optional. Up to 60 characters. |
| `description` | Optional. Up to 300 characters. |
| `capabilities` | Required. A non-empty list from `theme`, `actions`, `widget`, `site_adapter`, `userscript`. An unknown one says the mod needs a newer app. |
| `permissions` | Optional list, only for widgets: `read_subtitles`, `control_playback`, `ask_ai`. An unknown one refuses the mod. |
| `widgetEntry` | Widgets only. An `.html` file inside `widget/`. Default `widget/index.html`. |
| `hosts` | Page-script mods only, and required for them. See [Tier 3](#tier-3-page-scripts). Any other mod with `hosts` is refused. |
| `userscript` | `userscript` mods only. A `.js` file inside `script/`. Default `script/main.js`. |
| `minAppVersion` | Optional whole number, compared with the app's build number. Leave it out unless a mod truly needs a later build. |

One mod can mix capabilities, such as a theme plus a widget.

## Tier 1: themes and AI questions

### theme.json (`theme`)

```json
{
  "palette": { "surface": "#0B1B2B", "onSurface": "#F1F5F9", "accent": "#38BDF8" },
  "subtitles": { "boxOpacity": 0.85 }
}
```

- `palette` needs all three colours, each `#RRGGBB` (`#AARRGGBB` is read, but the alpha is ignored).
- `subtitles.boxOpacity` is a number. It is clamped to 0.25 through 1.
- The file needs `palette`, `boxOpacity` or both.
- Text that reads badly on `surface` (contrast below 4.5:1) is switched to black or white. An `accent` below 3:1 on
  `surface` becomes the text colour. Pick colours that pass, so the mod looks the way you meant.
- Sizes and other keys are ignored: the learner's own Text size setting decides sizes.
- Only one theme mod is on at a time. Turning one on turns the others off.

### actions.json (`actions`)

```json
{
  "actions": [
    {
      "id": "slang",
      "label": "Explain the slang",
      "promptTemplate": "Explain any slang in this {{spokenLanguage}} line for a learner who speaks {{targetLanguage}}.\nLine: {{currentLine}}\nTranslation: {{translation}}"
    }
  ]
}
```

- 1 to 8 questions. Each `id` is unique, 1 to 40 characters of lower-case letters, digits, `.`, `_`, `-`, starting
  with a letter or digit.
- `label` is 1 to 40 characters. It shows as a chip on the AI panel's line card.
- `promptTemplate` is 1 to 1,000 characters. It can use `{{currentLine}}`, `{{translation}}`, `{{videoTitle}}`,
  `{{spokenLanguage}}` and `{{targetLanguage}}`. Other `{{...}}` text is left as it is.
- The questions go to the learner's own AI service. Mods never see API keys.
- All mods together show at most 12 chips, so keep yours to the few that matter.

## Tier 2: widgets

A widget is a small web page in its own panel next to the video. The learner opens it from the AI panel's
"Line on screen" card, or with **Open** on the Mods page (where there is no video, so line and playback answers are
empty).

Put every widget file in `widget/`, add `"widget"` to `capabilities`, and list only the permissions it uses.

The page runs under this content security policy, so build for it:

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self';
connect-src 'none'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'
```

- Put all JavaScript in `.js` files loaded with `<script src="app.js">`. Inline `<script>` blocks and `onclick="..."`
  attributes are blocked.
- No network: `fetch`, `XMLHttpRequest`, outside scripts, fonts, images, frames, form posts and links to other sites are
  blocked. Bundle everything the widget needs.
- Inline `style` attributes and `data:` images are fine.

### The bridge

Send a request:

```js
window.dsrModBridge.postMessage(JSON.stringify({ requestId: "req-1", method: "getCurrentLine", params: {} }));
```

Get the answer in `window.dsrModBridge.onmessage`, where `event.data` is a JSON string: `{ "requestId", "ok": true,
"data" }` or `{ "requestId", "ok": false, "error" }`. See `docs/examples/mods/line-flash-quiz/widget/app.js` for a
small promise wrapper.

- `requestId`: 1 to 64 characters of letters, digits, `.`, `_`, `:`, `-`. A request without a valid one gets no answer.
- Each message is at most 4,000 characters. More than 20 requests in a second get `RATE_LIMITED`.

| Method | Permission | `params` | `data` |
| --- | --- | --- | --- |
| `getContext` | none | none | `{ videoTitle, positionMs, durationMs (or null), spokenLanguage, targetLanguage, mod: { id, name } }` |
| `getCurrentLine` | `read_subtitles` | none | a cue, or `null` |
| `getTranscript` | `read_subtitles` | `{ limit }` 1 to 200 (default 200) | a list of cues around the line playing now, in order |
| `seekTo` | `control_playback` | `{ positionMs }` | `{ positionMs }`, clamped to the video |
| `setPlaying` | `control_playback` | `{ playing: true or false }` | `{ playing }` |
| `askAi` | `ask_ai` | `{ prompt }` 1 to 1,500 characters | `{ text }` |

A cue is `{ text, translation (or null), startMs, endMs }`. Language codes are the app's own codes.

`askAi` runs one question at a time (`BUSY` otherwise) and at most one every 10 seconds (`RATE_LIMITED`).

Errors: `BAD_REQUEST`, `PERMISSION_DENIED` (the permission is not in the manifest), `UNKNOWN_METHOD`, `RATE_LIMITED`,
`BUSY` and `AI_FAILED`.

## Tier 3: page scripts

Page-script mods change other websites so their text or subtitles show in DualSub Replay's caption bar. They run only
in the **mod browser**, a separate browser with its own cookies and sign-ins, never in the app's YouTube or web
browser screens.

- `hosts` in the manifest: 1 to 10 exact host names, lower case, no repeats, such as `"example.com"` or
  `"www.example.com"`. No `*`, port, path or IP address.
- These are refused, along with the whole mod: YouTube and every Google host, sign-in hosts (any label such as
  `accounts`, `account`, `login`, `signin`, `auth`, `oauth`, `sso`, `id`, `identity`, `passport`, `secure`), payment
  and sign-in providers (PayPal, Stripe, Apple, Microsoft, Facebook, GitHub and others), anything with `bank` in a
  label, and local network names (`.local`, `.internal` and the like).
- After adding the mod, the learner ticks each site it may run on. Nothing is ticked at first. An update that adds a
  site asks again.
- Scripts run only on `https://` pages of ticked sites. The mod browser will not open other sites.

### site-adapter.json (`site_adapter`)

Data only. The app's own script reads it.

```json
{
  "captionSelector": "h1",
  "subtitleUrlPatterns": ["*/captions/*.vtt"],
  "customCss": "body { background: #0f2433 !important; color: #e6f2fa !important; }"
}
```

| Key | Rule |
| --- | --- |
| `captionSelector` | A CSS selector, up to 200 characters, with no `{ } < > ; @ \`. Its text becomes the caption line. |
| `subtitleUrlPatterns` | Up to 10 address patterns, each up to 120 characters of `A-Z a-z 0-9 . _ ~ / * ? = & % : -`, with at least 3 characters that are not `*`. `*` matches anything; matching ignores case. Matching `.vtt`, `.srt` or `.ttml` files the page loads are read and follow the page's video. |
| `customCss` | Layout and colour only, up to 8,000 characters. No `url(`, `image-set(`, `@import`, `@font-face`, `@namespace`, `expression(`, `javascript:`, `behavior`, `-moz-binding`, `src(`, comments, `\` or `<`. |
| `hosts` | Optional. Some of the manifest's hosts, when the adapter is for only part of them. |

The file needs at least one of the first three keys. Any other key refuses the mod, except `videoSelector` and
`articleSelector`, which say the mod needs a newer app.

### The page script (`userscript`)

- A `.js` file inside `script/`, at most 512 KB.
- It runs once the page's content has loaded, inside `try`, so an error stops only your script.
- It gets `window.dsrMod` with two calls, and nothing comes back:
  - `postCaption(text)`: shows one line. Spaces are squeezed, it is cut at 500 characters, and the same line twice in
    a row is skipped.
  - `postSubtitles(text)`: hands over a whole WebVTT or SRT file (10 characters to 512 KB). The caption bar then
    follows the page's first `<video>` and ignores `postCaption`.
- It cannot reach app settings, keys, the AI service or other sites. More than 20 messages a second are dropped.

```js
// script/main.js: one paragraph to the caption bar every three seconds.
var lines = Array.prototype.map.call(document.querySelectorAll("h1, p"), function (el) {
  return el.textContent.replace(/\s+/g, " ").trim();
}).filter(Boolean);
var next = 0;
setInterval(function () {
  if (lines.length) window.dsrMod.postCaption(lines[next++ % lines.length]);
}, 3000);
```

To try it: add the mod, tick the site under **Sites**, then tap **Open** with the site's name.

## Rules for agents

- Build only what this page lists. Do not try to get around a limit or the blocked-site list; the app refuses the mod.
- Never put API keys, passwords, tracking or analytics in a mod, and never send the learner's data anywhere.
- A page script runs on sites where the learner may be signed in. Keep it to reading the page and calling
  `window.dsrMod`. Do not submit forms, click buttons or change anything on the site.
- Before you hand over a mod, check it against this list:
  1. `manifest.json` is at the top of the zip and parses as JSON.
  2. Every capability has its file: `theme.json`, `actions.json`, the `widgetEntry` page, `site-adapter.json` or the
     `userscript` file.
  3. Every value is inside the limits above, and every file type is allowed.
  4. Widget JavaScript lives in `.js` files, with no inline scripts or handlers.
  5. You told the learner which Mods setting the mod needs and, for page scripts, which sites to tick.

## When an import is refused

| Message | Look at |
| --- | --- |
| This file isn't a mod | No `manifest.json` at the top of the zip (or in its one folder), or the file is not a zip. |
| manifest.json is missing or broken | Invalid JSON, a missing or too long field, a bad `id`, `hosts` on a non-page-script mod. |
| Needs a newer version of DualSub Replay | `schemaVersion` above 1, an unknown capability, `minAppVersion` too high, or an adapter key this build can't read. |
| Asks for something DualSub Replay doesn't allow | An unknown permission. |
| Too big | More than 50 files, a file over 2 MB, or over 5 MB in all. |
| A kind of file that isn't allowed | A file type outside the list. |
| A file name that isn't allowed | A hidden file, `..`, `\`, `:` or a leading `/` in a path. |
| theme.json has no colors the app can use | Missing file, a bad colour, a palette without all three colours, or nothing usable. |
| AI questions are broken | Missing file, 0 or more than 8 questions, a repeated `id`, or a field out of bounds. |
| Widget page is missing | `widgetEntry` is not an `.html` file inside `widget/`, or the file is not there. |
| site-adapter.json is missing or has a value the app can't use | See the site-adapter table. |
| Page script is missing or bigger than 512 KB | The `userscript` path or size. |
| A site that mods can never change | A blocked host in `hosts`. |
| This mod needs "…" | Raise the Mods setting to the tier it names. |
