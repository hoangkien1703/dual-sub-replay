# Discord links in README, website and app

## Status

Implemented

## Context & goals

- Problem / trigger: the owner made a Discord server, "DualSub Replay (DR)", for feedback, ideas and bug reports (2026-12-16) and asked for a Discord badge in the README and "Join our Discord" links.
- Goals: one permanent invite (`https://discord.gg/qgcYvwvEw6`, never expires, no use limit, lands in #general) linked from the README, the website and the app.
- Non-goals: posting release notes to #announcements by webhook (needs a repository secret and a workflow change, which are the owner's call).

## User-visible behavior & invariants

- README: a Discord badge in the top row showing how many people are online (shields.io reads the server widget, which is turned on), and a "Join our Discord" line under the download button.
- Website: "Discord" in the header next to GitHub (hidden on narrow screens like Features and FAQ) and in every footer next to "Report a problem".
- App: "Join our Discord" in the drawer footer under "Report a problem", in all 9 interface languages, in both the GitHub and Play builds.
- No tracking, no new script or iframe on the site; the badge is a plain image.

## Plan

1. Add `DISCORD_INVITE_URL` and the drawer link (`ui/DrawerFooter.kt`, `navigation_discord` strings).
2. Add the README badge and line, and the website header and footer links.

## Acceptance criteria

- [x] The drawer shows "Join our Discord" and opens the invite.
- [x] Every site page with a footer links the invite; home pages also link it in the header.
- [x] README badge uses server ID `1582566285294702592` and links the invite.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `DrawerFooterLinksTest`; `python3 -m unittest discover -s tools/tests` | CI |
| CI / device tests | UI screenshots of the drawer | CI |
| Manual | Open the drawer, tap Join our Discord, Discord opens the invite | Owner's phone |

## Release intent

`release:patch`: the drawer link reaches the APK.
