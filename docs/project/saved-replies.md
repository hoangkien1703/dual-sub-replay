# Triage labels and saved replies

Ready-made answers for the most common issue and pull request situations, so whoever triages
(the owner, the owner's agents, or a Triage moderator later, see the
[governance plan](governance-plan.md)) answers the same way every time.

How to use them:

- **People:** add each reply once at <https://github.com/settings/replies> (GitHub keeps saved replies
  per account, so every moderator adds their own). Then pick it from the ↩ button above any comment box.
- **The owner's agents:** copy the text and start it with your agent tag, such as `[Claude]`, as
  [AGENTS.md](../../AGENTS.md#owners-agents-claude-antigravity-codex--gemini) says.
- Fill in the `<…>` parts, and adjust a sentence when the case needs it. These are starting points, not
  forms: a reply that clearly read the person's message always beats a perfect template.
- Write as "we" ([owner preferences](../agents/owner-preferences.md#users-and-contributors)), stay
  friendly, and thank people: most of them took time to help for free.

## Labels for triage

| Label | Use it when | Then |
| --- | --- | --- |
| `bug` | Something in the app or site is broken | Ask for missing details with **Needs info** if needed |
| `enhancement` | A new feature or a change in behavior | Discuss fit before anyone writes code |
| `question` | Someone asks how something works | Answer, or point to Discussions |
| `needs-info` | We asked the reporter something and can't continue without it | Close with **No reply** after 14 days without an answer |
| `duplicate` | The same thing is already reported | Link the original and close with **Duplicate** |
| `wontfix` | We decided not to do it | Explain why with **Not planned** |
| `good first issue` / `help wanted` | A small, well-described task outside the app core | Say which files to look at |
| `needs careful review` | Set by a bot on outside PRs that touch files that can run code | Read [outside-contributors.md](../agents/outside-contributors.md#reviewing-outside-prs) |

Release labels (`release:*`, `security:critical`) are the owner's and the owner's agents' only; moderators
never set or change them.

## Issues

### Needs info (bug report)

> Thanks for reporting this! To find the cause we need a few more details:
>
> - App version (Android Settings → Apps → DualSub Replay shows it) and where you installed it from
> - Phone model and Android version
> - The video link, if it's OK to share, and the two subtitle languages
> - The steps that make it happen, and what you expected instead
>
> A screenshot or short screen recording helps a lot. We'll leave this open for 14 days; if we don't
> hear back by then we'll close it, and you can reopen it anytime.

Add `needs-info`.

### No reply (close after 14 days)

> We're closing this because we couldn't reproduce it without more details. If it still happens on the
> latest version, just reply with the details above and we'll reopen it. Thanks again for reporting!

Close as *not planned*, keep `needs-info`.

### Duplicate

> Thanks! This is the same as #<number>, so we'll keep the conversation there. Please add a 👍 or any
> new details on that one; it helps us see how many people it affects.

Add `duplicate`, close as *duplicate*.

### New feature: let's talk first

> Thanks for the idea! Before anyone writes code, could you tell us a bit more: what are you trying to do
> when you need this, and how do you do it today? The app keeps a simple main screen and stable defaults,
> so we like to agree on the smallest change that solves the problem first.

Add `enhancement`.

### Not planned (polite decline)

> Thank you for suggesting this. We've thought about it and decided not to add it, because <short, honest
> reason, for example: it would add a button to the main screen / YouTube's own player already does it /
> it would need a server or a shared AI key>. We know that's disappointing; if the situation changes we'll
> reopen this. <If there is a workaround: "Meanwhile, you can <workaround>.">

Add `wontfix`, close as *not planned*.

### Question that fits Discussions better

> Good question! Questions and ideas get more answers in
> [Discussions](https://github.com/hoangkien1703/dual-sub-replay/discussions), where other learners can
> help too. <Short answer if there is one.>

Add `question`; convert to a Discussion or close.

### Download and install help

> The newest APK is always on the [latest release](https://github.com/hoangkien1703/dual-sub-replay/releases/latest)
> page: open it on your phone and tap `DualSub-Replay.apk` under **Assets**. If Android warns
> about installing from an unknown source, allow it for your browser once. <Answer the specific problem.>

### Shipped

> This is in **v<version>**, out now on the
> [latest release](https://github.com/hoangkien1703/dual-sub-replay/releases/latest), and the app's built-in updater
> can install it. Thank you for <asking / reporting / testing>! If anything still looks wrong, reply here.

### Security problem posted in public

> Thank you for telling us. Because this may be a security problem, please send the details through a
> [private report](https://github.com/hoangkien1703/dual-sub-replay/security/advisories/new) instead, as
> [SECURITY.md](../../SECURITY.md) explains, and remove anything sensitive from this issue. We'll answer
> there.

## Pull requests

### Feature PR without an earlier conversation

> Thank you for the pull request! For new features we ask for a short issue or Discussion first
> ([CONTRIBUTING.md](../../CONTRIBUTING.md#before-you-start)), so we can agree on the plan before you
> spend more time. Could you open one describing the problem this solves? We'll still review this PR,
> but it may take longer and need bigger changes than usual.

### First pull request: CI waits for approval

> Thanks for your first pull request! CI on a first PR waits until we approve it, which can take a few
> hours. After that, if `verify-build` passes, a test APK named
> `DualSub-Replay-PR<number>-build<run>-preview.apk` appears on the
> [preview release](https://github.com/hoangkien1703/dual-sub-replay/releases/tag/preview). What to expect
> from review: [CONTRIBUTING.md](../../CONTRIBUTING.md#how-review-works).

### CI failed on a contributor PR

> CI failed on <job>: the job summary lists the failing tests (<link>). Could you take a look? If you think
> the failure isn't caused by your change, say so and we'll check.

### Waiting for the contributor (no reply for 30 days)

> Friendly check-in: are you still working on this? If we don't hear back in 14 days we'll close it to keep
> the list tidy. It can be reopened anytime, and thank you for the work so far!
