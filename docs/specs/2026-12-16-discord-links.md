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
- App (owner pick "A, icon row", 2026-12-16, after the text list felt crowded): the drawer's bottom is a bar pinned
  outside the scrolling part, so it stays in view with ten tabs open. It holds Discord, GitHub and Report a problem as
  three 40 dp round icons in 48 dp tap areas, named for TalkBack and in a long-press tooltip ("Join our Discord",
  "See the GitHub repo", "Report a problem"). A hairline shows above the bar only while menu items scroll under it.
  The slim Pro button planned for after the Play Store launch goes in this bar later.
- Check for updates stays in the scrolling part, right above the bar when the menu is short.
- Device language leaves the menu (owner ask 2026-12-16: rarely used, but must be easy to find). It becomes Settings >
  App > App language, after Beta and before About and Backup ("near the last in App", not the first row). Its line
  shows the language in use (Device language or the language's own name); the section lists Device language and the
  9 languages as radio rows. Android's per-app language setting still works (`AppLanguageSettings`), Search settings
  finds it, and the AI guide has an `app_language` topic.
- Privacy policy and Open-source licenses move to a new Settings > App > About section (both builds), which Search
  settings finds, and the AI guide has an `about` topic.
- No tracking, no new script or iframe on the site; the badge is a plain image.

## Plan

1. Add `DISCORD_INVITE_URL` and the pinned link bar (`ui/DrawerFooter.kt` `DrawerLinkBar`, `ui/AppNavigation.kt`),
   with the Discord and GitHub marks (Simple Icons, CC0) and Material's feedback icon as vector drawables.
2. Add `MoreSettingsSection.APP_LANGUAGE` (`AppLanguageSettingsSection` in `ui/AppLanguagePicker.kt`) and
   remove the drawer's language button.
3. Add `MoreSettingsSection.ABOUT` (`ui/AboutSettings.kt`) with Privacy policy and the licences dialog.
4. Add the README badge and line, and the website header and footer links.
5. Record the pinned-bar rule in `docs/agents/ui-rules.md`.

## Acceptance criteria

- [x] The drawer's pinned bar shows the Discord, GitHub and Report a problem icons, each named, and the Discord icon
  opens the invite.
- [x] With ten tabs unfolded on a 360 x 560 dp screen the bar stays in view (`DrawerLinkBarUiTest`).
- [x] Settings > About opens the privacy policy and the licences.
- [x] The menu has no language button; Settings > App > App language shows the language in use and changes it
  (`AppLanguagePickerUiTest`, `SettingsSectionsTest`, `SettingsSummariesTest`).
- [x] Every site page with a footer links the invite; home pages also link it in the header.
- [x] README badge uses server ID `1582566285294702592` and links the invite.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `DrawerFooterLinksTest`, `SettingsSectionsTest`, `AiAssistantPromptTest`; `python3 -m unittest discover -s tools/tests` | CI |
| CI / device tests | `DrawerLinkBarUiTest`, `NavigationRecoveryUiTest`; UI screenshots of the drawer, ten tabs and the long-press name | CI |
| Manual | Open ten tabs, open the menu: the three icons stay at the bottom; tap Discord, Discord opens the invite; Settings > About opens both links; Settings > App language > Tiếng Việt switches the app | Owner's phone |

## Release intent

`release:patch`: the drawer link reaches the APK.
