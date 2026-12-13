# Text size 120% by default, native language from the phone

## Status

Implemented. Owner request 2026-12-13 (in the owner's words: "set default Text size and Fullscreen text size to
120% (if people have changed this setting before then they can keep it)", and "Your native language" chosen from
the phone language, "if they skip choosing, the default would be English, not Vietnamese as we currently have").
Pre-picking the learning language was added the same day ("Add that too", owner, 2026-12-13).
Merge and release stay with the owner.

## Context / problem

- Subtitles start at 100%, which the owner finds too small.
- The first-launch screen starts with no native language, and someone who taps **Skip for now** translates to
  Vietnamese, the app's old default, whatever their phone speaks.

## Goals

- Text size and Fullscreen text size start at 120% for anyone who never saved a size.
- "Your native language" on the first-launch screen starts on the phone's language and can still be changed.
- Skip, or a phone language the app can't translate to, gives English instead of Vietnamese.
- "What you're learning" starts on English when the native language isn't English, so most new users can tap
  Continue at once.

## Non-goals

- Saving a learning language on Skip (captions stay on auto-detect, as before).
- Changing anyone's saved Text size, Fullscreen text size or Translate to.
- The browser extension's own defaults.

## User-visible behavior

| Who | Before | After |
| --- | --- | --- |
| New install | Text size 100%, Fullscreen follows it | Text size 120%, Fullscreen follows it (120%) |
| Saved Text size (any value, 100% too) | Kept | Kept |
| Saved only Fullscreen text size | Text size 100% | Text size 120%, Fullscreen kept |
| First launch, Vietnamese phone | Native field empty | Native field shows Vietnamese |
| First launch, non-English native language | Learning field empty | Learning field shows English until the user picks another |
| First launch, English native language | Learning field empty | Learning field empty (unchanged) |
| First launch, phone in a language the app can't translate to | Native field empty | Native field empty; Skip gives English |
| Skip for now | Translate to Vietnamese | Translate to what the native field shows (phone language), else English |
| Finished or skipped first launch before this change, never saved Translate to | Vietnamese | Vietnamese (kept) |
| Reset all settings | Text size 100%, Translate to Vietnamese | Text size 120%, Translate to the phone's language (else English) |

## Technical constraints / invariants

- `font_scale` and `fullscreen_font_scale` are only written when the user moves a slider (or imports a backup),
  so "never saved" is `!contains(key)`. The default must never be written into preferences.
- The guide migration in [settings-and-first-launch.md](../project/areas/settings-and-first-launch.md#first-launch)
  is untouched.
- The phone's language is the system locale list (`Resources.getSystem()`), not the app's interface language.

## Proposed approach / plan

1. `DEFAULT_FONT_SCALE = 1.2f` (`ui/DualSubUiState.kt`) for the stored default, the non-finite fallback and reset.
2. `ui/PhoneLanguage.kt`: `phoneNativeLanguage(tags)` (first supported phone language, with legacy codes such as
   `iw`, `in`, `fil`, `nb` mapped; else `en`) and `initialTargetLanguage` (saved value, else Vietnamese for installs
   past first launch, else the phone's language).
3. `LanguageSetupScreen(initialNativeLanguage = …)`; Skip reports the field's language and
   `AppSettingsStore.saveSkippedOnboarding` writes it (English when there is none).
4. `suggestedLearningLanguage(native)`: English when the native language is set and isn't English; the learning
   field shows it until the user picks one.
5. Reset all settings writes the phone's language as `target_language`, so it does not read as the legacy default.

## Acceptance criteria

- [x] A new install loads Text size 120% and Fullscreen text size 120% (`DefaultTextSizeAndNativeLanguageTest`).
- [x] A saved 100% Text size or Fullscreen text size is kept.
- [x] Phone languages map to the catalog (vi-VN → vi, pt-BR → pt, zh-Hant-TW → zh-TW, iw → he, fil → tl), and an
  unsupported one falls back to the next phone language, then English.
- [x] Skip saves the shown native language, or English.
- [x] Existing installs without a saved Translate to keep Vietnamese.
- [x] The first-launch screen shows the phone's language and it can be changed (`LanguageSetupScreenTest`).
- [x] A non-English native language shows English to learn and Continue works at once; an English one leaves the
  learning field empty (`LanguageSetupScreenTest`, `DefaultTextSizeAndNativeLanguageTest`).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` incl. `DefaultTextSizeAndNativeLanguageTest`, `FontScaleTest`, `HideSoundCuesDefaultTest` | PR CI |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug` | PR CI |
| Managed-device/emulator | `LanguageSetupScreenTest` (screenshot `language-setup-phone-language`) | PR CI |
| Physical-device/manual | Fresh install on a phone: native field shows the phone's language; Skip, then check Translate to; text at 120% | Owner, preview APK |

## Risks / edge cases

- People who never touched Text size see bigger subtitles after updating. That is the requested default.
- A phone whose only language is not in the catalog gets English, as requested.

## Release intent

`release:patch` (changes the APK). Ships in the next release the owner decides on.

## Implementation result

As planned. Skip keeps the language the native field shows (the phone's language) rather than always English,
since the screen showed it as chosen; English is used when the field is empty.

## Validation result

Not run locally (no Android SDK in the agent's environment); see the PR's CI for unit, lint, build and device tests.
Physical-device check is the owner's, with the preview APK.
