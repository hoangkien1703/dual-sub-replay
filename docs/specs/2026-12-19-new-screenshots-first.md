# UI screenshots comment: new screens first, status bar icons apart

## Status

Implemented in this PR. The owner picked "Fix the screenshot comment" on 2026-12-19, after PR #488's comment left
out all 4 of its new Explore screens. It changes `tools/ui_screenshots.py`, which the UI screenshots workflow runs
from main, so the owner merges it, and it applies to a PR's comment from that PR's next CI run after the merge.

## Context / problem

The comment shows at most 24 pictures (`DEFAULT_MAX_PICTURES`), changed ones before new ones. On PR #488 about 57
screens counted as changed, and 13 of the 24 pictured ones differed only in the status bar: the emulator sometimes
draws an extra icon (a satellite, x 916–953, y 12–49 on the Pixel 2's 1080 × 1920 screen) that demo mode doesn't
hide. Those filled the budget, so the new screens, which nobody had seen yet, were only listed by name.

## Approach

- **New pictures first.** `copy_pictures` gives the budget to new pictures before changed ones, and the comment's
  "New screenshot" table comes before the main/this-PR table. A changed picture can be compared with main's; a new
  one has never been looked at.
- **Status bar only.** A whole-screen picture (1080 × 1920 or 1920 × 1080) whose only differences beyond
  `PIXEL_TOLERANCE` are in the top 63 rows (24 dp at 420 dpi) goes to `status_bar`, listed by name in a folded
  part of the comment without pictures. Smaller pictures are compared in full.

## Tests

- [x] `tools/tests/test_ui_screenshots.py`: new pictures take the budget first; a status-bar-only difference is
      listed apart while a difference one row lower is a change; a small picture is compared in full; the comment
      puts the new table first and folds the status bar list.
- [x] On PR #488's 24 pictured pairs, 13 count as status bar only; the 11 left are the drawer (Explore added) and
      one live captions screen.
- [ ] After merge, PR #488's next run shows its 4 Explore screens.

## Risks / edge cases

- A real change that only touches the top 63 rows of a whole-screen picture (a full-screen page drawn under the
  status bar) is listed by name, not pictured. It is still in the comment and the run's artifact.
- The row count fits the CI emulator (Pixel 2, API 36). Another emulator would need its own value.
