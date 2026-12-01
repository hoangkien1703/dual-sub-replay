# Three fixes from the owner's Play preview screenshots

## Status

Implemented; unit tests pass locally (JapaneseMorphologyTest, LyricsLanguageTest, GoogleWebTranslatorTest). Phone check by the owner still open.
The owner reported three bugs in screenshots of the PR #286 preview on 2026-12-01 and said yes to fixing them in one PR (patch release).

## Problems and fixes

1. **雪が降ります read as 降りる "get off".** Kuromoji (IPADIC) reads the stem 降り before ます and そう as 降りる,
   so the word card showed おります, Dictionary form 降りる, and Google translated 降ります alone as "get off".
   Fix: `withContextReadings` (`data/JapaneseMorphology.kt`) reads a shared stem as its other verb when the
   clause before it names a subject that verb takes (雨, 雪 and words ending in them, 霰, 雹, 星…) with が, は or も,
   and stops at を, から or で (電車を降ります stays 降りる). Such a word gets `AnalyzedToken.meaningQuery`
   (the dictionary form 降る), which the word card translates instead of the ambiguous surface.
2. **"Japanese (song lyrics)" over an English song.** LRCLIB lyrics carry no language, so the app named them after
   the captions or the learning language. Fix: `lyricsLanguage` (`data/LyricsLanguage.kt`) keeps the guess only
   when the lyrics' letters fit it; Latin-letter lyrics are told apart by common short words (en, es, fr, de, pt,
   it, vi, id, nl, tr, pl), other writing systems name their usual language. Lyrics saved earlier are re-checked
   when they load.
3. **A Chinese line "translated" into the same Chinese.** Google sometimes sends a line back unchanged.
   Fix: `isSourceEcho` (`translation/GoogleWebTranslator.kt`) treats a reply with the same letters, mostly in a
   writing system the target language does not use, as blank. The existing blank-line path then asks the other
   addresses and finally the device. Echoes are never cached, and echoes cached by older versions are ignored.
   Latin names kept as they are ("OK", "iPhone") and Han text into Japanese are not echoes.

## Acceptance criteria

- 雪が降ります, 雨は降りません, 大雪が降りました: dictionary form 降る, reading ふり…; meaning asked for 降る.
- 電車を降ります, バスから降ります, 次の駅で降ります: still 降りる / おります.
- English lyrics with a Japanese guess are named English; a fitting guess (Japanese lyrics, ja) stays.
- A Google reply that repeats a Chinese line for English is null, not cached, and asked again elsewhere.

## Validation

- Unit tests above (Kuromoji runs on the bundled dictionary in unit tests).
- Not checked: the live Google endpoint (it refuses cloud addresses) and the owner's phone.
