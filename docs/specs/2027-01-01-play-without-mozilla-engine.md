# Google Play build without Mozilla's offline translation engine

## Status

Approved for implementation

## Context & goals

- Problem / trigger: PR #640 added Mozilla's Bergamot engine for six offline languages to every build. No release on
  Google Play contains it yet, and v2.0.2 would be the first. Two things are not ready for that:
  - The committed library can't be shown to match its source: it holds the build folder's path, so a rebuild elsewhere has a
    different SHA-256, and it ends the app on an engine error that reaches native code (the "next engine rebuild" list in
    [more-offline-languages](2026-12-31-more-offline-languages.md)).
  - The privacy page that the Play build links to doesn't mention the downloads from Mozilla.
- Goals: the next Play version doesn't wait for a rebuilt engine, and keeps offline Traditional Chinese, which needs no
  native code and no new download host.
- Non-goals: any change to the GitHub build; rebuilding the engine.

## User-visible behavior & invariants

- GitHub build: no change, 66 offline languages on 64-bit phones.
- Google Play build: ML Kit's 59 languages plus Traditional Chinese. Azerbaijani, Bosnian, Basque, Malayalam, Serbian and
  Uyghur aren't offered, as in the version on Google Play today.
- The Play bundle has neither `libdualsub_bergamot.so` nor its licence text.

## Plan

1. Move the `arm64-v8a` library to `app/src/github/jniLibs` and its licences to `app/src/github/assets`.
2. `BergamotNative.isSupported()` is false in the Play build; routing, the language list and downloads already follow it.
3. `tools/check_play_bundle.py` refuses a Play bundle that holds the library.

To bring the six languages to Google Play later: rebuild the library from source with the changes listed in the other spec,
add the Mozilla downloads to the website's privacy page, then undo this.

## Acceptance criteria

- [ ] The release APK still holds the library; the Play bundle doesn't.
- [ ] The Play build lists 60 offline languages, Traditional Chinese among them.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `TranslationEngineTest`, `LicenseAssetsTest` | PR CI |
| Tool tests | `python3 -m unittest tools.tests.test_check_play_bundle` | Local, CI |
| Play bundle | `check_play_bundle.py` on the real bundle | PR CI (`build-play-bundle`) |
| GitHub build | `BergamotNativeLoadTest` on the emulator; the preview APK lists the library | PR CI |

## Release intent

`release:patch`: it changes the Google Play build.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: tool tests passed locally. Gradle checks run in PR CI only (Maven Central refused this machine).
