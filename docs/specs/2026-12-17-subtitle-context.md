# Keep AI subtitle context within one playback session

Contributor request. Switching videos can send the previous video's last
sentences as context when the provider, model and language pair stay the same.

## Plan and acceptance

Use the model instance created for each online playback session to scope
the existing four-sentence history. Keep the translation cache shared.
Verify from fake outgoing requests that a second session starts empty,
then carries its own context. Check that a cached translation still costs
no request. No new setting, request path, prompt or change to pacing.

Release intent is a patch in the next regular release. No version change.

The regression test failed on main with one previous-session sentence
instead of zero. It passed after the fix. Local JDK 21 checks passed for
format, complexity, debug unit tests (2,093 passed, one exam skipped),
debug lint and both debug APK builds. No live service or device test.
