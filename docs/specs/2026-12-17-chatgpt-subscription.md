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

- [ ] Real plan translation works without an API key, cache hit or Google result.
- [ ] Account switching and logout isolate requests and prevent stale writes.
- [ ] An application limit stops AI requests and keeps subtitle fallback working.
- [ ] Existing providers, defaults, pacing and sensitive action checks still pass.

## Validation plan

| Check | Expected result | Environment |
| --- | --- | --- |
| Unit tests | Reject invalid callbacks, tokens, incomplete streams and stale sessions | JVM |
| Android CI | Format, complexity, lint, tests and both debug APKs pass | Gradle |
| Manual | Browser consent, model choice, sample subtitles, logout and recovery | Android 15 emulator |

## Release intent

`release:patch` (no label). The provider changes the APK.

## Results

- The first checkpoint adds the loopback authorization flow, ID token validation,
  plan scope checks and model discovery. The UI used to exercise these on Android
  is local to the test build. No provider is enabled in the normal build yet.
- Eleven JVM tests cover the authorization, callback, identity and catalog paths.
  The exchange test uses a local signing fixture and an intercepted HTTP client.
- Android 15 opened the external browser. An on-device fixture passed the
  short timeout and loopback callback checks. Real account consent, model access,
  translation, plan usage and end-to-end playback are still unverified.
