# Other meanings in the word popup

## Status

Implemented

## Context & goals

- Problem / trigger: lion737 (#81, 2026-12-28) compared the popup with Google Translate. For "over" into Azerbaijani both say "bitdi" ("finished"), but Google's app also lists "üzərində" ("on top of"), the meaning the sentence used. The popup had the first meaning only.
- Goals (owner "Build it", 2026-12-28): show Google's other meanings of a tapped word under the main one, and keep the main meaning as fast as today.
- Non-goals: changing the main meaning, the word card, what is saved or sent to Anki, and phrases. The Google Play version translates on the phone, which has no other meanings to give.

## User-visible behavior & invariants

- Setting: Settings → Word learning → Other meanings in the tap bar (`other_meanings`), after Pronunciation in the tap bar, **off by default** (owner, 2026-12-28: "there's so much small text under the words, should we have setting for it, off by default?"). While it is off the popup is as before and nothing extra is asked. The rest is about the setting turned on.
- The Google Play version has no such setting.
- Settings → Word learning → Word form in the tap bar (`tap_bar_word_form`), **on by default** (owner "Keep it on", 2026-12-28), hides the popup's "feel · Past tense" line, or "Dictionary form: …" in other languages. In both builds; the word card keeps its form.
- Before: the popup shows one meaning. After: a small line under it says "Also: üzərində, artıq", with up to 3 other meanings.
- The other meanings are asked for only after the main meaning is on screen, with one request, no retry and no second address. A failure shows nothing and never moves the video off Google.
- The line's space is kept while Google is asked, and the line never widens the popup, so the buttons stay under the finger.
- Not asked: for a phrase, while Google Translate is off or has failed, while Google is limiting this network, when the remote switch leaves the single-text address out, and with Show first → Only the meaning in this sentence.
- Quality: Google sends its alternative translations (`dt=at`, every language) and its dictionary (`dt=bd`, mostly to and from English). Alternatives come first; dictionary words join only when Google scores them 0.015 or more, because unscored ones are often odd (for "get" into Vietnamese: "a litter").
- Answers are kept in memory, so tapping a word again sends nothing.
- Privacy: the same word goes to the same Google address as its translation; PRIVACY.md already says so.

## Plan

1. `translation/GoogleOtherMeanings.kt`: read the reply. `GoogleWebTranslator.otherMeanings`: the one request.
2. `SubtitleTranslationPipeline.otherMeanings`, `WordLearningController.otherMeanings`: languages and when to ask.
3. `ui/OtherMeanings.kt`: the line; `ui/TapBarLineSettings.kt`: both settings; `ui/PhraseSelection.kt` shows the line while the setting is on.

## Acceptance criteria

- [x] "over" into Azerbaijani lists "üzərində".
- [x] The main meaning shows before the other meanings are asked for.
- [x] Nothing repeats the main meaning or the word itself.
- [x] With the setting off (the default), the popup shows and asks for nothing more than before.
- [x] Phrases, on-device translation and a limited Google send no extra request.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `GoogleOtherMeaningsTest`, `OtherMeaningsTest` | JVM |
| Device | `PhraseSelectionUiTest`: the line comes after the meaning, the popup keeps its width, a phrase asks nothing; picture `phrase-action-bar-other-meanings`. `TapBarLineSettingsUiTest`: the switches' defaults, and the popup follows them; picture `tap-bar-line-settings` | CI emulator |
| Manual | Tap words in a video; the buttons do not move under the finger | Owner's phone |

## Release intent

`release:patch`: reaches the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: see the pull request.
