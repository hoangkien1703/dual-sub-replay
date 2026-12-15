# Google Play In-App Review for the Play build (2026-12-07)

## Status

Draft (planned follow-up from the 2026-12-07 growth plan). Implement in a dedicated `release:patch` PR once open APK PR #337 is settled, so the owner tests one preview APK at a time. Merge and release remain the owner's call.

## Context / problem

The one-time star prompt ([StarPrompt.kt](../../app/src/main/java/com/kienhoang/dualsubreplay/ui/StarPrompt.kt), [spec](archive/2026-11-29-star-prompt.md)) asks learners after 2 watched hours (1 more hour for existing users) to tap **Star on GitHub**, which opens the GitHub repository in a browser.

Once `v2.0.0` launches publicly on Google Play, most Play Store learners will not have a GitHub account. Sending them to GitHub loses feedback and produces zero Google Play ratings, which are a major ranking signal in Play Store search.

## Goals

- Keep the GitHub build unchanged (**Star on GitHub** opens the repository).
- On the Google Play build (`play` build type only, `IS_PLAY_BUILD == true`), ask for a Google Play rating using `com.google.android.play:review` (`ReviewManagerFactory`) and isolate the dependency to `playImplementation` (following the same pattern as [Play in-app updates](2026-12-06-play-in-app-updates.md)).
- Respect Google Play's In-App Review UX guidelines: never leave a user tapping a button that silently does nothing if Play's quota suppresses the dialog.
- Keep the existing pacing (2 watched hours for new installs, calm moments only, never over a playing video, never on Android TV, at most 2 asks).

## Non-goals

- Asking users whether they like the app before deciding whether to show Play's review sheet (review gating violates Google Play policy).
- Changing the GitHub build's wording, dependencies, or prompt frequency.
- Adding a reminder more than twice.

## User-visible behavior

- **GitHub build (`debug`, `release`, `benchmark`):** unchanged.
- **Google Play build (`play`):**
  - *Option A (recommended — matches [Google Play guidelines](https://developer.android.com/guide/playcore/in-app-review#when-to-request)):* When `starPromptDue` triggers at a calm moment, show the existing card adapted for Play with **Rate on Google Play** (or directly open the Play Store listing `PLAY_STORE_PAGE_URL` from the button, while optionally launching Play's in-app review sheet *without* a pre-prompt CTA button on a calm moment after 2 hours).
  - *Important caveat to decide before coding:* `ReviewManager.launchReviewFlow` intentionally completes silently when Play's quota suppresses the sheet and does **not** report whether a dialog was shown or rated. Calling `launchReviewFlow` directly behind a "Rate on Google Play" button risks a dead-feeling tap when quota kicks in; either:
    1. Trigger `launchReviewFlow` automatically on a calm moment (no pre-prompt button) and use the card's button to open `PLAY_STORE_PAGE_URL`, **or**
    2. Keep the warm watched-hours card with **Rate on Google Play** opening `PLAY_STORE_PAGE_URL` directly (zero extra Play SDK weight), and reserve `launchReviewFlow` for after the first calm milestone (e.g., 5h).

## Technical constraints / invariants

- `com.google.android.play:review:2.0.2` (latest checked 2026-12-07) must be `playImplementation` only so `releaseRuntimeClasspath` never contains it (mirroring `PlayUpdatePromptTest`).
- Put the GitHub implementation in `app/src/github/java/...` and the Play implementation in `app/src/play/java/...` (no Play classes imported from `src/main`).
- Update `app/src/play/assets/licenses/google-play.txt` and `THIRD_PARTY_NOTICES.md` if `play:review` adds licence/notice text.
- All new strings live in `res/values*/strings_notices.xml` across all 9 interface languages (`en`, `vi`, `es`, `pt-rBR`, `ja`, `ko`, `zh-rCN`, `in`, `az`).
- `tools/check_play_manifest.py` and `tools/check_play_bundle.py` must continue to pass.

## Proposed approach / plan

1. Confirm with the owner whether the Play build should trigger `launchReviewFlow` directly at the 2h calm moment (no card) or show the card with **Rate on Google Play** opening `PLAY_STORE_PAGE_URL` (and confirm exact wording).
2. Add `"playImplementation"("com.google.android.play:review:2.0.2")` in `app/build.gradle.kts` (if using `ReviewManager`).
3. Extract a small `AppReviewPrompt` object:
   - `app/src/github/java/.../ui/AppReviewPrompt.kt` — opens `PROJECT_REPOSITORY_URL`.
   - `app/src/play/java/.../ui/AppReviewPrompt.kt` — requests `ReviewInfo` and runs `launchReviewFlow(activity, info)` with fallback to `PLAY_STORE_PAGE_URL` on request failure.
4. Add Play-specific card strings in all 9 interface languages (if keeping the card).
5. Add unit tests verifying `releaseRuntimeClasspath` excludes `com.google.android.play:review`, pacing stays unchanged, and Play strings exist in all 9 locales.
6. Capture Light + Dark Compose test screenshots for the card before opening the PR.

## Acceptance criteria

- [ ] GitHub build keeps `Star on GitHub` and has zero `com.google.android.play:review` entries on `releaseRuntimeClasspath`.
- [ ] `bundlePlay` builds cleanly and passes `tools/check_play_manifest.py` and `tools/check_play_bundle.py --mapping`.
- [ ] Tapping the prompt on a phone where Play review quota suppresses the sheet does not feel broken (UX follows chosen option above).
- [ ] All strings exist in all 9 interface languages; no UI string literals in Kotlin.
- [ ] `formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest` and PR CI `managed-device-tests` pass.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` (star prompt, licence assets, Play build/classpath tests) | PR CI / local |
| Android lint/build | `bundlePlay` + `check_play_manifest.py` + `check_play_bundle.py --mapping` | PR CI / local |
| Managed-device/emulator | Compose UI test verifying card render in Light and Dark themes (`saveUiEvidence`) | PR CI |
| Physical-device/manual | Internal App Sharing / closed-test build on a real Android phone signed into a test account | Owner after Play upload |
| Live YouTube | Not applicable | — |

## Risks / edge cases

- Play In-App Review cannot submit real ratings on a closed-test track; Google shows a non-public feedback UI or skips silently during testing. Test via Play's Internal App Sharing or `FakeReviewManager`.
- `findActivity()` returning null must fail safely without crashing.
- Never show the review dialog while a video is playing or paused mid-sentence (`starPromptCalm` stays required).

## Release intent

`release:patch` when implemented (touches APK source, strings, and `app/build.gradle.kts`). No release for this draft spec (`release:skip` PR).

## Implementation result

Not yet implemented (draft spec).

## Validation result

Not yet run (draft spec).
