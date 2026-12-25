# Credit Google Translate for on-device translations, and no TV in the Google Play build

Opened by: Claude. Date: 2026-12-25. Status: implemented, owner picks the look and the merge.

## Problem

A check of the Google Play build against ML Kit's terms found three gaps:

- ML Kit's translation follows Google's [attribution rules](https://docs.cloud.google.com/translate/attribution):
  the app must say by the translations that Google made them, and show Google's disclaimer. It did neither.
- The same terms allow it on phones, tablets and computers, not on TVs. The Play build had an Android TV home
  screen entry and the TV layout setting.
- A few texts were wrong there: "sends nothing online" (ML Kit sends Google some usage numbers and downloads
  the languages), a phone voice setting for an online voice that build does not have, and a SponsorBlock credit
  for a feature it does not have. OkHttp's Public Suffix List (MPL 2.0) was not named in either build.

## Change

- "Translated by Google", small, under the subtitle panel's title and under the meaning on the word card, only for
  translations the phone's translator made. The header keeps its height, so no subtitle line moves. A loading or
  problem note takes its place while it shows.
- Settings → Translation → On this device only: "Powered by Google Translate", with Google's disclaimer
  closed behind "Show more" (owner request 2026-12-25). Google asks for it to be "available on your web site or within
  your app", not to be open. The disclaimer is also in Licenses.
- Both builds: the GitHub build has the same translator as a choice and as the stand-in for Google's site.
- The TV home screen entry moved to `app/src/github/AndroidManifest.xml`; `isTelevisionDevice()` is always false in
  the Play build. `tools/check_play_manifest.py` fails if the entry comes back. The GitHub build keeps its TV layout.
- The phone voice setting and SponsorBlock's licence are only in the GitHub build. The on-device choice reads
  "Works offline. Your subtitles stay on your phone." in all nine languages.

## Not done

- The line over the video in full screen has no credit of its own, to keep it out of the way of the subtitles.
  Google's rules ask for it beside every translation, so this is the owner's choice.
- Practice's saved words and Explore have none either.
- Google's own badge picture is not used: words only, never a redrawn logo.

## Test

`TranslationCreditTest`, `TranslationCreditUiTest` (with pictures), `PlayBuildTest`, `LicenseAssetsTest`,
`TvLayoutTest`, `tools/tests/test_check_play_manifest.py`.
