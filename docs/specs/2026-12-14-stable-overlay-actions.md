# Keep the words still when showing overlay actions

## Problem and plan

On a 393 dp phone with Previous and Next enabled, revealing Settings and Hide took another 84 dp from
the words. Two lines of English and two of Chinese became six lines in total, then jumped back 2.5 seconds
later. The replay targets moved too. Keep the text's usual width and put the two temporary actions in a
small non-focusable popup anchored to the box. Use a short fade and scale on the Compose animation clock.

## Acceptance and verification plan

- Opening and timing out the controls leave the text and Previous/Next bounds unchanged. Keep centered
  short lines and the existing width limits. Check both callbacks and the original 2.5 second timeout.
- Keep controls on screen near the edges, above or below the box, with 48 dp targets and existing labels.
  Test placement in both directions and when space is tight.
- Preserve word taps, movement, line navigation and underlying video input outside the controls.
  Exercise diagonal drag and the normal tap path, including a narrow bilingual fixture with navigation.
- Preview on an emulator, compare recordings, run JVM, Compose and project quality checks.

## Release intent

APK change in the next release at the owner's discretion. No label, new setting, signing or version change.

## Results

The new Compose assertion failed on the old layout. On API 35 the two texts and Next now keep their
bounds through reveal and timeout, including a constrained 320 dp parent. Previous/Next take their
space before the text. Rounding the width cap down also keeps the long-line test within 90% at 440 dpi.
All 15 selected emulator checks passed (player, Shorts, listening, WebView clock and phrase gestures).
Both debug builds, format, complexity and JVM tests passed (1,975 passed, one optional skip). Lint
reported zero errors before the final rounding adjustment. No physical phone or live video verification.
