# Browser extension: save any words or a whole sentence, edit the meaning, add a note

## Status

Implemented. A contributor request (parastouh, 2026-12-05): select a sentence or any number of subtitle words and
save them, edit the translation, and add a note.

## Context / problem

- The word card saves one word. A phrase needs two clicks (first word, then last word), which nobody finds, and a
  whole sentence has no way at all.
- The card's meaning is the machine translation. When it is wrong, the learner cannot fix it, and the wrong meaning
  is what Practice and Anki show.
- Notes exist on saved words (the app's `SavedWord.notes`, edited on the Saved words page), but not on the card at the
  moment of saving. Saving a word again also drops its notes, while the app keeps them (`mergeResaved`).

## Goals

- Select words with the mouse in a subtitle line (the panel or the overlay) and get the card for exactly those words.
- Save a whole line from its row in the panel.
- Edit the meaning on the card and on the Saved words page; edit the sentence translation on the Saved words page.
- Write a note on the card before saving.

## Non-goals

- A selection across two lines. The card belongs to one line.
- Editing the original subtitle text, or the sentence translation on the card (the panel shows it already).
- Syncing edits back to the subtitle panel: an edited meaning belongs to the saved word only.

## User-visible behavior

- **Drag over words** in a subtitle line (or double-click a word, triple-click the line): the card opens for the
  selected words, widened to whole words. The click that ends the drag no longer replays the line. The old way, a
  click on one word and then on another word in the same line, still works.
- **☆ on each panel row** (next to ▶): opens the card for the whole line. Its meaning is the line's translation
  already shown, so it needs no new request.
- Pressing the mouse on a subtitle line pauses the video, so the line stays put while words are selected (playing on
  redraws the overlay and scrolls the panel). A plain click still replays the line.
- **Card:** for more than three words there is no dictionary section (Wiktionary has no entries for sentences). The
  meaning box can be edited: click it and type. A **Note** box sits under it. After saving, a change to either turns
  the button back into **Save changes**.
- **Saved words page:** the meaning and the sentence translation can be edited in place; the change is saved when
  the field loses focus. Notes stay as they were.
- Saving a word again keeps its notes when the card's note is empty, as the app does.

## Technical constraints / invariants

- Page text: the card still builds its nodes with `textContent`. The card's meaning is a `textarea` (sized to its
  text with `field-sizing: content`), so pasted HTML arrives as text. The Saved words page uses
  `contenteditable="plaintext-only"`, as there is no player there.
- Saved words: no new field. A phrase or sentence is a saved word whose `word` is that text; its id is still
  `word + "\n" + sentence`. Edited text goes into `translation`, `sentenceTr` and `notes`, which backups and the Anki
  text already carry.
- Keys typed into the card's fields do not reach YouTube's shortcuts (space, k, f, numbers).

## Proposed approach / plan

1. `data/words.js`: `selectedTokens(tokens, from, to)`, the first and last word tokens that a character range touches.
2. `ui/content.js`: remember each original line's tokens on its node; a `mouseup` listener turns a selection inside
   one line into a card. Rows and the overlay ignore the click that ends a selection. ☆ button per row.
3. `openCard`: editable meaning, a note, Save changes, no dictionary for long selections, the line's translation for
   a whole line.
4. `data/vocabulary.js`: `saveWord` keeps old notes when the new entry has none.
5. `ui/saved-words.js`: editable meaning and sentence translation.

## Acceptance criteria

- [x] `selectedTokens` widens a selection that starts or ends inside a word, skips spaces at its ends, and returns
  nothing for a selection with no word.
- [x] Saving again with an empty note keeps the old note; a new note replaces it.
- [x] Headless Chrome: dragging over three words of a line opens the card for them and does not seek the video; ☆
  opens the card for the whole line with its translation and no dictionary; an edited meaning and a note are saved.
- [x] Existing tests still pass.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `cd browser-extension && node --test` | Node |
| Headless | Sample track through the hook's `postMessage`, selection made with a DOM `Range` | Chrome with the unpacked folder |
| Live YouTube | Drag-select in the panel and the overlay on a real video | The contributor's Chrome |

## Risks / edge cases

- The overlay is redrawn when the line changes, which ends a drag that is still going. The card pauses the video, so
  the next selection stays.
- A selection that starts in one line and ends in another opens nothing.

## Release intent

`release:skip`: only `browser-extension/` changes. Manifest 0.9.0 (a new feature).

## Implementation result

As planned, with two changes found testing in a real Chrome:

- The card's meaning was first `contenteditable`. YouTube's shortcuts ignore keys typed into form fields but not into
  `contenteditable`, so a space typed there played the video. It is a `textarea` now, as the note.
- A drag over a playing line often missed: the overlay is redrawn when the next line starts, and the panel scrolls.
  Pressing the mouse on a line now pauses the video.

After review: the label is just `Meaning (<language>)` and the note's placeholder `Note`, with no how-to text. The
meaning's `…` while loading and its `Translation failed: …` are placeholders, never its value, so neither can be saved
as part of an edited meaning.

## Validation result

- Unit tests: passed (`selectedTokens`, notes kept on a second save), with all earlier tests.
- Headless Chrome 156, extension loaded with `Extensions.loadUnpacked`, a three-line sample track through the hook's
  `postMessage`, target Persian: passed.
  - A selection from inside "wrote" to inside "long" opened the card "wrote three long" with its Google meaning; the
    click that ended it did not seek the video, and the selection was cleared.
  - ☆ on the first row opened "I never give up on my dreams." with the row's translation and no dictionary.
  - An edited meaning and a note were saved; changing the note showed **Save changes**, and the second save kept it.
  - On the Saved words page the meaning is editable, and an edit made there was stored.
- Live YouTube, the contributor's Chrome 156 on Ubuntu, driven through Claude in Chrome, TED "Inside the Mind of a
  Master Procrastinator" (manual captions, AI translation into Persian): passed.
  - Real mouse drags: in the panel, from inside "I'd" to inside "light" opened "I'd start off light"; over the paused
    video, "So I'd start off light"; over the playing video, "then two months turned". None of them seeked the video.
  - ☆ opened the whole line with the panel's AI translation and no dictionary.
  - Typing into the meaning and the note (including space, k and f) left the video paused. Save, then a changed note
    showed **Save changes**, and the second save showed "Saved to vocabulary ✓".
  - Not driven in the real browser: the Saved words page's editing (it opened outside the tab group the tests could
    reach). Covered by the headless check.
- After review, headless again: while the translation loads, the meaning's value is empty with the placeholder `…`;
  the label reads `Meaning (fa)` and the note's placeholder `Note`. All the checks above still pass.
- Seen during the test, not from this extension: a "Too many requests … Will retry in 30 minutes" tooltip from another
  extension installed in that Chrome.
