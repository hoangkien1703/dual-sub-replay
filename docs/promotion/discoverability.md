# Discoverability checklist

How people find DualSub Replay: Google results for searches such as "dual subtitles
YouTube Android" or "phụ đề song ngữ YouTube", the GitHub repository page, and
community posts. The repository carries the landing page (`site/`), README wording,
and structured data. The steps below need the owner's GitHub or Google account.
Tracking issue: [#53](https://github.com/hoangkien1703/dual-sub-replay/issues/53). Prioritized checklist: [growth plan](growth-plan.md).

Website: https://hoangkien1703.github.io/dual-sub-replay/ (English, default) plus localized
home pages in 12 more languages (`/vi/`, `/zh-cn/`, `/zh-tw/`, `/ja/`, `/ko/`, `/es/`,
`/pt-br/`, `/de/`, `/fr/`, `/ru/`, `/id/`, `/az/`).

## Owner steps, in priority order

1. **Turn on GitHub Pages.** Settings → Pages → Build and deployment → Source:
   **GitHub Actions**. The **Publish website** workflow deploys on the next `main`
   change to `site/`; to publish immediately, use Actions → Publish website → Run workflow.
2. **Point the repository at the website.** On the repository page, About (gear icon) →
   Website: `https://hoangkien1703.github.io/dual-sub-replay/`. Keep all 20 GitHub topic
   slots filled (see [growth plan](growth-plan.md)).
3. **Set the social preview.** Settings → General → Social preview → upload
   `docs/images/dualsub-replay-social-preview.png` so shared repository links show
   the app instead of a generic card.
4. **Register with Google Search Console.** Add a **URL prefix** property for the
   website URL, choose the **HTML tag** method, and copy only the `content` value.
   Save it as the repository variable `GOOGLE_SITE_VERIFICATION` (Settings → Secrets
   and variables → Actions → Variables), re-run Publish website, then press Verify.
   Submit `sitemap.xml` and request indexing for both pages. (Done 2026-09-26 with the
   HTML file method instead: `site/googlea6eec9334d18b877.html`. Keep that file, or
   Search Console loses verification.) Also add the site to
   Bing Webmaster Tools (Import from Google Search Console): ChatGPT search and Copilot
   rely on Bing's index, so this is how AI assistants find the guide pages.
5. **Earn links from places learners already look.** Each is a backlink that helps
   ranking and a direct source of users and stars:
   - List the app on AlternativeTo as an alternative to Language Reactor and similar tools
     (ready-to-paste listing in [AI recommendations](ai-recommendations.md#alternativeto-listing)).
   - Propose it to curated lists such as awesome open-source language and immersion lists,
     following each list's contribution rules ([outreach](outreach.md)).
   - Hold broad launches (`r/androidapps`, `r/opensource`, Show HN) for the public Google
     Play `v2.0.0` launch, using the drafts in [launch kit](launch-kit.md) with a short
     native screen recording. Disclose that you built it and ask for feedback, not stars.
6. **Finish the Google Play launch.** The Play build is in closed testing
   ([Discussion #259](https://github.com/hoangkien1703/dual-sub-replay/discussions/259));
   GitHub Releases users update directly via the app's built-in updater.

## After a merge that adds site pages

- **Bing** (Edge, Copilot, ChatGPT search, DuckDuckGo): automatic. The `indexnow` job in
  `.github/workflows/pages.yml` sends changed pages to IndexNow on every deploy.
- **Google**: automatic from `sitemap.xml` and the hreflang links. Optional speed-up:
  Search Console → Sitemaps → resubmit.
- **Brave Search**: manual, done by the agent that opened the PR once it is merged. Brave
  has no submission API, does not support IndexNow, and its form answers server requests
  with a captcha, so it cannot be scripted. Open https://search.brave.com/submit-url in a
  browser and submit each **new** URL once; Brave re-crawls pages it already knows. Say
  in a PR comment which URLs were submitted.

## Measuring

- Search Console → Performance shows queries, impressions, and clicks once indexed.
- Repository Insights → Traffic shows referrers and page views for the last 14 days.
- Release download counts appear on each release's assets (note: cumulative totals include
  auto-updates across patch releases; see [growth plan](growth-plan.md#measuring-real-growth)).

## Keeping the site accurate

- `site/` is committed as plain HTML, CSS, and JS with no GitHub Pages build step.
  Edit the 13 localized home pages in `tools/site_i18n/<lang>.json` (or the shared
  template in `tools/build_site.py`), then run `python3 tools/build_site.py` to
  regenerate all 13 home pages, guide language pickers, and `site/sitemap.xml`.
  Keep FAQ answers identical in visible text and JSON-LD (the generator writes both
  from the same JSON list).
- Guide pages (`learn-english/`, `learn-spanish/`, `learn-german/`, `learn-japanese/`,
  `learn-chinese/`, `dual-subtitles-youtube-android/`, `language-reactor-alternative/`,
  `best-android-apps-learn-languages-youtube/`) each answer one question people ask
  search engines and AI assistants. Add a new one as an English and Vietnamese pair,
  add its slug to `GUIDE_SLUGS` in `tools/build_site.py` (which updates `sitemap.xml`
  and the language picker), and link it from the footers.
- Recheck claims about other products (Language Reactor having no mobile app, Trancy's
  free-plan limits and prices, Dualsub on Firefox for Android) every few months and
  update the "Last checked" line on the comparison page.
- `tools/tests/test_site.py` checks generator freshness (`build_site.py --check`),
  titles, descriptions, canonical and reciprocal hreflang links, language picker links,
  FAQ structured data, local links, the sitemap, `llms.txt`, and that the language list
  matches `TranslationLanguages.kt`.
- Do not add ratings, review counts, or download numbers to structured data unless they
  come from a real, visible source.
