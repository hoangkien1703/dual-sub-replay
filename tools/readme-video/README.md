# README demo video

`make_readme_video.py` builds the "See it in action" video in the README from the owner's own phone screen
recordings. It puts each clip inside a phone frame on the Deep Ocean background, adds a short heading above it, and
adds an opening card and an end card. The recordings' sound is dropped.

| Output | What it is |
| --- | --- |
| `docs/media/dualsub-replay-demo.mp4` | 720x1280, 30 fps, H.264, silent, about 38 seconds |
| `docs/images/dualsub-replay-demo-loop.gif` | First 19.6 seconds at 12 fps, 400 px wide, shown inline in the README |

## Build

Needs Python 3 with Pillow, FFmpeg, and the Inter font in `/usr/share/fonts/opentype/inter/`.

```sh
python3 tools/readme-video/make_readme_video.py main-recording.mp4 second-recording.mp4 /tmp/readme-video
ffmpeg -framerate 30 -i /tmp/readme-video/f/%05d.png -c:v libx264 -preset slow -crf 22 -pix_fmt yuv420p \
  -movflags +faststart docs/media/dualsub-replay-demo.mp4
ffmpeg -t 19.6 -i docs/media/dualsub-replay-demo.mp4 -vf "fps=12,scale=400:-1:flags=lanczos,split[a][b];\
[a]palettegen=max_colors=128:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle" \
  docs/images/dualsub-replay-demo-loop.gif
```

The clip times and headings are in `CLIPS` at the top of the script. Pick lines without filler words such as "uh"
or "um", because the video shows the subtitles up close.
