# README: one live captions picture

## Status

Implemented

## Context & goals

- Problem / trigger: the owner asked (2026-12-17) to remove the second live captions screenshot from the README, because one is enough.
- Goals: the README's "DualSub real-time Livestream" section shows one picture.
- Non-goals: the website's tour and the image files stay as they are, because the site still uses both pictures.

## User-visible behavior & invariants

- Before: the README showed two live captions shots side by side (Marine Le Pen lines, and the Brexit lines).
- After: only the first one (`site/images/tour-live-captions.webp`, colored playing words) stays.
- No APK change.

## Plan

1. Remove the `tour-live-captions-earlier.webp` image line from README.md.

## Acceptance criteria

- [x] The README section has one picture, and its alt text is unchanged.
- [x] `python3 tools/build_site.py --check` and the tool tests pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | Cloud |
| CI / device tests | PR checks green | GitHub |
| Manual / live YouTube | Not needed: README only | |

## Release intent

`release:skip`: README only, cannot change the APK.
