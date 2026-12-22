# Example mods

Mods (beta) is a GitHub build feature under Explore (beta). The full contract is in
[the spec](../../specs/2026-12-20-explore-mods-beta.md).

`ocean-high-contrast` and `line-flash-quiz` are also ready to download from the
[mods guide](https://hoangkien1703.github.io/dual-sub-replay/mods/). After changing one of them, run
`python3 tools/build_example_mods.py` to pack it again.

## Try one

1. In DualSub Replay, open Settings → Explore (beta) → Mods and choose **Themes and AI questions** (or **Widgets**
   for `line-flash-quiz`).
2. Zip the files of one folder here so that `manifest.json` sits at the top of the zip (a zip with one folder
   that holds the files also works):

   ```sh
   cd ocean-high-contrast && zip -r ../ocean-high-contrast.dsrmod . && cd ..
   ```

3. Tap **Open Mods → Import mod** and pick the `.dsrmod` (or `.zip`) file.

## What a tier 1 mod can hold

- `manifest.json` (required): `schemaVersion` 1, `id`, `name`, `version`, optional `author` and `description`,
  `capabilities` (`theme`, `actions`) and `permissions`.
- `theme.json`: `palette.surface`, `palette.onSurface` and `palette.accent` as `#RRGGBB`, and `subtitles.boxOpacity`
  from 0.25 to 1. Text that would be hard to read is switched to black or white. Size keys are ignored, because the
  app's own Text size setting decides sizes.
- `actions.json`: up to 8 questions for the AI line card, each with an `id`, a `label` (40 characters at most) and a
  `promptTemplate` (1,000 characters at most). Templates can use `{{currentLine}}`, `{{translation}}`,
  `{{videoTitle}}`, `{{spokenLanguage}}` and `{{targetLanguage}}`.

Only `.json`, `.html`, `.css`, `.js`, `.svg`, `.png`, `.webp`, `.txt` and `.woff2` files are allowed, up to 50 files
and 5 MB in all. Anything else makes the import fail with a message, and nothing is changed.

## What a tier 2 widget mod can hold

- `"widget"` in `capabilities`, and a page at `widgetEntry` (default `widget/index.html`). Every widget file lives in
  `widget/`.
- `permissions`, only the ones the widget uses: `read_subtitles` (the line on screen and the lines around it),
  `control_playback` (seek, play and pause) and `ask_ai` (one short question at a time to the learner's own AI
  service, at most one every 10 seconds; keys never reach the widget).
- The widget runs in its own WebView with no network at all: it can load only its own files, and
  `fetch`, outside scripts, frames and links to other sites are blocked.
- It talks to the app with `window.dsrModBridge.postMessage(JSON.stringify({requestId, method, params}))` and gets
  `{requestId, ok, data}` or `{requestId, ok: false, error}` back in `window.dsrModBridge.onmessage`. Methods:
  `getContext`, `getCurrentLine`, `getTranscript` (`limit` 1 to 200), `seekTo` (`positionMs`), `setPlaying`
  (`playing`) and `askAi` (`prompt`, 1,500 characters at most). See `line-flash-quiz/widget/app.js`.

Open a widget from the AI panel's "Line on screen" card while a YouTube video plays, or with **Open** on the Mods
page (there it has no video, so its line and playback answers are empty).

## What a tier 3 page-script mod can hold

Page-script mods need **Page scripts** in Settings → Explore (beta) → Mods. They run only in the separate mod
browser, which has its own sign-ins, and only on the sites the learner ticks after adding the mod.

- `hosts` in `manifest.json`: 1 to 10 exact hosts such as `"example.com"` (no `*`, no port). YouTube, Google, sign-in
  hosts (`accounts.`, `login.`, `auth.` and the like), payment services, anything with `bank` in its name and local
  network names are refused, and so is the whole mod.
- `"site_adapter"` in `capabilities` with a `site-adapter.json` (data only, no code): `captionSelector` (a CSS selector
  whose text becomes the caption line), `subtitleUrlPatterns` (up to 10 address patterns where `*` means anything,
  such as `"*/captions/*.vtt"`; matching `.vtt`, `.srt` or `.ttml` files are read and follow the video), `customCss`
  (layout and colour only: no `url(`, `@import`, `@font-face`, backslashes or comments) and optional `hosts` (some of
  the manifest's). `videoSelector` and `articleSelector` need a newer app.
- `"userscript"` in `capabilities` with a script at `userscript` (default `script/main.js`, at most 512 KB). It runs
  after the page loads, inside the page, on the allowed sites only. It gets `window.dsrMod` with two calls and
  nothing back: `postCaption(text)` and `postSubtitles(vttOrSrtText)`. No settings, keys, AI or other sites.

Two test mods for `example.com` show the caption bar working: `heading-captions` (an adapter) and
`page-script-captions` (a script). Zip each folder's contents, add it, tick example.com, then **Open example.com**.

## Ask an AI to make one

Give your AI agent [MODS.md](../../../MODS.md), which lists every file, field and limit the app checks, and describe
the mod you want. Check the colours it picks before you import the mod.
