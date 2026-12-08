# Growth plan and checklist

Baseline checked on **2026-12-07**:

- **GitHub:** 91 stars · 24 forks · 773 unique visitors (4,877 views) in the last 14 days (Google: 193 uniques, site: 34, github.com: 27, Reddit: 43 combined)
- **Google Play closed test:** 8 of 12 testers ([Discussion #259](https://github.com/hoangkien1703/dual-sub-replay/discussions/259))
- **Downloads badge:** 11.5k cumulative (note: includes auto-updates across frequent patch releases — see [Measuring real growth](#measuring-real-growth))
- **Core bottleneck:** not missing features — **APK sideloading friction** and **almost zero third-party backlinks** (no AlternativeTo listing, no Show HN post, empty log in [outreach.md](outreach.md)).

Related docs: [discoverability.md](discoverability.md) · [outreach.md](outreach.md) · [ai-recommendations.md](ai-recommendations.md) · [launch-kit.md](launch-kit.md)

---

## Phase 1: Now (before public `v2.0.0` Play launch)

- [ ] **Get the last 4 Google Play closed testers (8 → 12)** to start Google's 14-day clock:
  - Ask in [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81) (most active thread) pointing to [Discussion #259](https://github.com/hoangkien1703/dual-sub-replay/discussions/259).
  - Ask 2–3 friends or family members with Android phones to keep the test app installed for 14 days.
  - Optional: post once in `r/AndroidClosedTesting` following its rules and reciprocating tests.
- [ ] **Add DualSub Replay to AlternativeTo** using the ready-to-paste copy in [ai-recommendations.md](ai-recommendations.md#alternativeto-listing). Tag it as an alternative to **Language Reactor**, **Trancy**, **LingoTube**, and **Migaku**.
- [ ] **Open pull requests on curated GitHub lists** (drafts in [outreach.md](outreach.md#2-github-lists-pull-requests)):
  - `nakopylov/awesome-immersion` (Mobile section — `jidoujisho` is archived, so a maintained Android option fits cleanly).
  - `yudataguy/Awesome-Japanese` (Video section).
- [ ] **Email review sites and neutral "best apps" articles** (templates in [outreach.md](outreach.md#1-review-sites-email)):
  - All Language Resources (`newresource@alllanguageresources.com`).
  - 3–5 neutral "Language Reactor alternative Android" / "dual subtitles YouTube Android" blog authors (skip competitor blogs).
  - Log every sent item in [outreach.md](outreach.md#log) so nobody is contacted twice.
- [ ] **Submit new site URLs to Brave Search** (manual — captcha form at https://search.brave.com/submit-url, after the PR adding the Spanish/Chinese guides merges):
  - `https://hoangkien1703.github.io/dual-sub-replay/learn-spanish/`
  - `https://hoangkien1703.github.io/dual-sub-replay/vi/learn-spanish/`
  - `https://hoangkien1703.github.io/dual-sub-replay/learn-chinese/`
  - `https://hoangkien1703.github.io/dual-sub-replay/vi/learn-chinese/`
- [x] Move the demo GIF above **How to install** in `README.md`.
- [x] Add English + Vietnamese guide pages for Spanish (`learn-spanish/`) and Chinese (`learn-chinese/`) to `site/`.
- [x] Refresh outdated feature counts/drafts in `docs/promotion/` (102 languages, 5 grammar languages, FSRS, Android TV, third subtitle line).
- [x] Fill all 20 GitHub repository topics (added `youtube-subtitles`, `android-tv`, and `fsrs`).

---

## Phase 2: `v2.0.0` public Google Play launch

**Hold these once-per-community launches until the Google Play Store link is live** — APK-only posts lose most casual learners.

- [ ] **Record a 15–30 second native phone screen recording** showing: YouTube video → tap a subtitle line to replay → tap a word for offline grammar → Save / Send to AnkiDroid. (Native video converts far better than text-only posts.)
- [ ] **Post the main launches** (spread out — at most one new subreddit per week, using unique wording per post; drafts in [launch-kit.md](launch-kit.md) and [ai-recommendations.md](ai-recommendations.md)):
  - **Show HN** (`news.ycombinator.com`) — submit the repo URL, include the Play Store link in the top comment, stay online for technical questions.
  - **`r/androidapps`** — `[DEV]` flair, lead with free + open source + no ads + Play link.
  - **`r/opensource`** (or `r/coolgithubprojects`) — focus on Kotlin/Compose, single-WebView architecture, bundled offline learner data, no server.
- [ ] **Post in high-fit niches where few competitors exist:**
  - **`r/Anki`** — highlight FSRS, one-tap Send to AnkiDroid / AnkiConnect, and importing known words from existing Anki decks.
  - **`r/AndroidTV`** — highlight remote-friendly dual subtitles on Android TV / Google TV (beta).
  - **`r/German`** — offline CEFR A1–C1 noun gender, plural, case, verb conjugation, and separable prefixes (check rules / weekly thread first).
  - **Vietnamese communities** — Tinh tế, Viblo, and IELTS / JLPT / HSK Facebook groups (share the personal story and free open-source mission).

---

## Phase 3: After Play launch

- [ ] **Publish `browser-extension/` to the Chrome Web Store** (one-time \$5 developer registration fee). Desktop Chrome users rarely unzip unpacked folders in Developer Mode; a free open-source Language Reactor alternative on Chrome Web Store reaches learners who are much more likely to have a GitHub account, star the repo, and also install the Android app.
- [ ] **Ship short vertical clips (YouTube Shorts, TikTok, Instagram Reels, X).** Raw 15-second phone clips often beat polished promo graphics. Strong hooks in [launch-kit.md](launch-kit.md#short-vertical-videos-tiktok--shorts--reels).
- [ ] **Ship the two planned APK growth features** (after checking the open APK queue so the owner tests one preview APK at a time):
  - **Google Play In-App Review** ([draft spec](../specs/2026-12-07-play-in-app-review.md)) — turn happy Play users into Play Store ratings instead of sending non-developers to GitHub.
  - **Shareable milestone image card** ([draft spec](../specs/2026-12-07-shareable-milestone-card.md)) — upgrade `shareMilestone` from plain text to a clean PNG card ("50 hours on DualSub Replay") people want to share in study groups.
- [ ] **Monthly AI-assistant check** — test the first four questions in [ai-recommendations.md](ai-recommendations.md#questions-people-ask-ai-assistants) (ChatGPT/Grok/Claude with memory off) and record whether DualSub Replay is cited.

---

## Guardrails (lessons learned)

- **Never reuse identical text or repost within weeks in the same subreddit.** Two similar posts in `r/SpanishLearning` two weeks apart ended at 0 upvotes; tailor each post to that community's questions and check current self-promotion rules.
- **Never mention "skipping YouTube ads" in public promo posts.** Even though the Google Play build strips ad-skipping code, promoting it publicly adds unnecessary Google Play policy risk.
- **Avoid releasing many patches on the same day when possible.** For example, 4 releases went out on 2026-12-07 within hours. Batching small fixes reduces notification fatigue for GitHub watchers.
- **Disclose you are the developer** on every post, comment, email, and list PR. Ask for honest feedback, never upvotes or stars.

---

## Measuring real growth

The GitHub `downloads` badge (11.5k on 2026-12-07) sums every release asset download, so frequent patch auto-updates inflate it (on 2026-12-07 each release got ~24–33 APK downloads within hours). Track growth with metrics that count distinct people instead:

| Metric | Where to check | Check cadence |
| --- | --- | --- |
| Unique repo visitors & referrers | GitHub → Insights → Traffic (14-day window) | Every 2 weeks |
| Net new GitHub stars | Repository header / Star History | Monthly |
| Search clicks & top queries | Google Search Console & Bing Webmaster Tools | Monthly |
| New device installs & store rating | Google Play Console (once `v2.0.0` is live) | Weekly at launch, then monthly |
| AI assistant default recommendations | [ai-recommendations.md](ai-recommendations.md#what-chatgpt-said-on-2026-10-20) | Monthly |

### Ready-to-paste tester note (for Discussion #81)

> Quick update: DualSub Replay is now at **8 of 12** testers for the Google Play closed test — only **4 more** people are needed to start the 14-day countdown before it can launch publicly on Google Play.
>
> If you already use the app (or have a spare Android phone) and can keep the test build installed for 14 days, it takes about 2 minutes to join here: https://github.com/hoangkien1703/dual-sub-replay/discussions/259 (it installs side by side with the GitHub version). Thank you!
