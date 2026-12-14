# Keep the draggable subtitle under the finger

## Observation and plan

On an API 35 phone with Lock to video, a diagonal swipe of 170 px right and 130 px up moved the subtitle
only about 33 px up. Vertical input used a fraction of screen height even though the placement range
depends on the video width in portrait and on fixed padding limits in landscape. Input samples also used
the last recomposed position, which can miss movement when several arrive in one frame.

Use the same travel as placement and accumulate both axes from the gesture start. Respect touch slop,
existing edges, independent fullscreen placement and the save-on-end callback. Keep the current mapping
of saved positions, including the tablet cap. Do not add another gesture or intercept touches on the video.

## Criteria and verification plan

- Check locked and free portrait and rotated placement against known distances. Retain fullscreen behavior.
- Exercise several diagonal moves before the parent echoes a new position, reversal at a bound and
  a second drag. Keep taps and the switch to disable dragging working.
- Compare the same injected gesture before and after on the Android emulator with touch indicators.
  Run the affected Compose tests, JVM tests, project checks and debug builds.

## Release intent

APK change in the next release at the owner's discretion. No label, new preference, version or signing change.

## Results

The new reversal test failed with 0.510 instead of 0.25 on the original. Seven API 35 checks passed
after the change, including reversal, landscape input, disabling drag, overlay taps and line controls.
At 1080 × 2160 and 440 dpi, the same injected swipe (170 px right, 130 px up, 670 ms) moved the text
134 px right and 33 px up before, 148 px right and 116 px up after. The reverse gesture ended within
2 px of its initial position. These are single recordings including touch slop, not a latency benchmark.
Both debug builds, format, complexity and JVM checks passed (1,975 passed, one optional skip).
The synthetic fixture used the production locked portrait padding and the real overlay. No live YouTube
or physical-device check. The existing controls-avoidance lift can still limit travel at the edge.
