# Cinematic Play welcome (C1)

People could overlook sync because the guest action looked like the only way to start. Put Continue with Google first and keep Continue as guest one tap away. Show the merge terms before launching Credential Manager.

## Plan and acceptance

- Keep the existing cold start, weekly hop and animation preferences. Reveal a bundled illustration of a whale swimming among the stars, 96 dp brand tile, short benefit and Google button in the configured Play welcome only. No network image or video player.
- Keep the logo visible through consent, cancellation, errors and the move into language setup. Transfer the settled logo to the greeting and expand it into the first subtitle example. Respect system motion settings and allow scrolling on short screens. The guide keeps Skip and Next clear of the navigation bar, as the language setup already does (CI's 2026-12-21 motion capture showed Next half under a 3-button bar).
- Keep account entry elsewhere, local use, the sync limit and onboarding migration intact. GitHub and unconfigured Play keep their current flow. No provider configuration, storage migration, analytics or publishing.
- Verify translations, both build paths, guest and Google actions, theme contrast, larger text, cancellation and the two launch variants. Use offline fixtures for UI checks and reserve real account claims for a configured Play device.

## Release intent

Include in the next Play release after review and configured-device verification. No release action requested.

## Offline UI evidence

![Ocean and Light welcome screens, account consent, language setup and first subtitle example](2026-12-21-cinematic-play-welcome.webp)

Android Compose renders from a local API 35 Robolectric harness with a simulated account callback. Guest access, disclosure before sign-in, retry and the transition to the guide were exercised offline at 390 × 844 dp and 320 × 560 dp. A configured Play build on a real phone is still needed to check the account picker, cancellation, sync and the handoff from the system splash.
