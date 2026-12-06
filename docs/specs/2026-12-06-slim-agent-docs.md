# Slim AGENTS.md and split technical context by area

## Status

Implemented — local documentation, link/anchor, and `tools/tests` checks passed; PR CI
(`verify-build`, `managed-device-tests`) and Opus/owner review pending on the PR.

## Context / problem

1. `AGENTS.md` has grown to 34,915 bytes (219 lines). Coding agents inject `AGENTS.md`
   into every turn's system prompt, and Google Antigravity's harness silently truncates
   it at ~23.9 KB (`<truncated 11014 bytes>`), cutting off the bottom rules—including
   the Claude/Antigravity teamwork section added in PR #318 and all outside-contributor
   and PR-safety rules.
2. `docs/project/tech-stack.md` has grown to 66,437 bytes (320 lines). `AGENTS.md` step 1
   directs agents to read `tech-stack.md` before significant work, adding ~16.5k tokens
   to the conversation context even when a task touches only one subsystem.

## Goals

- Reduce `AGENTS.md` below 18 KB (comfortably below the ~24 KB truncation limit, with
  ~6+ KB headroom) while keeping every core workflow, PR, safety, architecture, UI,
  testing, and Claude/Antigravity teamwork rule loaded on every turn.
- Split `docs/project/tech-stack.md` into a compact index (~7–8 KB) plus focused per-area
  files under `docs/project/areas/` so agents load only the area(s) they touch.
- Preserve every existing rule, invariant, owner decision, file path, and anchor link
  (no rule deleted or weakened; historical spec anchors remain valid).
- Keep outside-PR review flagging intact by flagging `docs/agents/*` in
  `tools/pr_review_flags.py` alongside `AGENTS.md`.

## Non-goals

- Changing any product, architecture, security, release, or review policy.
- Changing any Android app, browser extension, or website code.
- Rewriting historical specs in `docs/specs/`.

## User-visible behavior

No UI or APK change. Coding agents start conversations with substantially less prompt
overhead and no silent truncation of `AGENTS.md`.

## Technical constraints / invariants

- Safety & outside-PR flagging: any agent-instruction doc moved out of `AGENTS.md` into
  `docs/agents/` must be matched by `AGENT_INSTRUCTIONS` in `tools/pr_review_flags.py`
  so `outside-pr-flags.yml` still flags outside PRs that touch it.
- Signing/Play/Discussions environment guardrails stay summarized in `AGENTS.md` with
  full details in `docs/releasing.md` and `docs/agents/maintainer-workflows.md`.
- Existing cross-references and Markdown anchors in `README.md`, `CONTRIBUTING.md`,
  `CONTRIBUTORS.md`, `docs/project/mission.md`, `docs/project/browser-extension.md`,
  `docs/releasing.md`, `docs/specs/README.md`, `docs/specs/TEMPLATE.md`, historical
  specs, and `.github/pull_request_template.md` must keep resolving.

## Proposed approach / plan

1. Move `AGENTS.md` specialized/conditional sections without losing any text or rules:
   - Merge missing Play signing/upload, ownership proof, and pinned-certificate details
     from `AGENTS.md` into `docs/releasing.md` (eliminating duplication).
   - Create `docs/agents/maintainer-workflows.md` for GitHub Discussions
     (`discussion-post.yml`, `play-testers.yml`) and `Crediting contributors`.
   - Create `docs/agents/outside-contributors.md` for `Agents working for an outside
     contributor` and detailed outside-PR review rules (`outside-pr-flags.yml`,
     outside `AGENTS.md` edit scope, `Allow edits by maintainers`).
   - Move the `Browser extension` commands and rules from `AGENTS.md` into
     `docs/project/browser-extension.md`.
   - Slim `AGENTS.md` to keep every universal rule + short stub headings/pointers under
     moved section titles so existing anchors (`#browser-extension`,
     `#crediting-contributors`, `#agents-working-for-an-outside-contributor`) keep
     working, and update step 1 to read only touched `docs/project/areas/*.md` files.
2. Split `docs/project/tech-stack.md` into:
   - A compact `docs/project/tech-stack.md` keeping `## Stack and authoritative
     configuration`, `## Architecture invariants` (index with all 12 existing `###`
     headings pointing to `areas/*.md` so every historical spec anchor still resolves),
     and `## Validation and delivery boundaries`.
   - Focused per-area files under `docs/project/areas/` combining each area's
     `Component boundaries` and `Architecture invariants` verbatim:
     `player.md`, `captions.md`, `translation.md`, `ai.md`, `interface-languages.md`,
     `learner-languages.md`, `study-tools-and-anki.md`, `updates-and-reports.md`,
     `ads-and-sponsors.md`, `settings-and-first-launch.md`, and `releases.md`.
3. Update `tools/pr_review_flags.py` and `tools/tests/test_pr_review_flags.py` to flag
   `docs/agents/*` as agent instructions.
4. Update `docs/specs/README.md` step 1 to match the area-scoped reading instruction.

## Acceptance criteria

- [x] `AGENTS.md` is under 18,000 bytes (17,994 bytes, down from 34,915 bytes) and
      contains the full `The owner's two agents: Claude and Antigravity` section plus
      all universal rules.
- [x] `docs/project/tech-stack.md` is under 9,000 bytes (8,106 bytes, down from 66,437
      bytes) and every area's full component boundaries and invariants live under
      `docs/project/areas/`.
- [x] Every relative Markdown file link and heading anchor across modified/new docs and
      existing references to `AGENTS.md#*` and `tech-stack.md#*` resolves (261 links
      checked across 23 files, 0 errors).
- [x] `tools/pr_review_flags.py` flags `docs/agents/*` under agent instructions, covered
      by `tools/tests/test_pr_review_flags.py`, and all 110 `tools/tests` unit tests pass.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — all tests pass | Local Linux VM + PR CI |
| Documentation/process | Automated link/anchor check across modified/new docs and repo references to `AGENTS.md#` / `tech-stack.md#`; byte-size check on `AGENTS.md` and `tech-stack.md` | Local Linux VM |
| Android lint/build | Not run locally (no APK/Kotlin/Gradle changes); verified by PR CI | PR CI (`verify-build`, `managed-device-tests`) |
| Managed-device/emulator | Not applicable to docs/tool-only change (still runs in PR CI) | PR CI |
| Physical-device/manual | Not applicable — no APK change | N/A |
| Live YouTube | Not applicable — no APK change | N/A |

## Risks / edge cases

- Risk of accidentally omitting a specific constraint, owner date, secret name, or
  pinned certificate fingerprint while condensing `AGENTS.md`. Mitigated by moving
  details verbatim to target docs and diff-auditing every removed line against its
  destination.
- Risk of breaking relative links when moving text from `docs/project/tech-stack.md`
  one folder deeper into `docs/project/areas/*.md` (`../specs/...` becomes
  `../../specs/...`, `../../app/...` becomes `../../../app/...`). Mitigated by running
  an automated link-and-anchor verifier across all files.

## Release intent

`release:skip` — only documentation, `AGENTS.md`, `tools/pr_review_flags.py`, and
`tools/tests/test_pr_review_flags.py` change; no file affecting the shipped APK changes
(standing owner decision).

## Implementation result

- `AGENTS.md`: 34,915 → 17,994 bytes (-48.5%, ~5.9 KB below Antigravity's ~23.9 KB
  truncation limit). Kept all core workflow, PR, signing/environment guardrails,
  architecture, default-settings, UI, testing, and Claude/Antigravity teamwork rules;
  kept short stub headings for `#crediting-contributors`, `#browser-extension`, and
  `#agents-working-for-an-outside-contributor` so existing links stay valid.
- Moved specialized sections verbatim:
  - Play upload/signing secret names, pinned upload cert (`4b872d93…219328`), service
    account, ownership-proof `environment: release` rule, and preview artifact/job
    constraints → `docs/releasing.md`.
  - GitHub Discussions (`discussion-post.yml`, `play-testers.yml`) and `Crediting
    contributors` → `docs/agents/maintainer-workflows.md`.
  - `Agents working for an outside contributor` and detailed outside-PR review rules →
    `docs/agents/outside-contributors.md`.
  - `Browser extension` commands and rules → `docs/project/browser-extension.md`.
- Split `docs/project/tech-stack.md` (66,437 → 8,106 bytes, -87.8%) into a compact index
  preserving all 12 `###` headings under `## Architecture invariants`, backed by 11
  focused files under `docs/project/areas/` (`player.md`, `captions.md`,
  `translation.md`, `ai.md`, `interface-languages.md`, `learner-languages.md`,
  `study-tools-and-anki.md`, `updates-and-reports.md`, `ads-and-sponsors.md`,
  `settings-and-first-launch.md`, `releases.md`).
- Updated `docs/specs/README.md` step 1 to read only touched `docs/project/areas/` files.
- Updated `tools/pr_review_flags.py` (`AGENT_INSTRUCTIONS`) and
  `tools/tests/test_pr_review_flags.py` to flag `docs/agents/*` in outside PRs.

## Validation result

- **Passed:** `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — 110 tests
  ran, all OK (including `test_agent_instruction_files_are_flagged` with
  `docs/agents/outside-contributors.md`).
- **Passed:** Automated Markdown link and GitHub heading-anchor verification across 23
  modified/new/referencing files — 261 links checked, 0 errors. All historical
  `tech-stack.md#*` anchors resolve; all active `AGENTS.md#*` anchors resolve (only 4
  pre-existing October 2026 specs still reference the previously renamed
  `#architecture-invariants*` headings).
- **Passed:** Byte-size checks (`AGENTS.md` = 17,994 B; `docs/project/tech-stack.md` =
  8,106 B).
- **Not run locally / delegated to PR CI:** Android Gradle build, lint, and
  managed-device tests (no APK, Kotlin, or Gradle files modified; PR CI still runs
  both `verify-build` and `managed-device-tests`).
- **Not applicable:** Physical-device and live-YouTube testing (docs/tool-only change).
