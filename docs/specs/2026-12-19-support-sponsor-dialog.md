# Support DualSub Replay dialog (GitHub build only)

- **Date:** 2026-12-19
- **Release intent:** Next release (patch; GitHub build UI change only, Play build unchanged).

## Goal

When the user taps the voluntary Sponsors heart icon in the bottom row of the side menu (GitHub build only), open a small, warm **Support DualSub Replay** dialog instead of jumping straight to the browser.

## Acceptance criteria

- GitHub build only: dialog composable and return thank-you effect live in `app/src/github/java`, with no-op stubs in `app/src/play/java`. `tools/check_play_bundle.py` forbids `SupportSponsorDialogKt` from entering the Play mapping.
- Never opens automatically or nags—only on an explicit tap of the Sponsors heart icon.
- Plays the "Heartbloom Burst" pure-Compose Canvas animation (sculpted rose-to-coral hero heart crest with squash-and-stretch spring, dual concentric shockwave rings, and 16 radial burst particles) at 0.35× slow-mo speed (~4.3 s, zero idle loop) when system animations are enabled (`!systemAnimationsOff(context)`); renders the static sculpted crest when "Remove animations" is on, and is ignored by TalkBack.
- Shows a warm, no-pressure message, three monthly tier chips (`$3`, `$5`, `$10` / month) that open GitHub Sponsors with that tier preselected (reusing `sponsorUrl`), **Maybe later** (dismisses), **Sponsor on GitHub** (opens `sponsorUrl`), and a top-right close `X`.
- Works in light and dark themes, every app theme (`MaterialTheme.colorScheme`), small/landscape screens (scrollable), and Android TV D-pad focus.
- On returning to the app after opening the Sponsors page, shows a single soft snackbar (`Thank you, it means a lot ❤️`) once per visit, surviving drawer close and Activity recreation (`rememberSaveable`), then clears immediately.
- All new strings translated across all 9 interface languages.
- No tracking, no new permissions, no new network calls.

## Validation

- `SponsorDialogTest` unit test for tier URL construction reusing `sponsorUrl`.
- `DrawerLinkBarUiTest` device tests verifying dialog open/dismiss and capturing dark & light `saveUiEvidence` screenshots (`sponsor-dialog-dark`, `sponsor-dialog-light`).
- `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` and full Android CI (`formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `build-play-bundle`, `managed-device-tests`).
