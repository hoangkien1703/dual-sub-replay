# Recover unchanged Google translations

A single caption can fill several problem report entries as Google addresses repeat the source text.

## Plan and acceptance criteria

Keep filtering unchanged foreign script from batches, probes and caches. When a single line comes back unchanged, use automatic source detection on the next existing address attempt. Keep the same request limit and cache successful translations under the original language pair. If retries fail, return null for the existing fallback and log one generic problem without text. Recovered lines should leave no echo warning.

## Release and validation

Include in the next Android release. Exercise recovery, exhausted addresses and cache behavior with offline GoogleWebTranslatorTest fixtures. The report lacks the original line and language pair, so the exact device case remains unverified.

Both new regression tests failed on the original translator. All 41 translator tests passed after the fix in a standalone JVM run with Android preferences, build settings and unrelated app dependencies stubbed. Ktlint passed on both Kotlin files. Gradle could not retrieve its toolchain locally.

## Follow-up from the full report

Release builds also logged obfuscated exception names for failed caption downloads. Replace those names with fixed categories based on the exception and its causes. Verify that missing tracks, timeouts and unknown errors stay distinguishable without including exception text. This changes future reports only and ships with the same patch.

All 48 GoogleWebTranslatorTest and ProblemLogTest cases passed in the standalone JVM harness. Ktlint found the same eight existing AppViewModel issues before and after the change.
