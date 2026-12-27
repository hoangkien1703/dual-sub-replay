# Governance plan: roles, permissions and when to grow the team

## Status

Accepted by the owner on 2026-12-14 ("do all what you recommend"; the agents are today's moderators and area
maintainers, same day). Parts 1 to 3 are done in the PR that added
this page; part 4 (the ruleset) and parts 5 and 6 start only when their triggers below are reached. Update this page whenever a role is added or a trigger is reached, so it stays the one place that
says who may do what.

## Why

Linami is run by one owner with two coding agents. Outside pull requests are growing (8 opened in the week
to 2026-12-14, 9 merged so far from 3 contributors), while new issues stay low (about 1 or 2 a week; most feedback
arrives in Discussions). The goal is to get ready for many more contributors **before** review and triage take
over the owner's time, without giving anyone more access than their work needs.

## Today: the agents are the moderators and area maintainers

Owner decision 2026-12-14: the owner's agents (Claude and Antigravity) already do the moderator and area maintainer
work, so no human gets these roles yet.

- **Moderation (agents):** read new issues, PRs and Discussion comments, filter the noise, label them, link and close
  duplicates, ask for missing details with `needs-info`, answer questions and reply on every handled comment
  ([saved replies](saved-replies.md), rules in [maintainer-workflows.md](../agents/maintainer-workflows.md)).
- **Area maintenance (agents):** review outside PRs, approve their CI when safe, and merge PRs that change no APK
  (website, README, docs, the browser extension, tool tests) once every check is green: our own, and outside
  contributors' website, docs and extension PRs under the stricter checklist in
  [owner preferences](../agents/owner-preferences.md#releases-and-merging). Changes to the merge or release rules
  themselves, security, privacy or user data still wait for the other agent's review.
- **The owner decides and tests:** anything that changes the app (UI, UX, animation, behavior), core technology and
  architecture decisions, workflows and CI, signing and secrets, releases, Google Play and money. Outside PRs that
  change the app are always merged by the owner.

### Keeping the owner's part light

Owner picks, 2026-12-14:

1. **Test builds on request.** When the owner asks for a test build, the agents build one combined preview APK of
   every PR waiting for a phone test (*Test bundle of open PRs*), with a short checklist of what to try. Never on a
   schedule.
2. **Screen recordings for UI and animation PRs.** CI records the change on the emulator, so the owner can reject an
   obvious miss from a video before installing anything (planned as its own workflow PR, which the owner merges).
3. **Decisions as cards.** UI, UX, animation and core technology questions come as one short question with options
   and the agents' pick.
4. **Pre-screened outside app PRs.** The owner sees an outside PR that changes the app only after the agents have
   reviewed it, its CI is green and it fits the roadmap.

## Roles

| Role | GitHub access | Who | May | May not |
| --- | --- | --- | --- | --- |
| **Owner** | Admin (repository owner) | The project owner | Everything: merge app changes, releases, Google Play, secrets, settings, money, adding people | |
| **Owner's agents** (today's moderators and area maintainers) | Act through the owner's account | Claude, Antigravity | Triage; review; merge no-APK PRs, including outside website, docs and extension PRs, as [owner preferences](../agents/owner-preferences.md) allow | Merge app changes, workflows or CI; anything else those pages reserve for the owner |
| **Triage moderator** (later, optional) | Triage (needs an organization, see below) | 1 or 2 trusted regulars | Label, close, reopen and assign issues and PRs, mark duplicates, use the [saved replies](saved-replies.md), lock heated threads, moderate Discussions | Push, merge, approve PRs, run workflows, change releases, labels `release:*` / `security:critical` |
| **Area maintainer** (later, optional) | Write, limited by [CODEOWNERS](../../.github/CODEOWNERS) and rulesets | A steady contributor for one area | Review and approve PRs in their area (for example `site/`, `browser-extension/`, `docs/`), merge them when CI is green | Approve anything in the app core, build files, workflows, `tools/`, signing, releases, Google Play or money; publish releases |
| **Outside contributor** | None (fork + pull request) | Anyone | Open issues, Discussions and PRs; follow [CONTRIBUTING.md](../../CONTRIBUTING.md) | Merge, label, approve CI |

Because the agents act through the owner's account, GitHub counts their merges as the owner's. The rules on who may
merge what live in [owner preferences](../agents/owner-preferences.md#releases-and-merging); this page only
summarises them.

The app core (everything that changes the APK), CI, release, signing, Google Play and money stay **owner-approved
forever**, whoever else joins.

## What is in place now

1. **CODEOWNERS** ([.github/CODEOWNERS](../../.github/CODEOWNERS)): the owner owns every file. Area lines for
   `site/`, `browser-extension/` and `docs/` are ready to get a maintainer's login; owner-only paths are listed
   last so an area line can never cover them. GitHub also asks the owner for review on every outside PR.
2. **CONTRIBUTING**: bug fixes are welcome anytime; for a new feature, open an issue or Discussion first. This is a
   soft rule: a feature PR without one is still read, never closed only for that.
3. **Labels and saved replies**: `needs-info` (added) and `duplicate` (existing), with ready answers for the common
   cases in [saved-replies.md](saved-replies.md).

## 4. Ruleset change: code-owner review (added with the first human maintainer)

Owner decision 2026-12-14: add it together with the first human area maintainer, not before. Today it would change
nothing in practice, because only the owner can merge.

Add a **second** ruleset instead of editing *Protect main with verified PR CI*, so the required checks
(`verify-build`, `managed-device-tests`) and their no-bypass setup stay exactly as they are:

- Name: *Code owners review*; target: default branch; enforcement: active.
- Rule: pull request with **Require review from Code Owners** on, 0 other required approvals.
- Bypass: **Repository admin**, mode *Always*. GitHub never lets a PR's author approve their own PR, and every owner
  and agent PR is authored by the owner's account, so without this bypass the owner could not merge their own PRs.
  The bypass covers only this ruleset; the required checks still apply to the owner.

Effect once someone else has Write access: they can merge a PR only when CODEOWNERS lists them (or the owner
approved it) for every file it changes.

## 5. When to add human Triage moderators

Not needed while the agents keep up. Consider 1 or 2 when **any** of these is true for about two weeks in a row:

- The owner still spends more than about 1 hour a day on triage (reading, labelling, answering, closing) even with
  the agents filtering, or the agents' usage for triage costs more than the owner wants to spend.
- More than about 20 new issues a week, or more than about 50 new comments a week in Discussions.
- Questions or bug reports wait more than about 3 days for a first answer.
- A human judgement is needed that agents can't give: moderating a heated or abusive thread, or community
  questions in a language the agents handle poorly.

Who: regulars who have been helpful and kind in Discussions and issues for months, who know the app well, and who
ask for it or agree when asked. Never someone who only arrived recently. Start with one person and a trial month.

**Organization first.** A repository owned by a personal account has only two levels, the owner and collaborators,
and every collaborator can push, merge pull requests and create releases
([GitHub docs](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/repository-access-and-collaboration/permission-levels-for-a-personal-account-repository)).
The Triage role exists only in organizations (free). So before the first moderator, move the repository to a free
organization, and do it as one planned change:

- The landing site has its own domain, `linamiapp.com`, so its address stays. Old `hoangkien1703.github.io/dual-sub-replay`
  links forward only while the repository keeps this owner and name: check them again before any move.
- GitHub redirects the old repository, release and API addresses after a transfer; check that the app's updater and
  release links still work from an installed app, and never create a new repository at the old name.
- Recreate tokens tied to the owner's account (for example the Discussions token) and check every workflow and
  environment after the move.

Until then, regulars can already help without any access: answer questions, reproduce bugs and test preview APKs.

## 6. When to add a human area maintainer

The agents cover the non-app areas today. A human maintainer helps when an area needs knowledge or taste the agents
lack (for example a contributor who knows the Chrome Web Store well), or when the owner wants a second person
watching an area. When a steady outside contributor has about **5 or more good merged PRs in one area** (merged without large
rewrites, answering review well, over at least a month), offer them that area. Good first areas: `site/`,
`browser-extension/`, `docs/`. The app core stays owner-approved.

Before giving anyone Write access (even inside an organization), in this order:

1. Every deployment environment (`release`, `preview`, `discussions`, `messages`) gets the
   owner as a **required reviewer**, because anyone with Write can start `workflow_dispatch` workflows on `main`.
2. A **tag ruleset** that lets only the owner create, change or delete `v*` tags, so nobody else can publish a
   release that the app's updater would offer.
3. The code-owner ruleset from part 4.
4. Add their login next to the owner on their area's line in CODEOWNERS, and list them on this page.

Then their merges in their area go live without the owner (note: merging to `site/` publishes the website).

## AI use

- The agents' triage and review run in sessions the owner starts or schedules. Never add a workflow that calls a
  paid AI model automatically when someone outside opens a PR, an issue or a comment: anyone could then spend the
  project's money, and PR text can carry prompt injection
  ([outside-contributors.md](../agents/outside-contributors.md#reviewing-outside-prs)).
- Contributors may use AI to write their PRs; they say so in the PR, and the same review rules apply.

## Funding

The core features stay free; only things that cost money to run (servers, hosted AI) may become optional paid extras
([owner preferences](../agents/owner-preferences.md#product)). The plan is optional supporter tiers that pay for
hosted AI credits after the public Google Play launch (see the
[accounts and sync plan](../specs/2026-12-07-accounts-and-sync-plan.md)), plus donations and grants listed in
[funding.json](../../funding.json). Distribution is GitHub Releases and Google Play only; F-Droid was dropped.
Moderators and maintainers are volunteers; any future money for them is the owner's decision.
