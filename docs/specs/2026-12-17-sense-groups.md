# Opt-in English sense groups for line replay

Contributor request. An English phrase can span two timed cues. Splitting it at the first
character limit can leave an article or object on a short line and put
the corresponding Chinese words on a different line.

## Scope and acceptance

- Add a third caption format, localized in all app languages. Keep existing
  defaults and the current presentation for other languages.
- Use English grammar, word times and a bounded boundary planner. Keep the
  parent sentence for translation, and preserve the timed records in order.
  If the model is unavailable use the rule-based plan.
- For Chinese, reuse rows from the same sentence, model, cut plan and
  translation. If uncertain, show one labeled full sentence at a fixed
  edge of the visible sentence group. Each English row remains separately selectable for practice.
- Preserve manual corrections. With AI translation already enabled and
  this format selected, allow a single paced repair batch per active
  playback minute, up to six unresolved sentences. Skip stale results,
  never retry this extra request or switch keys. Keep this cost visible
  in the setting. No change to other providers or a requirement for AI.

## Bundled data

The optional planner reads only local app assets. The dictionary and model
can be reclaimed on a background memory trim. No raw training examples are
part of the model or required for playback.

- `sense-lexicon.bin` is a gloss index derived from the MIT-licensed ECDICT
  revision `39cfb9672c0906b63569e0453c2e6abfb9ab182a`. Run
  `python tools/english/build_sense_data.py --csv PATH_TO_ecdict.csv` to
  reproduce and compare it offline. Add `--write` to stage the verified file.
  A dictionary hit is weak evidence. Require multiple displaced anchors.
- `sense-boundaries.bin` is a frozen numeric classifier trained on previously
  labeled English split positions. The training corpus is excluded. A fresh
  training run from this repository alone is not possible. The learner was
  a scikit-learn histogram gradient boosting classifier with 145 iterations,
  up to 24 leaves, 20 minimum samples per leaf, learning rate 0.085, L2 0.65,
  no early stopping and random seed 2713. The app uses its own Java scorer.
  The big-endian header is SPG1, a double bias, tree and node counts, then
  one 32-bit root index per tree. Each node holds a 32-bit feature index
  (-1 for a leaf), double threshold and value, and two 32-bit child indices.
  See `SenseBoundaryPlanner.Input` for the feature order and constraints.
- Run `python tools/english/build_sense_data.py` to check the two SHA-256
  digests and the license. The binary payloads total 3,498,790 bytes
  before APK compression.

## Verification plan

Test malformed timings, real gaps, repeated words, cue batching, storage,
mixed word order, invalid replies, key pacing, cached cuts, corrections
and keeping a single reference stable across rows. Compile the settings and
playback evidence scenarios. Check the data hashes and provenance.

Release intent is a patch in the next regular app release. No version or signing changes.

Local debug APK and Android test APK assembled. The original CSV produced
the exact packaged dictionary and all three data hashes matched. The new
device scenarios were compiled only. The real provider, timing and visual
checks still need preview testing on the submitted version.

## Follow-up checks

Keep a whole-sentence reference out of row-level word-link requests, even for
a target without a word tagger. Resolve window updates with one complete
TranslationUpgrades object, including correction priority and the reference
policy. Check the same resolver during a seek while a translation is pending
in the combined playback branch. Retain both mixed-script prefix regressions.

## Stable references and incomplete phrases

Within a sentence keep the reference at the last visible row when below,
or at the first when above. Preserve neighboring identical sentences as
separate occurrences. Check that the English overlay stays in place when
a reference appears or translation gains a line on common phone screens.
Keep long translations accessible. Do not pin English across a change
in its own line count or force a fixed box height.

Discourage cuts inside a possessive, an open preposition or a short subject
with its copula. Under the same guard in the planner and output validator,
allow a last group up to 6,250 ms only when the subject is closely attached
and the remaining tail fits six seconds. Preserve word records, strong
pauses and completed sentences. Check natural English sense groups and the
other format paths independently. Cover both language orders, clipped
windows and on-device coordinates with synthetic material.
