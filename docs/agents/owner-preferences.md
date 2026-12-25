# Owner preferences: how the owner likes to work

Written for the owner's own agents (Claude, Antigravity, Codex and Gemini) so they all work the same way. These are the
owner's standing decisions about product, workflow and communication. Hard repo rules live in
[AGENTS.md](../../AGENTS.md); where a topic is already there, this page links to it instead of repeating
it. When the owner says something different in a conversation, the newer words win: update this page in
the same PR or a small follow-up.

Outside contributors' agents skip this page (see
[outside-contributors.md](outside-contributors.md)).

## Product

- **The core features stay free.** Say it that way in public text, not "every feature stays free" or "free for
  everyone", because a paid plan may come later (owner, 2026-12-16 and 2026-12-20). Charge only for what costs the project money to run, such as
  servers or hosted AI, and only as an optional extra (owner, 2026-12-01). This covers companion apps
  under the DualSub name too; only a separate project with its own name may be a normal paid product
  (owner, 2026-12-10).
- **Grants and free credits are welcome.** The repo publishes [funding.json](../../funding.json) for
  FLOSS/fund. Keep its numbers (downloads, daily phones) roughly current when you update
  [user-estimates.md](../project/user-estimates.md) (owner, 2026-12-10).
- **Stable defaults, AI off.** A new user must be able to use the app without changing a setting or adding
  an AI key. Every AI setting is off by default. Details: [AGENTS.md "Hard guardrails"](../../AGENTS.md#hard-guardrails-never-break).
- **UI rules live in [ui-rules.md](ui-rules.md).** Every rule the owner agrees about how the app looks or behaves goes
  there in the same PR as the work (owner request 2026-12-16).
- **No explanatory hint text in the UI.** Don't add notes like "Both off: lines hide while the video plays.
  Tap a line to show it." Users can just try it, and such notes look unprofessional. Status lines appear
  only while something is happening (owner, 2026-11-27). A setting keeps its usual one-line description.
- **Simple for normal users.** Prefer features that work without setup, and keep the main screen simple and
  minimal.
- **Options in Settings, not extra buttons.** Prefer a setting over a new on-screen button. The AI
  assistant should be able to change settings too (owner, 2026-10-16).
- **Don't copy YouTube's player.** Don't add what YouTube's own player already has, such as a speed button
  (owner, 2026-11-12).
- **As few permission prompts as possible** (owner, 2026-10-20).
- **The Play build reads only what YouTube's own player loads** (owner, 2026-12-17, [spec](../specs/2026-12-17-play-page-captions-only.md)).
  The Google Play build never makes YouTube's proof-of-origin token (no BotGuard, `att/get` or `GenerateIT`) and
  never calls YouTube's private Innertube endpoints (`youtubei/v1/player`, `youtubei/v1/search`) or downloads the
  watch page from app code. It takes captions from the page: the player's own downloads, the track address the
  page lists (same-origin), and the transcript panel, as the Chrome extension does. New YouTube features for
  Play follow the same rule; code that breaks it lives in `app/src/github/java` and `tools/check_play_bundle.py`
  gets a marker for it.
- **No user tracking.** No analytics SDK, usage ping or install counter in the app. Estimate how many
  people use it from GitHub's release download counts instead:
  [user-estimates.md](../project/user-estimates.md) (owner, 2026-12-08).
- **The mission sentence** at the bottom of README and the site footer (English and Vietnamese pages) is the
  owner's own words. Keep it verbatim and lowercase; never polish, rewrite or translate it.

## Working style

- **Push back: the most important rule** (owner, 2026-12-22). Always recommend the better option and warn about real
  risks, even on the owner's own drafts. Rules: [AGENTS.md](../../AGENTS.md#most-important-rule-push-back-and-suggest-better).
- **"Discuss first."** When the owner asks to discuss first, propose a few options with a recommendation and
  wait for a pick before opening a PR.
- **One PR for work going on at the same time.** When several fixes are in progress together, ship them in
  one PR, so the owner tests one preview APK. One agent owns that PR; the others push their branch and hand
  it over (see the hand-off rules in [AGENTS.md](../../AGENTS.md#owners-agents-claude-antigravity-codex--gemini)).
  When several separate PRs wait for a phone test, run **Test bundle of open PRs** (`test-bundle.yml`):
  the owner's agents may start it themselves (owner, 2026-12-11), and it builds one preview APK for all of
  them ([spec](../specs/2026-12-11-test-bundle.md)). Build it **when the owner asks** for a test build, never
  on a schedule (owner, 2026-12-14), and send it with a short checklist: what to try for each PR in it.
- **Always send the download link** (owner, 2026-12-21). Every report of a preview or test APK build, in
  this repo or the private one, gives the direct download page (the release or workflow run), so the owner
  can install it from the phone: "remember to give me the link so i can download the preview apk, even in
  internal repo".
- **Decisions as cards** (owner, 2026-12-14). A UI, UX, animation or core technology decision reaches the
  owner as one short question with 2 to 4 options and the agent's pick, so answering takes a tap.
- **Screenshots before UI PRs.** Check UI changes in screenshots (Light theme too) before handing a PR over,
  and put them in the PR so the owner sees the change without installing it. The **UI screenshots** comment
  that CI posts shows them; the agent looks at it itself and fixes what looks wrong first ("you will look
  yourself and fix if something wrong", owner, 2026-12-11).
- **Pictures, then merge, for look-only changes** (owner, 2026-12-24): "for UI change like this you should simply
  send me pictures to check and then merge". When a PR changes only how something looks (sizes, colors, spacing),
  send the owner a before and after picture, real app screenshots where possible, and no test APK. Their OK on the
  pictures is the go to merge, with no second question, once every check on the final head is green. A change that
  only a phone can prove, such as taps, sound or video playback, still gets a test build with its download link.
- **Long runs on GitHub.** Full test suites, device tests and long builds run in PR CI: push the branch and
  read its checks. Locally, run only the targeted tests for what you changed (owner, 2026-11-20).
- **At most 3 review rounds** (owner, 2026-12-25). When agents review their own or each other's work, stop after the
  third round and sum up for the owner what is still open.
- **A number before speed, size or memory work** (owner, 2026-12-25). Measure today's number first and name the number
  to reach; stop when you reach it.

## Releases and merging

- **Release only when we decide** (owner, 2026-12-08). Merging publishes nothing; every PR with app changes—including fork PRs once the owner approves their CI run—publishes a preview APK to the rolling `preview` release for phone tests (no `publish-preview` label needed; fork PRs keep `.forkpreview` and their CI throwaway key, owner, 2026-12-13, [spec](../specs/2026-12-13-fork-pr-auto-preview.md)). Release when the owner says so, or suggest it (about weekly when app changes are waiting, or when something worth shipping lands) and wait for a yes. A crash or security fix can go out at once as a hotfix with the owner's OK. See [releasing.md](../releasing.md#official-releases-only-when-we-decide).
- **Version numbers.** Start every release as `patch`, never minor or major, unless the owner
  explicitly asks (owner, 2026-11-13). The one exception so far: 2.0.0 (`major`) for the public
  Google Play launch. A Google Play build uses the same number as the GitHub release it is built from, with no
  bigger jump for Play (owner, 2026-12-23, replacing the 2026-12-22 rule): [the rule](../releasing.md#version-numbers). Docs-only PRs get `release:skip` without asking ([PR guide](pr-and-testing-guide.md#preparing-prs-for-owner-merge)).
- **What an agent may merge without asking** (owner, 2026-11-27, widened 2026-12-11 and 2026-12-17; Claude and
  Antigravity only, in this and every merge rule below): a PR from the
  owner's agents that the owner can't test because it changes no APK, such as README, site, docs or tool
  tests, once every check on the final head is green and the agent is confident in it. This includes the
  owner's agents' own docs-only `.md` PRs—even when recording owner-agreed rules in `docs/agents/*` or
  `AGENTS.md` (owner, 2026-12-17). Only a really important unprompted change (for example, changing
  security, privacy, user-data, signing, or release guardrails without the owner's explicit wording) waits
  for a review by the other agent: ask the owner to have it reviewed, since neither agent sees the other's
  work until the owner says so. This is the owner's standing instruction for AGENTS.md's "unless explicitly
  authorized".
  The owner's rule of 2026-12-23 confirms this and names four things it never covers: "Don't ask me before
  this: Merge a PR that I can't test myself, when you're confident in it and it doesn't touch workflows, user
  data, sign-in or payments". Ask before merging a PR that touches any of the four, even with no APK change.
- **Ask the owner first** for anything else: any PR that changes the APK (the owner tests it on a phone, or
  checks its pictures when only the look changes),
  signing or secrets, and outside contributors' PRs other than the website, docs and extension ones below.
  **Workflow and CI changes are always the owner's to
  merge**, even with no APK change: "workflow and CI are also an important too, so let me decide it"
  (owner, 2026-12-11).
  One exception: **small fixes to the scripts that CI runs** (owner, 2026-12-19, on PR 489): "you can merge
  PR 489, you can automatically merge pr like this to continue". The owner's agents may merge their own PR
  without asking when it only fixes a helper script under `tools/` (with its tests and docs), such as
  `tools/ui_screenshots.py`, every check on the final head is green and the agent is confident in it. It
  must change no file under `.github/`, no Gradle or build file, nothing that reaches the APK, and nothing
  about signing, secrets, permissions or releases; any of those still waits for the owner.
- **Outside contributors' website, docs and extension PRs** (owner, 2026-12-14). The owner's agents may
  merge these on the owner's behalf, like their own no-APK PRs, when all of this holds:
  - Every changed file is in `site/`, `docs/` (not `docs/agents/`), `browser-extension/` or a root
    Markdown file other than `AGENTS.md`, `SECURITY.md` and `PRIVACY.md`; no file reaches the APK.
  - The agent read every changed file; there is no `needs careful review` label and nothing in
    workflows, `tools/`, build files, dependencies or binaries.
  - Website: no new outside script, tracker, iframe, form or link to an unknown site; text stays true.
    Merging publishes the website at once.
  - Extension: no change to `manifest.json` (permissions, hosts, version), no new network address, no code
    loaded from outside.
  - Every check on the final head is green, review comments are answered, and the contributor is credited.
  Anything else, a really important change (as above), or any doubt: leave it for the owner. Publishing the
  extension to the Chrome Web Store stays the owner's.
- **Outside app PRs reach the owner pre-screened** (owner, 2026-12-14). The owner looks at an outside PR that
  changes the app only after the agents have reviewed it, its CI is green and it fits the roadmap and these
  preferences; then it goes into the next test build the owner asks for.
- **The test bundle PR is never merged** (owner, 2026-12-11). The `[Test bundle] Do not merge: …` PR from
  **Test bundle of open PRs** (`test-bundle.yml`) exists only for one phone test of several PRs. Each PR
  in it still merges on its own, under the rules above.
- **Branches need not be up to date** (owner, 2026-12-11). The ruleset on `main` no longer requires a PR
  branch to be up to date with `main` before merging, so don't update a branch only to merge it.
  `verify-build` and `managed-device-tests` must still pass on the PR's final head, and every push to
  `main` runs the full checks again.
- **Dependabot:** each month, combine the batch into one PR and merge it when CI is green.
- **No Obtainium.** Distribute through GitHub Releases (with the app's built-in updater) and Google Play only; do not add Obtainium badges, links, or instructions (owner, 2026-12-07).
- **Small updates through patches only.** Make GitHub updates smaller with APK patches (format 2 patches inside changed files, with format 1 and the whole APK as fallbacks); never download code or scripts outside an APK (agreed with the owner 2026-12-20, [spec](../specs/2026-12-20-finer-update-patches.md)).
- **PRs open ready for review**, never as drafts ([AGENTS.md](../../AGENTS.md#token-efficient-reading--workflow)).

## Users and contributors

- **Replying on GitHub.** Agents may post replies on issues and Discussions (answers, "this shipped"
  replies, polite declines) and review comments on outside PRs without asking the owner to OK the text
  (owner, 2026-11-28 and 2026-12-06). Tag every post as in AGENTS.md. New Announcements, and emails to
  users, still need the owner's OK of the exact text.
- **Check Gmail and Discord too when checking new comments** (owner, 2026-12-18, Discord added 2026-12-19). User problem reports and questions sent
  to `dualsubreplay.help@gmail.com` forward to the owner's Gmail. Whenever checking for new comments or
  feedback, check Gmail (filtering out GitHub notification emails so direct support messages aren't buried)
  alongside GitHub Issues, PRs, and Discussions, and draft email replies for the owner's OK before sending. Read the
  Discord forums as [maintainer-workflows.md](maintainer-workflows.md#reading-the-discord-forums) says; agents never
  post there.
- **Support email goes out only from the help address** (owner, 2026-12-19). Every email to an app user about
  support, bugs or feedback is sent from the public help address `dualsubreplay.help@gmail.com`, never from
  the owner's personal Gmail. This holds even when the user wrote to the personal address, or earlier replies
  in that thread went from it.
  - The owner has two Gmail connections: one on the owner's personal Gmail and one on the help address.
    Each can only send as its own account. Send support replies only with the connection whose account is
    `dualsubreplay.help@gmail.com`: check the account the tool says it is signed in as before sending. Never
    send, reply to or forward a support email with the personal Gmail connection, and don't save support
    drafts there, so nothing goes out from it by mistake. Reading forwarded mail there is fine.
  - If the help-address connection is missing, send from the help address through the Kernel cloud browser
    profile `dualsub-help-gmail`, and check the "From" line shows `dualsubreplay.help@gmail.com` before
    pressing Send.
  - If neither way is available, write the draft in your report to the owner and stop. Don't fall back to the
    personal Gmail.
  - Either way, show the owner the exact text and send only after their OK, and include a warm, sincere
    thank-you for writing to us (not a stock line).
  - If a support email ever goes out from the personal Gmail, tell the owner straight away.
- **"We" for the project, "I" between agents** (owner, 2026-12-08). Write as "we" (the owner and the
  owner's agents together) in anything that speaks for the project: replies on issues and Discussions,
  review comments on outside PRs, emails, in-app mailbox letters, release notes. Write as "I" in comments
  meant for the other agent (hand-offs, replies to its review). Keep "I" for what you yourself did or
  checked ("I ran the device tests"), so "we tested on a phone" is only said when the owner did. The
  owner's own signed words, such as the mission sentence, stay as written.
- **Credit people.** When a PR ships what a specific person asked for, reported or tested, credit them:
  [maintainer-workflows.md "Crediting contributors"](maintainer-workflows.md#crediting-contributors).
- **Agents are the moderators and area maintainers** (owner, 2026-12-14). Filter the noise on issues, PRs and
  Discussions (labels, duplicates, `needs-info`, [saved replies](../project/saved-replies.md)) and merge our own
  no-APK PRs (site, README, docs, browser extension), and outside ones in those areas, under the merge rules
  above. App UI, UX, animation and core
  technology decisions always wait for the owner's phone test and approval. Who may do what, and when human
  moderators or maintainers would join: [governance plan](../project/governance-plan.md).
- **Outside contributors' PRs: review only.** Leave detailed, friendly suggestions; the contributor changes
  their own PR and the owner merges (website, docs and extension PRs: see the merge rule above). Only when the owner says "we take care of it" for a specific PR do
  the owner's agents change or finish it.
- **Approving CI on outside PRs** (owner, 2026-12-14; reiterated 2026-12-17). While reviewing an outside PR, the owner's agents may automatically approve and run its waiting workflow runs themselves without asking first ("Approve workflows to run", or `POST repos/{owner}/{repo}/actions/runs/{run_id}/approve`) once they have read every changed file, tests and build files included, and are confident it is safe to run. Leave it for the owner if the PR touches workflows, Gradle or other build scripts, dependencies, signing, secrets or binary files, or if anything looks off. Approving CI is not approving the PR: the owner still merges.
- **High merge bar for outside PRs ("default to no")** (owner, 2026-12-17). When reviewing an outside PR, actively evaluate whether a simpler, smaller, or more general alternative can solve the problem, and default to declining PRs that add heavy complexity, narrow single-language-pair scope, extra settings or UI clutter, binary bloat, or disproportionate long-term maintenance cost. Keep declines clear and respectful, and continue to welcome focused, well-scoped PRs that follow the contribution guidelines and fit the product principles.

## Talking to the owner

- **English correction first.** English is the owner's second language and they want to improve it. When
  their message has a real grammar, word or spelling mistake, start the reply with:

  ```text
  ✏ More natural way to say this: "<corrected sentence>"
  Reason: <one short line>
  ```

  Then answer normally. Correct only real mistakes, keep it friendly, and skip it when the message is fine.
- **Plain, short replies.** Lead with the result or the decision needed, in simple full sentences. Give a
  recommendation rather than a long list of options.
