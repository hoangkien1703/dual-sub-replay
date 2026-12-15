# FAQ

Common questions, how DualSub Replay compares with similar apps, and its limits. Back to the
[README](../../README.md).

- [Questions](#questions)
- [How it compares](#how-it-compares)
- [Limitations](#limitations)

## Questions

**How do I watch YouTube with two subtitles at once on Android?** Install DualSub Replay, open a captioned video, and pick your language. The original caption and its translation appear together under the video, or beside it in landscape.

**Which languages can I learn?** The original can be any caption language a video offers, including auto-generated captions. Translations go into 102 languages, such as English, Spanish, Japanese, Korean, Chinese, French, German, Vietnamese and Azerbaijani. For the 59 that Google ML Kit supports, **Settings → Translation → Languages on this device** shows which are downloaded and lets you download or remove each one so translation works offline.

**Is there a Language Reactor-style tool for Android?** Browser extensions such as Language Reactor run in desktop Chrome, not in the Android YouTube app. DualSub Replay is a separate, unaffiliated Android app with a similar two-language view, plus tap-to-replay, word lookup, and saved-word practice.

**Can I sign in to YouTube?** Experimentally. The Google sign-in flow stays inside the app and returns to your video afterwards, but Google does not officially support signing in from embedded WebViews and may reject it with a "browser or app may not be secure" message. The app never pretends to be another browser or copies cookies. (On Android TV it only adds "Mobile" to the WebView's own user agent when it is missing, so YouTube sends its phone site.)

**Does it work on Android TV?** Yes, in beta. Sideload the same APK (for example with the Downloader app) and the app shows on the TV home screen with a remote-friendly layout. See [Watch on Android TV](features.md#watch-on-android-tv-beta).

**Is it on Google Play?** Soon. It is in a closed test now; [become a tester](https://github.com/hoangkien1703/dual-sub-replay/discussions/259) to help it go public. Until then, install the official APK from [GitHub releases](https://github.com/hoangkien1703/dual-sub-replay/releases/latest).

**Is it safe?** See [Safety and privacy](safety.md).

## How it compares

- **DualSub Replay**: free, open source, no ads. An Android app with YouTube inside: tap-to-replay, word lookup, grammar help and saved-word practice, with translations into 102 languages.
- **Trancy**: an app and a browser extension, with a free plan and Premium from about $3.49 a month. Bilingual subtitles; its AI tools need Premium, and the free plan saves up to 100 words.
- **LingoTube**: an app on Google Play, free with ads. Dual captions with A-B repeat.
- **Language Reactor**: free with a paid Pro plan, but only in desktop Chrome, with no Android app. Good for YouTube and Netflix on a computer.
- **Fushi**: free and open source, for Android and computers. A deep Japanese-first immersion suite (Yomitan dictionaries, one-tap Anki cards, books and manga) that does not translate subtitles.

Facts checked in October and November 2026. See the [full comparison](https://hoangkien1703.github.io/dual-sub-replay/dual-subtitles-youtube-android/) for Migaku, Dualsub and more.

## Limitations

- YouTube's official Data API does not let ordinary viewers download captions from arbitrary public videos, so DualSub Replay reads them through YouTube's undocumented internal interfaces. They can change without notice, and their use may be restricted by YouTube's terms. That code is isolated in `YouTubeCaptionProvider` so it can be replaced.
- Videos play in YouTube's own mobile webpage player; the app does not download video. Spoken-word highlighting depends on YouTube's page and may be unavailable or less precise on some videos and phones, in which case it falls back to sentence timing.
