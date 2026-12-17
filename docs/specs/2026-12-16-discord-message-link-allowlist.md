# Allow official Discord invite in signed mailbox messages

## Status

Implemented

## Context & goals

- Problem / trigger: signed mailbox messages (`data/RemoteMessages.kt` and `tools/messages.py`) currently allow links only to the GitHub repository, the project website, Google Play, and the testers Google Group. While PR #446 announces the Discord server to existing installed versions via `https://hoangkien1703.github.io/dual-sub-replay/discord/`, the owner also wants future releases to accept the official Discord invite directly (`https://discord.gg/qgcYvwvEw6`) for one-tap opening in future messages.
- Goals:
  - Allow the exact official invite URL `https://discord.gg/qgcYvwvEw6` in `isAllowedMessageLink` (`app/src/main/java/com/kienhoang/dualsubreplay/data/RemoteMessages.kt`) and `allowed_link` (`tools/messages.py`).
  - Keep all other `discord.gg` paths, query strings, fragments, non-HTTPS schemes, and ports rejected so the allowlist stays pinned strictly to our official server.
  - Cover both positive and negative cases in Kotlin unit tests and Python tool tests, and update `remote-config/README.md`.
- Non-goals:
  - Changing the existing `discord-2026` announcement link (existing installed builds still need the website redirect).
  - Allowing arbitrary `discord.gg/*` or `discord.com/*` URLs.

## User-visible behavior & invariants

- Behavior before / after:
  - Before: any signed mailbox message linking directly to `https://discord.gg/qgcYvwvEw6` is dropped by `parseRemoteMessage` and rejected by `tools/messages.py check`.
  - After: future app builds accept `https://discord.gg/qgcYvwvEw6` as a mailbox button link (opening directly in Discord/browser via `openExternalPage`), while rejecting every other `discord.gg` invite or modified URL.
- Relevant invariants (`docs/project/areas/updates-and-reports.md`):
  - `isAllowedMessageLink` allows only HTTPS URLs, no custom port, no userinfo, pinned strictly to the project's own pages and official Discord invite.
  - `tools/messages.py` mirrors `data/RemoteMessages.kt` exactly.

## Plan

1. Add `discord.gg` exact-invite matching (`path == "/qgcYvwvEw6"`, no query or fragment) in `app/src/main/java/com/kienhoang/dualsubreplay/data/RemoteMessages.kt`.
2. Mirror the exact check in `tools/messages.py` (`allowed_link`).
3. Add positive and negative unit tests in `app/src/test/java/com/kienhoang/dualsubreplay/data/RemoteMessagesTest.kt` and `tools/tests/test_messages.py`.
4. Document the allowed official Discord invite in `remote-config/README.md`.

## Acceptance criteria

- [x] `isAllowedMessageLink("https://discord.gg/qgcYvwvEw6")` returns `true`, while `http://discord.gg/qgcYvwvEw6`, other invite codes, extra path segments, query strings, and fragments return `false`.
- [x] `tools/messages.py` `allowed_link` matches the exact same rule.
- [ ] Targeted Kotlin unit tests (`RemoteMessagesTest`), formatting/complexity checks, and Python tool tests (`test_messages.py` and full `tools/tests`) pass. *(Python tool tests passed locally; Gradle checks run in PR CI because the VM sandbox cannot reach Gradle/Maven plugin repositories.)*
- [x] `remote-config/README.md` documents the official Discord invite in the allowed links list.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `./gradlew formatCheck complexityCheck testDebugUnitTest --tests "com.kienhoang.dualsubreplay.data.RemoteMessagesTest"` and `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` | Local & CI |
| CI / device tests | Full Android CI (`verify-build`, `managed-device-tests`) on PR head | CI |
| Manual | Preview APK installs cleanly; no UI change to inspect | Owner |

## Release intent

`release:patch` (no label) — changes `app/src/main/java/com/kienhoang/dualsubreplay/data/RemoteMessages.kt`, which reaches the APK in the next release.

## Results (fill after implementation)

- Implementation & deviations: Updated `isAllowedMessageLink` in `RemoteMessages.kt`, mirrored it in `tools/messages.py`, added positive/negative assertions in `RemoteMessagesTest.kt` and `tools/tests/test_messages.py`, and updated `remote-config/README.md`. No deviations.
- Validation (passed / failed / not run):
  - Passed locally: `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` (244 tests, OK).
  - Not run locally: `./gradlew formatCheck complexityCheck testDebugUnitTest --tests "com.kienhoang.dualsubreplay.data.RemoteMessagesTest"` (failed plugin resolution in VM sandbox — `org.jetbrains.kotlin.plugin.compose:2.4.21` unreachable from VM; delegated to PR Android CI).
  - Pending: PR Android CI (`verify-build`, `managed-device-tests`).
