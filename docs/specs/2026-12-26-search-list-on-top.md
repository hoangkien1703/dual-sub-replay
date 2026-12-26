# Search list above YouTube's "All / Related" bar

## Status

Approved for implementation (owner report 2026-12-26)

## Context & goals

- Problem / trigger: open search from a video page that is scrolled down, and YouTube's "All / Related / For you" bar
  stays on top of the list of searches. The owner sees the same in Chrome.
- Goals: nothing covers the search list; the bar is back once search closes.
- Non-goals: hiding the bar, or changing the home page, search results or the normal video page.

## What is known

- It is YouTube's own bug, also seen in a plain browser with none of our scripts. The search list sits in the page's
  header (layer 4) and the bar has layer 20, so the whole list is under the bar.
- YouTube's styles do give an open search layer 21 (`#header-bar[is-searching]`), but the page no longer sets
  `is-searching`. It does set `data-mode="searching"` on `.mobile-topbar-header`, also after the keyboard closes.

## User-visible behavior & invariants

- While search is open the header gets YouTube's own layer 21. One CSS rule, so no flash and no timer.
- Nothing of YouTube's is hidden or moved. Once YouTube fixes its bug the rule changes nothing.
- If YouTube renames these parts, or the phone's WebView is too old for `:has()`, the page is as YouTube sends it.
- Both builds: the rule only repairs the order YouTube meant, and hides nothing.

## Plan

`WEB_SEARCH_ON_TOP_SCRIPT` (`ui/SearchListOnTop.kt`) adds the rule at document start and again when a page finishes.

## Acceptance criteria

- [ ] With search open, the list is above the bar; with search closed, the bar and the header's layer are as before.
- [ ] On the owner's phone: play a video, scroll down until the bar shows, tap search. Nothing covers the list.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `SearchListOnTopTest` | CI |
| CI / device tests | `SearchListOnTopWebViewTest` (made-up page with YouTube's names and layers) | CI emulator |
| Manual / live YouTube | Video page scrolled down, then search, then back | Owner's phone |

## Release intent

`release:patch` (reaches the APK, no label): a bug fix.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: on the live signed-out page (2026-12-26) with a made-up bar in YouTube's own element and styles, the bar
  covered the list, the rule put the list on top, and closing search brought the bar back. Owner's phone: not run yet.
