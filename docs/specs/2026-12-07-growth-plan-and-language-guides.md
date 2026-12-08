# Growth plan, README conversion, and Spanish/Chinese site guides (2026-12-07)

## Status

Implemented (owner request 2026-12-07: apply all recommendations except Obtainium — "we don't use Obtainium anymore, so remove it entirely"). Merge remains the owner's call (or eligible for agent merge once every check on the final head is green, per [owner preferences](../agents/owner-preferences.md#releases-and-merging)).

## Context / problem

Live repository metrics checked on 2026-12-07 show strong organic interest but high conversion friction and very few third-party mentions:

- 91 GitHub stars, 24 forks, 773 unique repo visitors (4,877 views) in the last 14 days (611 unique visitors on the repo overview; Google brings 193 uniques).
- Google Play closed test is at **8 of 12** testers (`testers.json`), 4 away from the 14-day public launch clock.
- AlternativeTo and Hacker News have no indexed listing yet, and the log in [outreach.md](../promotion/outreach.md) is empty.
- Draft messages in `docs/promotion/` still cite 59 translation languages instead of 102 and miss Spanish/German offline grammar, FSRS, Android TV, and the third subtitle line.
- [discoverability.md](../promotion/discoverability.md) still mentions Obtainium, which the project no longer uses.
- [README.md](../../README.md) places "How to install" above the demo GIF, so first-time visitors do not see the app in action immediately.
- `site/` has English and Vietnamese guides for English, German, and Japanese (`learn-english/`, `learn-german/`, `learn-japanese/`), but is missing guides for **Spanish** and **Chinese**, even though both have full offline grammar support in the app.
- The GitHub repository uses 17 of 20 topic slots.

## Goals

- Add a single actionable growth checklist at [docs/promotion/growth-plan.md](../promotion/growth-plan.md) covering pre-Play, `v2.0.0` Play launch, post-Play actions, Reddit/Play-policy guardrails, and honest growth metrics.
- Remove active Obtainium mentions and record the owner's "no Obtainium" decision in [owner-preferences.md](../agents/owner-preferences.md).
- Refresh [discoverability.md](../promotion/discoverability.md), [outreach.md](../promotion/outreach.md), [ai-recommendations.md](../promotion/ai-recommendations.md), and [launch-kit.md](../promotion/launch-kit.md) to reflect current features (102 languages, 5 offline grammar languages, FSRS, Android TV, third subtitle line) and add drafts for high-fit niches (`r/Anki`, `r/AndroidTV`, `r/German`, Vietnamese communities, short vertical video hooks).
- Reorder [README.md](../../README.md) so **See it in action** (demo GIF + video link) appears above **How to install**.
- Add `site/learn-spanish/`, `site/vi/learn-spanish/`, `site/learn-chinese/`, and `site/vi/learn-chinese/` guide pages following existing guide conventions, update `tools/build_site.py`, all 13 `tools/site_i18n/*.json` footers, existing guide footers, `site/sitemap.xml`, and `site/llms.txt`.
- Record ready-to-implement draft specs for the two optional APK follow-ups so they are not lost while open APK PR #337 is in review:
  - [Google Play In-App Review](2026-12-07-play-in-app-review.md)
  - [Shareable milestone image card](2026-12-07-shareable-milestone-card.md)
- Fill the 3 unused GitHub repository topic slots (`youtube-subtitles`, `android-tv`, `fsrs`, 17 → 20).

## Non-goals

- Changing the Android APK (`app/src/main/**`, `app/build.gradle.kts`, `gradle/**`). APK items stay in draft specs to follow the one-APK-PR-at-a-time preference while PR #337 is open.
- Adding Obtainium links or badges (explicitly excluded by owner on 2026-12-07). Historical dated non-goal bullets inside older specs (`2026-10-20-check-for-updates.md`, `2026-11-08-smaller-app-updates.md`) remain unchanged as dated records.
- Submitting posts, emails, AlternativeTo listings, or pull requests to external third-party repositories (owner must send those from their own account, and big launches wait for `v2.0.0` on Google Play).
- Submitting new URLs to Brave Search (captcha-protected; recorded in the PR and growth plan for manual post-merge submission).

## User-visible behavior

No app behavior changes. Repository visitors see the demo GIF above install steps. Website visitors gain localized guide pages for learning Spanish and Chinese with YouTube on Android (English and Vietnamese), linked from every footer, `sitemap.xml`, and `llms.txt`.

## Technical constraints / invariants

- Static site generation in `tools/build_site.py` must stay in sync with committed files (`python3 tools/build_site.py --check`).
- All site metadata, reciprocal `hreflang`, 13-language picker links, `MobileApplication` (no `aggregateRating`) and `FAQPage` JSON-LD (exact `<p>...</p>` answer text match), local links, and `sitemap.xml` invariants enforced by `tools/tests/test_site.py`.
- Keep the owner's verbatim lowercase mission sentence untouched in `README.md` and `tools/build_site.py` (`KIEN_NOTE`).
- Keep `README.md`'s `ALL-CONTRIBUTORS-BADGE` untouched (`tools/tests/test_contributors.py`).
- All claims about Spanish grammar (CEFR A1–C1, `ser`/`estar`, verb tense/mood/person, attached pronouns, `se`, `si`/`cuando`/`aunque`) and Chinese help (jieba word splitting, tone-marked pinyin, Simplified + Traditional characters, HSK 3.0 levels 1–6 and 7–9, offline hanzi strokes/Hán Việt/memory stories) match [learner-languages.md](../project/areas/learner-languages.md) and source files.

## Proposed approach / plan

1. Add this spec plus draft specs for Play In-App Review and the shareable milestone image card.
2. Add `docs/promotion/growth-plan.md`, update `discoverability.md` (dropping Obtainium), `outreach.md`, `ai-recommendations.md`, `launch-kit.md`, and note "no Obtainium" in `docs/agents/owner-preferences.md`.
3. Update `README.md` (demo GIF above install instructions, no Obtainium).
4. Add `site/learn-spanish/index.html`, `site/vi/learn-spanish/index.html`, `site/learn-chinese/index.html`, and `site/vi/learn-chinese/index.html`.
5. Add `"learn-spanish/"` and `"learn-chinese/"` to `GUIDE_SLUGS` in `tools/build_site.py`, add translated guide links to all 13 `tools/site_i18n/*.json` files and existing EN/VI guide footers, update `site/llms.txt`, and run `python3 tools/build_site.py`.
6. Run `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` and `node tools/promo-video/scripts/validate-links.mjs`.
7. Add the 3 GitHub repo topics (`youtube-subtitles`, `android-tv`, `fsrs`) via `gh repo edit`.

## Acceptance criteria

- [x] `docs/promotion/growth-plan.md` captures the phased checklist, warnings, metrics, and links to both APK draft specs and outreach drafts.
- [x] No active docs (`README.md`, `site/`, `docs/promotion/`) promote Obtainium; `docs/agents/owner-preferences.md` records the decision.
- [x] `outreach.md`, `ai-recommendations.md`, `launch-kit.md`, and `discoverability.md` cite accurate current facts (102 languages, 5 grammar languages, FSRS, Android TV, third subtitle line).
- [x] `README.md` displays **See it in action** above **How to install**.
- [x] `site/learn-spanish/`, `site/vi/learn-spanish/`, `site/learn-chinese/`, and `site/vi/learn-chinese/` pass all `tools/tests/test_site.py` checks (`build_site.py --check`, titles 10–65 chars, descriptions 70–160 chars, canonical, reciprocal hreflang, 13-language picker, exact FAQ JSON-LD, local links, sitemap, `llms.txt`).
- [x] All Python unit tests in `tools/tests/` pass.
- [x] Zero files inside APK-affecting paths are modified; PR carries `release:skip`.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — all pass | Local Linux VM + PR CI |
| Site generator check | `python3 tools/build_site.py --check` — exits 0 | Local Linux VM + PR CI |
| README links | `node tools/promo-video/scripts/validate-links.mjs` — all pass | Local Linux VM |
| Android lint/build | Not required locally (no APK/Kotlin files touched); PR CI runs as configured | PR CI |
| Managed-device/emulator | Not applicable (no APK change) | — |
| Physical-device/manual | Submit 4 new guide URLs to Brave Search after merge | Owner after merge |
| Live YouTube | Not applicable (no player change) | — |

## Risks / edge cases

- HTML entities or curly quotes inside FAQ JSON-LD vs `<p>...</p>` cause `test_structured_data_matches_visible_faq` to fail — verified by running `test_site.py`.
- Leaving out any of the 13 `tools/site_i18n/*.json` files or existing guide footers would cause inconsistent navigation across pages — updated together and regenerated via `tools/build_site.py`.

## Release intent

`release:skip` — no file in `app/src/main/**`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, or `gradle/**` changes, so the shipped APK cannot change.

## Implementation result

Implemented as planned, with one mid-task deviation per owner instruction: dropped the Obtainium link/badge recommendation completely, removed the old Obtainium reference in `docs/promotion/discoverability.md`, and added a standing "No Obtainium" line in `docs/agents/owner-preferences.md`.

Added the 3 remaining GitHub repository topics (`youtube-subtitles`, `android-tv`, `fsrs`) via `gh repo edit` (20/20 slots used). Kept the two APK follow-ups (`2026-12-07-play-in-app-review.md` and `2026-12-07-shareable-milestone-card.md`) as draft specs because APK PR #337 is currently open.

## Validation result

- `python3 tools/build_site.py` + `python3 tools/build_site.py --check` — PASS (`Updated 18 of 30 generated site files`, `--check` exits 0).
- `python3 -m unittest discover -s tools/tests -p 'test_*.py'` — PASS (124 tests, 0 failures).
- `node tools/promo-video/scripts/validate-links.mjs` — PASS (every external URL returned HTTP 200; all local paths exist).
- `gh repo edit` topic verification — PASS (`count: 20`).
- Physical device / live YouTube — not applicable (docs/site only).
- Post-merge manual step remaining: submit the 4 new guide URLs to Brave Search (`https://search.brave.com/submit-url`).
- PR CI status: tracked on the pull request opened from branch `antigravity/growth-plan-and-language-guides`.
