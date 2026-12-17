# New README demo video

## Status

Implemented

## Context & goals

The README's "See it in action" GIF and video still showed the old theme, and the subtitle lines on screen had filler
words ("uh", "um") and a weak Japanese translation. The owner asked for a new video and sent two screen recordings
made in the Deep Ocean theme, saying to edit and use them.

## User-visible behavior & invariants

- The README shows a 19.6 second looping GIF (400 px wide) that links to the full 38 second video.
- The video shows, in order: an opening card, English and Chinese lines following a travel video, a tap on a line to
  replay it, a tap on a word for its card, how a Chinese character is written, saving an English word with its
  Vietnamese meaning to Practice, and an end card.
- Only the Switzerland travel part of the owner's recording is used, because its lines have no filler words.
- The video has no sound. Nothing in it shows or names the holiday effects.

## Design notes

- `tools/readme-video/make_readme_video.py` frames each clip in a phone on the website's Deep Ocean background with a
  heading, so the README matches the redesigned website.
- New file names (`dualsub-replay-demo.mp4`, `dualsub-replay-demo-loop.gif`) keep the Remotion outputs and their
  `validate` checks untouched. The launch kit now links to the new video.

## Testing

- Contact sheets of the video and GIF checked by eye: headings fit, every scene shows the right step.
- GIF is 400x711 and 4.2 MB; the MP4 is 3.1 MB with fast-start metadata.
