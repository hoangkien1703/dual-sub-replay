# Google Play on the website and README

## Status

Implemented

## Context & goals

- Trigger: Linami went live on Google Play on 2026-12-31. The owner asked for the website and README to send people
  there.
- Goals: Google Play button first, GitHub download beside it, in every language; say what only the GitHub version has;
  explain how to move words between the two apps; remove "coming soon" and "become a tester".
- Non-goals: no app change, no other README rewrite, no release, no workflow change.

## User-visible behavior & invariants

- Both buttons show in the hero, the closing section and the guides. The phone download bar opens Google Play.
- A short "Which one should I get?" note explains both and Settings → Backup & sharing. It replaced the comparison
  table on 2027-01-01 (owner: the table made the Play version less attractive).
- The lyrics guide keeps GitHub first, because the Play version has no synced lyrics.
- The Play version has Explore's YouTube shelves since 2.0.0. Never say on public pages that it has Explore's web
  browser, videos saved on the phone, mods, lyrics, AI help, screen-off playback or TV.
- The Play button is Google's official badge in the page's language, unaltered (rules: `docs/agents/ui-rules.md`, README).

## Plan

1. Strings in `tools/site_i18n` and `tools/site_guides`, template in `tools/build_site.py`, hand-kept EN/VI guides.
2. README buttons, install steps, comparison table, FAQ.
3. Promotion docs and `docs/agents/ui-rules.md`.

## Acceptance criteria

- [x] The Play link comes before the APK link on all 13 homepages (test).
- [x] No page links to the tester discussion (test).
- [x] Structured data matches the visible FAQ (test).
- [x] Each page shows the badge of its own language and Google's trademark line (test).
- [x] After the merge: the live site shows both buttons and the Play link opens Linami.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Site build | `python3 tools/build_site.py --check` | local, CI |
| Tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | local, CI |
| SEO | `python3 tools/seo_check.py` | local |
| Look | Built pages at 1366×768 and 390×844, four languages | Chromium |

## Release intent

`release:skip`: website and docs only.

## Results (fill after implementation)

- Implementation & deviations: the first version (PR 627) used our own text buttons; the owner then downloaded Google's
  badge in all 13 languages and it replaced them.
- Validation: all local checks above passed; the first version was checked live on 2026-12-31.
