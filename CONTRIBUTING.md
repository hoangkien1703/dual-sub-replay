# Contributing to DualSub Replay

Thank you for helping make language learning on Android more accessible.

## Before you start

- **Bug fixes are welcome anytime.** Open the pull request directly; a linked issue helps but is not required.
- **For a new feature, open an issue or Discussion first.** Describe the problem and your idea, and wait for a reply before you write much code. The app keeps a deliberately simple main screen, stable defaults and AI features off by default, so some good ideas still don't fit, and agreeing on the plan first saves you the most time. A feature PR without an earlier conversation is still read, just more slowly, and may need bigger changes.
- Search existing issues and pull requests to avoid duplicate work.
- When we add the `needs-info` label, we're waiting for your answer; an issue without one for 14 days is closed, and you can reopen it anytime.
- For a bug, include the Android version, app version, video URL when it is safe to share, caption languages, and reproducible steps.
- Read [AGENTS.md](AGENTS.md), the [project mission](docs/project/mission.md), and [technical context](docs/project/tech-stack.md). For significant changes, follow the [spec workflow](docs/specs/README.md): define acceptance criteria, a plan, validation, and release intent before coding. Discuss unresolved larger scope in an issue; an already-authorized change does not require another approval round.
- Never include credentials, signing files, personal YouTube data, or copyrighted video/caption dumps.

## Licensing and commercial use

You keep copyright in your original work. Unless we agree otherwise in writing, you submit
your contributions under the project's [MIT License](LICENSE). It allows anyone, including
the maintainers, to distribute the software commercially and offer paid features or services.
Contributing alone does not create a right to payment or revenue sharing.

Only submit material you have the right to license. Identify third-party code, data and assets,
include their license notices and tell us about any restrictions before we merge them.

## Credit for every kind of help

Code is not the only way to contribute. When a release ships an idea you posted in Discussions, a bug you reported or a build you tested, its pull request adds you to [CONTRIBUTORS.md](CONTRIBUTORS.md) and the release notes thank you by name. When the feature was clearly your idea, the commit that ships it also lists you as a co-author. If we missed you, say so in a Discussion.

## Local setup

Requirements: JDK 17, Android SDK 36, and an Android Studio version compatible with Android Gradle Plugin 9.3. The Gradle 9.5 wrapper is included.

Run the CI-parity checks from PowerShell:

```powershell
.\gradlew.bat formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

Managed-device tests additionally require the API 36 AOSP x86_64 system image:

```powershell
.\gradlew.bat pixel2Api36DebugAndroidTest
```

## Pull requests

- Keep each pull request to one focused change, explain the user-facing impact, and link its spec (or state why a spec is not required). Record actual implementation and validation results against acceptance criteria. Update lasting project decisions in the relevant documentation in the same PR.
- When you open a pull request from a fork, tick **Allow edits by maintainers** (GitHub shows it beside the Create pull request button, and in the PR sidebar afterwards). The maintainer rarely uses it, but it lets them merge `main` into your branch or fix a typo instead of waiting a day for a one-line change.
- Add or update tests for changed behavior.
- Preserve the single-WebView playback architecture and the origin checks around JavaScript playback bridges.
- Do not manually bump `appVersionName` / `appVersionCode` in normal PRs. Say in the PR template whether your change reaches the APK (see the [release-intent mapping](docs/specs/README.md#release-intent-is-a-decision-not-automation)); merged changes ship in the next release the owner decides on. The owner applies the actual GitHub label, so do not add, change or remove release labels yourself. A label mentioned only in prose has no effect.
- Include screenshots or a short recording for visible UI changes, and say whether you tried it on a real phone (and which one).
- Complete the PR template with relevant commands/scenarios and honest results; distinguish not run from passed. Documentation-only edits need appropriate link/consistency checks, not claims of runtime testing. Existing PR CI still applies.
- If an AI agent wrote or changed the code, say so in the PR and point it at [AGENTS.md](AGENTS.md) and its [PR rules](docs/agents/pr-and-testing-guide.md#pull-request-hygiene-all-agents).

## How review works

The maintainer's job is to review: check the code, security and privacy, try the build on a phone, and decide. Fixing the code is the contributor's job.

**What to expect:** almost every first version gets some change requests, and one or two rounds is normal. Comments are about fitting this app (stable defaults, AI features off by default, every language, API key limits, a phone test), not a judgment of your work, and disagreeing with a reason is welcome. Review happens when the owner has time, which can be a few days. For a new feature, open an issue or Discussion first ([above](#before-you-start)): agreeing on the plan before the code saves the most time. If an AI agent writes your PR, it should tell you this too and check the common requests first ([outside contributor guide](docs/agents/outside-contributors.md#agents-working-for-an-outside-contributor)).

1. **CI runs first.** On your first pull request the owner has to approve the workflow before CI starts, so a short wait is normal. Both Android CI jobs (`verify-build`, `managed-device-tests`) must pass. If one fails, the job summary lists the failed tests; please fix them yourself. Once the build job (`verify-build`) passes, every pull request, from a fork too, gets a test APK named `DualSub-Replay-PR<number>-build<run>-preview.apk` on the [`preview` release](https://github.com/hoangkien1703/dual-sub-replay/releases/tag/preview).
   If your pull request changes files that can run code (workflows, Gradle files, scripts), the app's permissions, or adds binary files, a bot labels it `needs careful review` and lists those files. That is routine, not an accusation: it tells the maintainer what to read before approving CI.
2. **The maintainer reviews and suggests.** Expect comments that explain what to change and why, sometimes with a suggested change you can apply in one click. The maintainer does not usually rewrite your pull request or open a competing one.
3. **You update your pull request.** Push new commits to the same branch (please avoid force-pushing once review has started, so the reviewer can see what changed). Answer every comment, either with a fix or with a reply explaining why not; disagreement is welcome when you give a reason. Let the reviewer resolve their own comments.
4. **Repeat until everything is good.** When review is done, CI is green on the latest commit and the app works on a phone, the owner merges. A pull request that only changes the website, the docs or the browser extension may be merged by the owner's agents on the owner's behalf once it passes the same review. Nobody outside the project merges, enables auto-merge or publishes releases.

The maintainer may push to your branch only for small mechanical things (merging `main`, resolving a conflict, a typo), and will say so in a comment.

Security problems go through a [private report](SECURITY.md), not a pull request or a public issue.

By participating, you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).
