# Hide the translation on easy lines

## Status

Proposed by Claude and built for the owner to try, 2026-12-23. The owner asked for new ideas; this one waits for the owner to try it.

## Context and goals

With both lines on, eyes go to the translation first. In an [eye-tracking study with 112 learners](https://discovery.ucl.ac.uk/10144681/7/Pellicer%20Sanchez_Incidental%20Vocabulary%20Learning%20from%20Bilingual%20Subtitled%20Viewing-%20An%20Eye-Tracking%20Study_AOP.pdf), learners with bilingual subtitles spent less time on the new word (about 236 ms) than on its translation (about 355 ms) and skipped the word more often than learners with captions only; time on the word, not on the translation, went with learning it. The translation still helps: [the same group's comprehension study](https://www.cambridge.org/core/journals/studies-in-second-language-acquisition/article/examining-the-effectiveness-of-bilingual-subtitles-for-comprehension-an-eyetracking-study/D3E6D4CDE5C5023CE085E95CA4D18ACE) found bilingual subtitles better for understanding than captions alone. Learners ask for the middle way: [show the translation only where a word is unknown](https://forum.languagelearningwithnetflix.com/t/only-show-translation-for-unknown-words/14724).

So: keep the translation where it is needed and leave it out where the learner can already read the line.

Not goals: hiding single words, hiding the original, a new button, a new word list, any network call or AI key.

## User-visible behavior and invariants

- Settings, Study, Word learning: **Hide translation on easy lines**, chips Off (default), Known words, A1 · HSK 1, A2 · HSK 2, B1 · HSK 3, B2 · HSK 4. No helper text.
- While the video plays, an easy line shows without its translation and third line, in the panel and in the box over the video. Pausing shows every translation.
- A line is easy when every word in it is easy: known or ignored words, and with a level also grammar words and words at that level or below (English: CEFR, Chinese: HSK). For English also spoken forms (gonna, oh), contractions by their stem, and names inside a sentence.
- Words saved in Practice are never easy. A word with no level is hard. A line with no words keeps its translation.
- Languages without level data go by known words at every choice.
- Nothing hides while either line is already set to hide, in play modes that hide lines, in Listening practice, or on live captions the app writes itself.
- Off changes nothing and does no work.

## Plan

- `data/EasyLines.kt`: `isEasyLine`, pure and tested.
- `ui/EasyLineTranslation.kt`: the setting, the rule for when it applies, and the easy lines worked out off the screen thread.
- `SubtitleTimeline` and the overlay leave the translation out for those lines.
- Setting search, settings transfer and the in-app assistant know the setting.

## Acceptance criteria

- [ ] Off by default; the panel and box are unchanged while it is off.
- [ ] At B1, an easy English line plays without its translation and a harder one keeps it.
- [ ] Pausing shows every translation.
- [ ] A saved word keeps its line's translation; a known word makes a hard word easy.
- [ ] The setting is found by search, moves with settings transfer, and the assistant can read and set it.

## Validation plan

| Check | How |
| --- | --- |
| Easy or not | `EasyLinesTest` with the bundled English model and level list |
| When it applies, the box | `EasyLineTranslationTest` |
| Panel while playing and paused | `EasyLinesUiTest` on the CI device, with screenshots |
| The setting | `StudyToolsUiTest`, screenshot |
| Real videos on a phone | Not done yet; the owner tries the preview APK |

Known limits: an idiom of easy words ("it's up to you") can lose its translation until a pause; levels are a word list's estimate, not a test of the learner; rows grow when the video pauses, as they already do with Only when paused.

## Release intent

Reaches the APK, off by default. Merge only after the owner has tried it.
