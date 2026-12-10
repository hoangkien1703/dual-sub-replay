# Game controller in fullscreen video

## Status

Implemented. Bug fix for lion737's report (Discussion #81, comment 20277788, 2026-12-10); no new
setting or product decision. Merge and release stay with the owner.

## Context / problem

lion737: "The game controller buttons were not working in fullscreen mode before either." The
controller ([spec](2026-12-08-game-controller-and-known-words.md),
[word buttons](2026-12-09-controller-word-buttons-and-ai-sentence-breaks.md)) is read in
`MainActivity.dispatchKeyEvent` / `dispatchGenericMotionEvent`. Fullscreen video
(`YouTubeBrowserScreen`, `onShowCustomView`) is shown in a Compose `Dialog`, which is a window of its
own. Android gives key and motion events to the focused window, so while fullscreen is open the
activity never saw a controller button: the YouTube page got them (or nothing happened).

lion737 also says the buttons no longer work "properly" in landscape. The landscape (not fullscreen)
box is in the activity window, and no input path changed there between v1.9.60 and v1.9.61; the
visible change is that L1 / R1 stopped being aliases for previous / next word and now Save to Practice /
Send to Anki. We asked which buttons misbehave before changing anything there.

## Goals

- Every controller button works the same in fullscreen video as on the normal screen.

## Non-goals

- A button mapping screen (owner declined twice, 2026-12-08 and 2026-12-09).
- The TV layout's remote keys in fullscreen (`TvRemoteKeys`, unchanged).

## User-visible behavior

Before: in fullscreen, A / B / X / Y / D-pad / L1 / R1 / L2 / R2 did not reach the app.
After: they act as on the normal screen (play/pause, lines, word picking, word actions, translation).
Keyboard and TV remote keys in the dialog are unchanged.

## Proposed approach / plan

- `GameControllerWindowCallback` (`ui/GameController.kt`) wraps a window's `Window.Callback` and
  hands key and generic motion events to `GameControllerKeys` first, as `MainActivity` does.
- `GameControllerInDialog()` installs it on the enclosing Dialog's window (`DialogWindowProvider`)
  and puts the original callback back on dispose. The fullscreen Dialog calls it.

## Acceptance criteria

- [x] A gamepad key given to the input of a Dialog window with `GameControllerInDialog()`
      reaches `GameControllerKeys.handler` (`GameControllerDialogTest`). Injected keys (`sendKeySync`) cannot test this: Android gives them the virtual keyboard's device id, so they never look like a controller (first CI run).
- [x] A keyboard key in that Dialog does not reach the handler.
- [x] Closing the Dialog restores the window's own callback.
- [ ] On a phone with a controller: buttons work in fullscreen (owner / lion737).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `GameControllerTest` passes | Cloud container: passed |
| Android lint/build | `compileDebugKotlin compileDebugAndroidTestKotlin formatCheck complexityCheck` pass | Cloud container: passed; lint in PR CI |
| Managed-device/emulator | `GameControllerDialogTest` (3 tests) | PR CI |
| Physical-device/manual | Fullscreen a video, press X/Y, L1, A with a controller | Not run (no controller here) |

## Risks / edge cases

- `Window.Callback` default methods (`onProvideKeyboardShortcuts`, `onPointerCaptureChanged`) are
  delegated explicitly, since Kotlin delegation skips Java default methods.
- If something else replaces the Dialog window's callback later, dispose leaves it alone.
