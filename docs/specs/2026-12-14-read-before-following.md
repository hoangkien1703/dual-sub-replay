# Give a reader time to look back while the video plays

## Problem and plan

On the default page setting, swipe back to check a phrase just before a new line starts. The list
immediately rolls forward again. The app already tracks manual drags, flings and two seconds of reading
time for the Now playing pill. Apply that same signal to automatic page turns. Keep the existing
handling for a seek, the initial position, a change to the segment window and the center setting.

## Criteria and verification plan

- Reproduce with a touch swipe on an offline bilingual list. A normal one-line advance during browsing
  updates the return time without scrolling away from the earlier words.
- Once browsing ends, the next natural advance follows the normal page rule. No timer-driven snap back.
- Preserve the return button, backward or multi-line seeks and centered follow. Check the pause/reveal cases.
- Compare emulator captures and run targeted Compose, JVM and quality checks.

## Release intent

APK change in the next release at the owner's discretion. No new preference, label, version or signing change.

## Results

The new test failed on the original page when the 1:02 return target disappeared. It now stays
available through the line change, expires without moving the list and follows the next line.
A jump from 32 to 80 still follows during browsing. All 10 selected API 35 checks passed, including
centering, pause, replay and flat rows. Compared emulator recordings with a synthetic playback cursor.
Both debug builds, format, complexity and JVM checks passed (1,974 passed, one optional skip).
Physical-device and live playback checks remain open.
