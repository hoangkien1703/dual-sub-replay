# Portrait files in Explore

## Status

Implemented. Android verification pending.

## Context and plan

A local file can still have unknown dimensions when prepared. Explore then keeps its wide
fallback and draws the current line across the picture. Use the existing VideoView and
refresh dimensions when Android supplies the surface size. Keep its playback instance
across layout changes. Separate the portrait caption area from the picture and controls.

## Acceptance criteria and validation

- Check late dimensions, portrait Fit, saved height and landscape defaults with unit tests.
- Check a synthetic portrait frame and dual captions in normal and full screen with
  Compose bounds assertions and screenshots. Keep the normal subtitle toggle, transcript,
  Fill and Original choices, PiP and audio behavior. Landscape retains the existing overlay.
- On a phone, try opening a vertical file, dragging the divider, toggling captions and
  full screen, then opening a landscape file.

## Release intent

Next release, patch. No permission, workflow or signing changes.

## Results

The portrait default uses the existing 56% divider limit. While the playing line is enabled
and subtitles are loaded, a fixed area below the picture stays in place between cues.
It takes at most 40% of the player so the picture stays visible at short divider heights.
The text can scroll if enlarged. In landscape the same line still overlays the picture.

Both ExploreVideoLayoutTest cases passed with standalone Kotlin and JUnit. The Android
device tests in ExploreVideoFrameTest and the phone scenario remain unverified locally.
These Compose Desktop screenshots use a synthetic 9:16 grid, a 360 × 800 viewport and
hidden controls. Before reproduces the fallback height and overlay with late dimensions.
After renders ExploreVideoFrame and videoSurface. The harness substitutes a canvas for
Android playback and uses Material theme colors.

| View | Before | After |
| --- | --- | --- |
| Normal | [Dark](explore-portrait/normal-before-dark.png) | [Dark](explore-portrait/normal-after-dark.png) |
| Full screen | [Light](explore-portrait/full-before-light.png) | [Light](explore-portrait/full-after-light.png) |
