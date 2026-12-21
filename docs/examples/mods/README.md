# Example mods

Mods (beta) is a GitHub build feature under Explore (beta). The full contract is in
[the spec](../../specs/2026-12-20-explore-mods-beta.md).

## Try one

1. In DualSub Replay, open Settings → Explore (beta) → Mods and choose **Themes and AI questions**.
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

## Ask an AI to make one

Paste the "What a tier 1 mod can hold" list above into your AI chat and describe the look and questions you want.
Check the colours it picks before you import the mod.
