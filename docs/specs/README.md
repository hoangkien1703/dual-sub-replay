# Feature specs

A spec records the problem, intended behavior, constraints, acceptance criteria,
release intent, and validation evidence for one coherent change. Keep ordinary specs
short; put the implementation plan in the same file and link existing explanations.

## Document map

| Location | Purpose |
| --- | --- |
| [AGENTS.md](../../AGENTS.md) | Operational instructions shared by coding agents and contributors |
| [docs/project/mission.md](../project/mission.md) | Stable product intent |
| [docs/project/tech-stack.md](../project/tech-stack.md) | Technical context and architecture boundaries |
| [ROADMAP.md](../../ROADMAP.md) | Single directional roadmap |
| `docs/specs/YYYY-MM-DD-short-change-name.md` | Active or recent change's behavior, plan, release intent, criteria and results |
| `docs/specs/archive/` | Older shipped specs kept for historical record (skip during normal agent reads unless tracing past rationale) |

## When to write one

Create or update a spec before implementation for new user-facing features,
significant bug fixes, architecture or multi-component behavior changes, risky
WebView/caption/playback work, persistence/migrations, CI/CD or release changes,
and performance work with measurable targets.

Typos, tiny documentation edits, and obvious small fixes without architectural impact
do not need a full spec. State `Not required — <reason>` in the PR and give brief,
checkable acceptance criteria. Risk and behavior matter more than line count.

## Start and lifecycle

1. Read what [AGENTS.md](../../AGENTS.md#token-efficient-reading--workflow) step 1 lists for your
   change, plus related specs and source/tests. For a new feature, also check that it fits the
   [mission](../project/mission.md) and [ROADMAP.md](../../ROADMAP.md).
   Repository documentation carries stable intent; chat history alone is insufficient.
2. Copy [TEMPLATE.md](TEMPLATE.md) to `YYYY-MM-DD-short-change-name.md` using the creation
   date and a lowercase kebab-case name. Add a specific suffix if that name already
   exists. Update a relevant active spec rather than duplicating it.
3. Define behavior, acceptance criteria, validation, release intent, and the small
   implementation plan before coding. Revise these when investigation changes scope.
4. Implement the smallest coherent solution, validate, and record actual results and
   deviations. Update lasting product/architecture/convention decisions in the relevant
   permanent docs in the same PR.
5. Link the spec in the PR. Apply/verify release metadata, report CI/preview status,
   and leave the merge to the owner, except PRs that
   [owner-preferences.md](../agents/owner-preferences.md#releases-and-merging) lets the owner's
   agents merge. Merging releases nothing.

Lifecycle: idea → feature spec (including plan and release intent) → focused branch →
implementation → tests/validation → PR → green final-head CI and preview review →
merge → waits on `main` in the *Next release* draft → official release when the owner
decides. Put spec changes on the feature branch too; an already-active focused
branch can be used while drafting. Feedback can return work to earlier stages.

| Status | Meaning |
| --- | --- |
| Draft | Scope or material decisions are still unresolved. |
| Approved for implementation | Existing owner authorization covers this scope; note that authorization. This does not grant merge/publication permission. |
| Implemented | Code/docs are written; list incomplete validation explicitly. |
| Validated | Required acceptance checks have evidence; optional/unavailable checks remain clearly identified. |
| Superseded | Retain the record and link its replacement and reason. |

A request to implement an agreed change already authorizes that implementation. Do not
add an approval round just to move a status, or invent owner approval. Ask only when a
material scope/product decision is unresolved. CI success does not approve a spec or PR.
Keep implemented specs as historical records; a new change should link the earlier
record rather than erase its evidence. There is no global implementation-plan file;
each significant change owns its plan and results in its feature spec. Existing
[QA records](../qa/issues-56-59/README.md) retain historical evidence and unresolved checks.

## Release intent is a decision, not automation

Merging a PR publishes nothing (owner decision 2026-12-08): official releases happen when the
owner decides, and ship everything merged since the last one
([releasing.md](../releasing.md#official-releases-only-when-we-decide)). A spec therefore records
only whether the change reaches the APK:

| Intent in spec | Actual PR metadata |
| --- | --- |
| `release:patch` | The change reaches the APK. No label needed (`release:patch` is the same) |
| `release:skip` | Single GitHub label `release:skip`: the APK cannot change; listed under *Website, docs and tools* |

Standing owner decision (2026-10-28, widening the 2026-10-04 docs-only and 2026-10-17
website rules): a PR gets `release:skip` without asking when the shipped APK cannot
change, that is, no changed file is in `app/src/main/**`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` or `gradle/**` (version catalog, wrapper).
Docs, site, promo media, workflows, release tools, `tools/**`, tests, `benchmark/**` and
lint/quality config all qualify. A change to any of those APK files keeps the patch default.
Add `security:critical` as well for a security fix, and suggest a release soon after it merges.

The version is chosen when the release is started (`patch` unless the owner asks for minor,
major or an exact version; [from v2.0.0](../releasing.md#version-numbers-from-v200) `minor` when it also
goes to Google Play), not by PR labels; `release:minor`, `release:major` and
`Release-Version:` lines no longer do anything. When an APK PR merges, say it will ship in
the next release (see the *Next release* draft) rather than promising a version number. Do not
manually edit `appVersionName` or `appVersionCode` in normal PRs.

## Evidence proportional to the change

Write exact commands/scenarios, expected results, and necessary environments before
implementation. Record pass/fail/not-run/not-applicable with reasons afterward. Unit,
lint/build, emulator/managed-device, physical-device, live YouTube, and performance
checks establish different things; offline fixtures cannot satisfy live validation.
For performance work include baseline, target, device/build, and repeatable measurement.
For docs-only work check links, consistency, and affected template behavior; do not
claim Android runtime validation. Existing PR CI still runs its configured checks.
