# Shareable watched-hours milestone image card (2026-12-07)

## Status

Draft (planned follow-up from the 2026-12-07 growth plan). Implement in a dedicated `release:patch` PR once open APK PR #337 is settled, so the owner tests one preview APK at a time. Merge and release remain the owner's call.

## Context / problem

[`shareMilestone`](../../app/src/main/java/com/kienhoang/dualsubreplay/ui/LearningMilestones.kt#L105-L119) currently sends a plain `text/plain` share intent when a learner reaches a watched-hours milestone (5 h, 10 h, 20 h, 50 h, 100 h, ... up to 10,000 h).

Plain text links are rarely posted in Reddit, Discord, X, or Facebook study groups, whereas clean visual progress cards (hours watched, top language, tier badge, subtle app name and site URL) get shared organically by proud learners and drive word-of-mouth downloads.

## Goals

- Render a crisp, offline `1080×1080` (or `1080×1350` vertical-friendly) PNG milestone card directly on `android.graphics.Canvas` using the app's brand palette and the learner's reached milestone tier (`GOOD`, `GREAT`, `AMAZING`, `LEGENDARY`).
- Include: DualSub Replay logo/name, big milestone hours number (locale-formatted via `milestoneHoursText`), optional "Learning with us since …" line (when ≥ 5 h and installed before this month), optional top watched language name (from local Progress data), and clean footer `hoangkien1703.github.io/dual-sub-replay`.
- Share the PNG via Android's existing `FileProvider` (`Intent.ACTION_SEND`, `image/png`, `FLAG_GRANT_READ_URI_PERMISSION`) along with the existing `EXTRA_TEXT` caption.
- Fall back gracefully to the existing `text/plain` share if bitmap rendering or writing to `cacheDir/shared-milestones/` fails.
- Let learners also tap a reached badge in `MilestoneBadges` on the Progress screen to re-share an earlier milestone anytime.

## Non-goals

- Adding any network call, analytics, account name, or video title to the shared image (keep study history strictly private).
- Adding any new Android permission (writing to `cacheDir` and sharing through `FileProvider` needs zero runtime permissions).
- Adding a third-party image-generation library.

## User-visible behavior

- Tapping **Share** on a `MilestoneCard` opens the Android system share sheet with a PNG card preview plus the short share text and website URL.
- Tapping any reached badge on the **Progress** screen opens the share sheet (or a small preview dialog with a top-right X and **Share**) for that milestone.
- Old cached PNG files in `cacheDir/shared-milestones/` are overwritten or cleaned up automatically so storage does not grow.

## Technical constraints / invariants

- Reuse the existing `FileProvider` in `app/src/main/AndroidManifest.xml` (extending `app/src/main/res/xml/card_audio_paths.xml` or renaming safely — check `tools/check_play_manifest.py` so no unexpected components/permissions appear in the Play bundle).
- Take colors from the app's theme/brand palette (`ui/theme/Theme.kt` / `brandColors()`), never scattered one-off hex literals.
- Keep user-visible text in `res/values*/strings_*.xml` across all 9 interface languages (`en`, `vi`, `es`, `pt-rBR`, `ja`, `ko`, `zh-rCN`, `in`, `az`). Reuse existing `milestone_title_*`, `star_prompt_since`, and `milestone_share_text` strings where possible to minimize translation surface.
- Render bitmap off the UI thread (`Dispatchers.Default` / `IO`) so tapping **Share** never drops frames.
- No looping animations. If adding a preview dialog, include a top-right X (`DialogTitle` / `CloseIconButton`).

## Proposed approach / plan

1. Add a pure data helper `milestoneCardModel(hours, learningSince, topLanguage, tier)` in `data/` so formatting/truncation rules are unit-testable with plain JUnit4.
2. Add a small renderer `renderMilestoneCardBitmap(context, model, colors)` in `ui/MilestoneShareCard.kt` drawing onto an `ARGB_8888` `Bitmap` with `StaticLayout` so long CJK/Vietnamese/Azerbaijani strings wrap cleanly without clipping.
3. Add `<cache-path name="shared_milestones" path="shared-milestones/" />` to the `FileProvider` XML config; overwrite a single file `milestone.png` per share so old files do not accumulate.
4. Update `shareMilestone` in `ui/LearningMilestones.kt` to share `image/png` via `FileProvider.getUriForFile`, falling back to `text/plain` on any `IOException` / `SecurityException`.
5. Make reached badges in `MilestoneBadges` clickable to share that badge's card (keep unreached badges non-clickable).
6. Add unit tests for `milestoneCardModel` and an instrumented test that renders the PNG and saves sample cards in both dark and light themes via `saveUiEvidence` for visual inspection before merge.

## Acceptance criteria

- [ ] Tapping **Share** on a milestone card produces a valid non-empty `image/png` file inside `cacheDir/shared-milestones/` and launches `Intent.ACTION_SEND` with `FLAG_GRANT_READ_URI_PERMISSION`.
- [ ] Long text (Vietnamese, German, Russian/Azerbaijani, CJK, `10,000` hours) wraps cleanly without clipping in saved test PNGs.
- [ ] Failure to write the PNG falls back cleanly to the existing `text/plain` share without crashing.
- [ ] Zero new permissions in `AndroidManifest.xml`; `check_play_manifest.py` passes on `bundlePlay`.
- [ ] Reached badges on the Progress screen can be tapped to share their milestone card.
- [ ] `formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest` and PR CI `managed-device-tests` pass.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` for `milestoneCardModel` and fallback logic | PR CI / local |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug bundlePlay` + Play manifest check | PR CI / local |
| Managed-device/emulator | Instrumented test saving rendered PNGs (`saveUiEvidence`) for 5 h, 50 h, 10,000 h | PR CI |
| Physical-device/manual | Share a card to Telegram/WhatsApp/Messenger/Reddit to verify preview + text caption | Owner on preview APK |
| Live YouTube | Not applicable | — |

## Risks / edge cases

- Some apps (e.g., older versions of Facebook or Twitter/X) ignore `EXTRA_TEXT` when `EXTRA_STREAM` is an image — putting the short URL `hoangkien1703.github.io/dual-sub-replay` right in the image footer ensures discovery still works.
- Very large font scale or narrow RTL/long strings must use `StaticLayout` width bounds so text stays inside card padding.
- Keep `Bitmap.recycle()` in a `finally` block after `compress(PNG, ...)` to avoid lingering allocations.

## Release intent

`release:patch` when implemented (APK UI/share change). No release for this draft spec (`release:skip` PR).

## Implementation result

Not yet implemented (draft spec).

## Validation result

Not yet run (draft spec).
