# ChatGPT plan access for existing AI features

## Status

Approved for implementation by the contributor. Upstream acceptance is pending.

## Context & goals

Contributor request: use a personal ChatGPT plan without copying a key or using
a project server. [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81#discussioncomment-19355183)
deferred mobile sign-in. Test the [open-source flow](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)
on Android before proposing it upstream. Do not reuse the Codex CLI identity.

## User-visible behavior & invariants

Add an optional provider. Keep AI off by default and preserve other providers.
Use the external browser and a temporary device-only loopback listener. Require
explicit consent for automatic use. Keep credentials encrypted and local, out of
backups, logs and exports. Preserve pacing, action permissions and Google
translation fallback. Never switch to paid keys on a plan limit.

## Plan

1. Verify registration, callback, identity, granted scopes, models and a short
   streamed translation on Android. Stop if the official flow is unavailable.
2. Add session lifecycle and a Responses transport to the existing AI interfaces.
3. Exercise subtitles, breaks, word meanings, retranslation and assistant tools.
4. Localize settings, consent, error recovery and usage controls in all UI languages.
5. Verify regressions, privacy, Android behavior and release readiness.

## Acceptance criteria

- [x] Real plan translation works without an API key, cache hit or Google result.
- [x] Logout invalidates old transports and clears the session even if revocation fails.
- [ ] Verify account switching with two live accounts.
- [x] A simulated plan limit blocks new requests across restarts until retry.
- [ ] Exercise a real plan limit during playback.
- [x] Existing providers, defaults, pacing and sensitive action checks still pass.

## Validation plan

| Check | Expected result | Environment |
| --- | --- | --- |
| Unit tests | Reject invalid callbacks, tokens, incomplete streams and stale sessions | JVM |
| Android CI | Format, complexity, lint, tests and both debug APKs pass | Gradle |
| Manual | Browser consent, model choice, sample subtitles, logout and recovery | Android 15 emulator |

## Release intent

`release:patch` (no label). The provider changes the APK.

## Results

- Android 15 emulator, external Chrome tab, interactive account approval. The
  first callback reached the app but exchange timed out while backgrounded.
  The app now tells the user to close the tab and waits for the foreground
  before exchange. A local test activity exercised the real exchange, issuer
  signature, scopes, model catalog and Responses endpoint. The normal app
  reused that session after explicit consent and answered a sample question.
- A test-only activity used the production translation factory and GPT-6 Luna.
  Two invented English sentences produced Chinese rows in an empty in-memory
  translator. Sentence punctuation, a word meaning and a two-turn read-only
  function call succeeded. No test activity ships with the change.
- JVM tests cover malformed callbacks, identity, state, scopes, token rotation,
  missing consent, limit and retry, local logout on revocation failure,
  structured output, streamed text, incomplete replies and tool validation.
- No physical phone, live YouTube playback, real quota exhaustion, account
  billing measurements, live attachments or live web search. Translation-only
  fallback follows the selected mode. Gemini video input remains separate.
