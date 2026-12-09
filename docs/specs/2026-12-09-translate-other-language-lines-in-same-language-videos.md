# Translate other-language lines in a video already in the target language

## Status

Implemented. Owner request 2026-12-09 ("when I open a Vietnamese video that shows an English
clip, the English subtitles don't get translated into Vietnamese. Can we fix that?").

## Context / problem

Owner screenshot 2026-12-09: a Vietnamese news video (track "Vietnamese (auto-generated)") plays
an English clip. YouTube's Vietnamese captions write the English speech as English. "Translate to"
is Vietnamese, so source and target are the same language and every engine copied each line as it
was: `GoogleWebTranslator` returned the texts without a request, ML Kit's session returns a text
whose source and target match, and AI translation skips same-language videos. The English lines
showed twice, untranslated.

## Goals

- With Google (the default), lines in another language inside a video whose caption language equals
  "Translate to" are translated into that language; lines already in it stay as they are.

## Non-goals

- On-device (ML Kit) mode: it has no language detection in the app (no language-id library), so it
  keeps copying. Lines that mix two languages in one row ("Why did you Cái này chưa hết,") stay as
  Google detects them (the main language of the row).
- AI translation still skips same-language videos; with an AI choice those videos use Google.

## User-visible behavior

Before: an English line in a Vietnamese video, translated to Vietnamese, showed the English twice.
After: its second row is Vietnamese. Vietnamese lines still show the same text in both rows.

## Technical constraints / invariants

[Translation](../project/areas/translation.md): Google's web endpoint by default, no key. Echo
detection (`isSourceEcho`) and blank-line handling stay as they are.

## Proposed approach / plan

- `googleSourceCode(source, target)`: Google's `sl` is `auto` when both are the same language
  (by `TranslationLanguages.targetCode`), else the caption language. Google's batch endpoint then
  detects each line's language (`[["Không phải là…","en"],["chưa hết,","vi"]]`, checked live
  2026-12-09) and returns lines already in the target unchanged.
- Remove the same-language short-cuts in `translateAll`, `translateNextBatch`, `cachedTranslation`
  and `responds`; results are cached under the video's language pair as before.

## Acceptance criteria

- [x] `translateAll("vi", "vi", …)` sends one request with `sl=auto`, returns the English line
      translated and the Vietnamese line unchanged, and caches both (unit test).
- [x] Different languages still send the caption language as `sl` (unit test).
- [x] Blank texts still never call Google (unit test).
- [ ] Owner's phone: the screenshot's video shows the English clip's lines in Vietnamese.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `GoogleWebTranslatorTest` passes | Cloud + PR CI |
| Android lint/build | `formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug` | PR CI |
| Physical-device/manual | Vietnamese video with an English clip, Translate to Vietnamese | Owner's phone, preview APK |

## Risks / edge cases

- Same-language videos now send their lines to Google like any other video (batches of up to 128
  lines, minutes 2 to 5 in the background), where before they sent none. This is the normal load of
  every other video.
- Google may misdetect a very short line; translated into the same target language it comes back
  nearly unchanged.

## Release intent

`release:patch` (changes the APK). Ships in the next release the owner decides on.

## Implementation result

As planned, in `translation/GoogleWebTranslator.kt`.

## Validation result

See the PR for CI. Not tested on a physical device or live YouTube yet.
