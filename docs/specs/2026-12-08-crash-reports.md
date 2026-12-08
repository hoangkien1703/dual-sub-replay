# Crash reports the person sends (2026-12-08)

## Status

Implemented (owner said yes to crash reporting on 2026-12-08 and let Claude pick the option and merge once every check passes). Option picked: a built-in crash catcher with no library, no server and no automatic upload, plus Google Play's own Android vitals for the Play build.

## Context / problem

The app ships often, and most people who hit a crash never report it. We only hear about crashes from Discussion comments or the help inbox, usually without the place in the code. Menu → Report a problem already exists ([updates and reports](../project/areas/updates-and-reports.md)), but it lists failed steps only, not crashes or freezes.

## Options compared

| Option | Cost | Privacy / repo rules | Verdict |
| --- | --- | --- | --- |
| **Built-in catcher + Report a problem** (picked) | Free, no library | Nothing leaves the phone unless the person sends it; fits "no tracking" and "nothing uploads by itself" | Picked |
| Google Play Android vitals | Free, no code | Collected by Google from Play users who share usage and diagnostics; Play build only | Use as well (already on) |
| ACRA | Free library | Same as the pick when it sends by email; its HTTP sender needs a server we would run | Same result, more APK code |
| Sentry (free Developer plan) | Free with a monthly event cap | Uploads automatically to a third party; README/PRIVACY "no tracking" would change | Not now |
| Firebase Crashlytics | Free | Adds Firebase + Google Play services and automatic upload | No |

If too few people send reports, an opt-in automatic sender can be reconsidered later; it would need the owner's decision, a privacy policy change and a server choice.

## Goals

- When the app crashes, it saves where in the code it happened (error names, safe messages, stack frames) in its cache folder, then lets Android close it as usual.
- On Android 11+, the next start also reads Android's own record of how the app last closed: a freeze (ANR) adds the main thread's stack, a native crash adds its signal.
- The next time the app opens, one card at the bottom says "DualSub Replay closed unexpectedly last time." (or "stopped responding") with **Not now** and **Send report**. It shows once per crash and never over a playing video.
- Send report opens Report a problem with the crash in it; the person sends it by email or GitHub as before. Report a problem from the menu includes the last crash for 7 days.

## Non-goals

- Any automatic upload, server, account or third-party SDK.
- A settings switch: nothing is sent without a tap, so there is nothing to turn off.
- Native tombstones (protobuf) and crashes of WebView's own renderer process (handled by `onRenderProcessGone`).

## Technical constraints / invariants

- Repo rule: "Problem reports are sent by the person; nothing uploads by itself" (AGENTS.md). No new permission.
- No personal data in a report: thread names are left out (a network thread's name can hold an address); a message is kept only for errors whose text is the library's own wording (index, state, argument, null, cast…), with addresses and quoted text removed and 160 characters at most; JSON, number and I/O errors keep only their name. The ANR part keeps only the main thread's stack lines. The person still reads and can change everything before sending.
- Strings in all 9 interface languages; no hint text (owner rule 2026-11-27).
- Old exits are not reported: the first start with this version only sets the starting time.

## Implementation

- `data/CrashReports.kt`: pure, tested functions `crashMessage`, `crashDetails`, `anrMainThread`, `encodeCrash`/`decodeCrash`, `crashIsRecent`; `CrashReports` object installs the default uncaught-exception handler (writes `cache/crash-report/pending.txt` synchronously, then hands over to the previous handler), reads Android's `ApplicationExitInfo` on Android 11+, and exposes `pending` (card) and `last` (report).
- `MainActivity.onCreate` installs it first.
- `data/ProblemLog.kt`: `problemReport` puts the last crash between the phone line and the recent problems; GitHub's address still drops the oldest problems first.
- `ui/AppNotices.kt`: crash card in `AppNoticesHost`; Report a problem reads `CrashReports.last`. Report a problem's intro says it also lists where the app last crashed.
- `PRIVACY.md`, site privacy page, [updates and reports area](../project/areas/updates-and-reports.md).

## Acceptance criteria

- [ ] Unit tests (`CrashReportsTest`, `ProblemLogTest`) pass.
- [ ] `formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest` pass (PR CI).
- [ ] Device test shows the crash card, Send report opens Report a problem with the crash, Not now hides it; screenshots `crash-notice` and `report-a-problem-crash` (PR CI).
- [ ] Real crash on a phone shows the card on the next start (owner, preview APK; not testable without a crash, so unverified).

## Release intent

Reaches the APK (no label; ships in the next release the owner starts). Owner allowed merging once every check passes (2026-12-08).
