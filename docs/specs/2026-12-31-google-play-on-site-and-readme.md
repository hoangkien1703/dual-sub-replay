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
- A "Google Play or GitHub" section compares the two and explains Settings → Backup & sharing.
- The lyrics guide keeps GitHub first, because the Play version has no synced lyrics.
- Never say on public pages that the Play version has Explore, mods, lyrics, AI help, screen-off playback or TV.
- The Play button is our own. Google's official badge needs the owner to accept Google's terms before download.

## Plan

1. Strings in `tools/site_i18n` and `tools/site_guides`, template in `tools/build_site.py`, hand-kept EN/VI guides.
2. README buttons, install steps, comparison table, FAQ.
3. Promotion docs and `docs/agents/ui-rules.md`.

## Acceptance criteria

- [x] The Play link comes before the APK link on all 13 homepages (test).
- [x] No page links to the tester discussion (test).
- [x] Structured data matches the visible FAQ (test).
- [ ] After the merge: the live site shows both buttons and the Play link opens Linami.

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

- Implementation & deviations: text buttons instead of Google's badge (see above).
- Validation: all local checks above passed; live check waits for the merge.
