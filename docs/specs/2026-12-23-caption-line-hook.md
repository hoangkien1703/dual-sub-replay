# Caption line hook

Status: neutral hook only. Nothing changes in the GitHub build or in the Play build made from this repository.

`CaptionLineStep` lets a build adjust a track's caption lines after they are fetched and before `SubtitleMerger`
turns them into subtitles.

- `captionLineStep(context)` is in `src/github` and `src/play`. Both return null, so captions load exactly as before.
- `prepare` runs off the main thread while captions load. It gets the language, whether the track is automatic,
  the lines and the playback position, and returns the lines to use.
- `finish`, if given, starts once the captions are on screen. The next caption load cancels it. It can ask for the
  open video's captions to be loaded again.
- "Fix sentence breaks with AI" goes first: the step is skipped for a track the AI is punctuating.
