# Google dictionary results for tapped words

## Status

Implemented

## Context and goals

[lion737's recordings](https://github.com/hoangkien1703/dual-sub-replay/discussions/81#discussioncomment-20905121)
show differences between Linami and Google Translate on Android. On December 30 all four
configured Google addresses gave the same English to Azerbaijani primary results. For
“cognitive”, Google also returned “idrak” as its sole dictionary entry and a translation
alternative. For “confidence”, none of these replies included “özünəinam”. Exact agreement
with a different Google client is outside our control.

## Behavior and plan

1. Route selected words in the player and Explore to Google's existing single-text address.
   Request translation, alternatives and dictionary together. Keep the optional extra
   meanings line off by default and reuse the reply when shown.
2. Prefer a sole, strongly scored dictionary entry only if Google also offers it as an
   alternative for this exact word. Keep the primary text for uncertain cases.
3. Separate cached word results from captions. Preserve the normal translation path for
   phrases, subtitle rows, unavailable lookups, disabled addresses and device translation.
   No new settings, services or changes to saved words.

## Acceptance criteria and validation

- Test the recorded examples with offline replies, including weak, missing and ambiguous entries.
- Verify one successful request, cache isolation in both directions, fallback, and unchanged
  batching and address choice. Run focused JVM tests and use Android CI for the full build.
- On a phone, compare the English words with Google Translate in Azerbaijani and try the
  extra meanings switch both ways.

## Release intent

Patch in the next release. The change reaches the APK.

## Results

Compared live Google replies for the four English words above and in the linked thread.
The PR tracks the focused JVM tests and Android CI. Phone verification remains open.
