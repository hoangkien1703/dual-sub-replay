# Maintainer workflows: Comments, Discussions, Play tester count and contributor credits

Read this page before checking new user comments, posting to GitHub Discussions, updating the
Play tester count, or crediting a contributor in a PR. Core rules live in [AGENTS.md](../../AGENTS.md).

## Checking new comments and user reports

Owner request 2026-12-18: whenever checking for new comments, feedback, or bug reports, check all
four places:

1. **GitHub Issues** (open and recently updated).
2. **GitHub Pull Requests** (open PRs and recent review/discussion comments).
3. **GitHub Discussions** (recent threads and replies, especially Discussion #81).
4. **Owner's Gmail** — user emails and in-app problem reports sent to `dualsubreplay.help@gmail.com`
   forward there. Filter out `notifications@github.com` so direct user emails are easy to spot, and
   check Sent / thread history before drafting a reply.

Unlike GitHub Issues and Discussions, **emails to users still require the owner's OK of the exact
text** before sending (see [owner-preferences.md](owner-preferences.md#users-and-contributors)).
Send every reply from `dualsubreplay.help@gmail.com`, using the Gmail connection signed in as that address
(Kernel profile `dualsub-help-gmail` if it's missing), **never from the owner's personal Gmail**.

## GitHub Discussions and Play tester count

Owner pick 2026-11-23: cloud sessions cannot reach GitHub's GraphQL API, so start
*Post to Discussions* (`discussion-post.yml`, `workflow_dispatch` on `main`) to start a
Discussion, comment on one, or reply under a comment.

- It posts as the owner with `DISCUSSIONS_TOKEN`, a fine-grained token limited to
  Discussions on this repository, kept in the main-only `discussions` environment.
- **Auto-reply to every addressed comment (owner decision 2026-12-06):** agents may
  reply directly to user comments and threads on GitHub Discussions and Issues without
  asking the owner to OK the wording first (still tag every post with `[Claude]` or
  `[Antigravity]` per [AGENTS.md](../../AGENTS.md)). Whenever you triage, start work
  on, ship, defer, or decline user requests or bug reports, reply on every thread
  where those comments were posted—including declined or deferred items—so both users
  and future agent checks can see at a glance that those comments were already handled.
- **New Announcements still need owner OK:** starting a new top-level Announcement
  Discussion still requires text the owner has approved.
- Never give the `discussions` environment to another job, except *Update Play tester
  count* (`play-testers.yml`): Google's Play API cannot report how many testers opted in
  to the closed test, so the owner (or an agent, with the number the owner gave) types
  the Play Console number into that dispatch and it rewrites only the count block at the
  top of the tester guide, Discussion #259. `pages.yml` reads that block back into
  `testers.json` for the README's Google Play testers badge. Its optional *days done*
  input takes Play Console's "opted in for N days continuously" and moves the start of
  the 14 days to today minus N, so the badge, the site and the in-app status message all
  show Play's days left (owner ask 2026-12-13).

## Crediting contributors

Owner decision 2026-11-21 ([spec](../specs/archive/2026-11-21-contributor-credits.md)): people
who help through Discussions and Issues get credit even without code. When a PR ships
what a specific person clearly asked for, reported or tested (check their comment and
login on GitHub first; never credit a guess, a vote or a "+1"):

- Put `Thanks: @login` (several: `Thanks: @a, @b`) on its own line in the PR body,
  outside comments. `tools/automatic_release.py` turns it into the thank-you line of
  the next release's notes (and the *Next release* draft); nobody edits notes by hand.
- Only when the feature was clearly their idea, end the commit that ships it with
  `Co-authored-by: login <ID+login@users.noreply.github.com>` (`ID` is their numeric
  GitHub user id). Not for bug reports or small tweaks to someone else's idea.
- Add or update their entry in `.all-contributorsrc` (types from the
  [CONTRIBUTORS.md](../../CONTRIBUTORS.md) key, usually `ideas`, `bug` or `userTesting`)
  and run `npx all-contributors-cli@6.26.1 generate`; commit `CONTRIBUTORS.md` and
  README's badge with it. The full table stays in `CONTRIBUTORS.md`; README only shows
  the badge and a link. `tools/tests/test_contributors.py` checks they match.
