# Optional accounts and sync: plan and growth steps

## Status

Draft (plan). The owner decided the direction on 2026-12-07: **Supabase, built after the v2.0.0 public
Play launch**. Only the first prep step is done ([saved-words sync prep](2026-12-07-saved-words-sync-prep.md)).
Each later phase gets its own spec before coding. Full research report (backends, costs, sources):
https://claude.ai/artifact/W9WCMkiwdueDbZZhwhU96d

**Replaced on 2026-12-20 (owner: "Follow the new backend").** Where this plan and the new Play sync backend
differ, the backend wins ([PR 510](https://github.com/hoangkien1703/dual-sub-replay/pull/510)):

- **Play build only.** Sign-in and cloud sync come to the Google Play build first, now, not after the v2.0.0
  launch. The GitHub-build accounts beta (phase 3) is dropped.
- **Google sign-in only** for the first beta. No email + password, still no phone/SMS.
- **200 cloud words to start.** Up to 200 saved words sync; extra words stay on the phone. Local words, local
  study and manual backup stay unlimited and work with no account. The cloud limit may change after storage
  and traffic are measured.
- **Unchanged:** accounts stay optional, "Get started" never asks for one, and no billing or paid perks are in
  this step.

The rest of this page is the original 2026-12-07 plan, kept for its research and growth steps.

## Decisions (owner, 2026-12-07)

- **Backend:** Supabase (Auth + Postgres + Edge Functions). Runner-up: Firebase. Cheapest later option for
  word data: Cloudflare Workers + D1.
- **Accounts are optional and free forever.** "Get started" never asks for an account. Signing in only adds
  sync and backup. Every feature works without an account.
- **Sign-in methods** (replaced on 2026-12-20: Google only for the first beta)**:** Google (Credential Manager picker; browser flow on phones without Google Play
  services) and email + password. **No phone/SMS sign-in**: about $0.12 per SMS to Vietnam, Vietnam blocks
  unregistered senders, and SMS sign-up pages attract SMS-pumping fraud. Passkeys later.
- **Timing:** after v2.0.0 is public, so the launch review does not also cover accounts. (Replaced on
  2026-12-20: Play build sync work started before the launch.)
- **Word sync is unlimited for everyone** (replaced on 2026-12-20: 200 cloud words to start)**.** Saved words, Practice state and settings sync with no free/paid
  difference: about 1.5 KB per word, so even 1,000 words cost about $0.0002 a month on Supabase Pro. One
  very high safety limit applies to every account alike (for example 50,000 words) to stop bots and abuse.
- **Supporter perk: clip and picture sync.** Anki sentence clips and pictures (about 25 KB each, roughly 20
  times a word) sync only for supporters, because they cost real storage. Free users keep them on the phone
  as today; nothing existing moves behind payment.

## Phases

1. **Done: local prep.** `vocabulary.db` v2 keeps `updated_at` per word and `deleted_words` records.
2. **v2.0.0 public Play launch.** No accounts in it.
3. **Accounts (beta) in the GitHub build.** (Dropped on 2026-12-20: sync is Play build only.) Supabase Free project; first screen; avatar button; Account
   page; sync of saved words, Practice state and shareable settings; delete account in the app and on the
   web. The Play build leaves the code out (like Bilibili) until phase 4.
4. **Accounts in the Play build.** Update the Data safety form, privacy policy (`PRIVACY.md` + site) and
   the account-deletion web page first. Move to Supabase Pro here for daily backups.
5. **Browser extension sign-in and sync.** Same account, same tables.
6. **Supporter tiers and AI credits** ([supporter plan report](https://claude.ai/artifact/44c3PZkZvULmCWhGuhtLCG)):
   Play purchase checks, Real-time Developer Notifications, credit ledger and AI proxy as Supabase Edge
   Functions; Play Integrity on the AI proxy.
   Supporters also get sentence clip and picture sync (Supabase Storage, per-user folders with the same
   own-rows-only rule).

## How it looks

- **First screen, new installs only:** logo, name, tagline, **Get started** (primary) and **I already
  have an account** (outlined). Existing users never see it (same migration rule as `guide_completed`).
  No "create an account?" step after Get started and no reminders later.
- **Drawer header:** a round avatar button left of the mail icon (person icon when signed out, photo or
  initial when signed in). The avatar, the logo and the app name all open the Account page. No
  "My Account" row, and Account is not merged into Progress.
- **Settings:** an "Account & sync" sub-page that opens the same Account page (found by Settings search).
- **Account page:** photo, name, email; a sync status line only while it matters; Sync now; Sign out
  (asks once: keep or remove this phone's words, default keep); Delete account.
- **YouTube stays a separate sign-in.** Google blocks its sign-in inside WebViews, and our token cannot
  create YouTube's web cookies.

## Sync rules

- Local first: the phone is the source of truth and works offline; the server is a copy devices meet at.
- Sync on app open, a few seconds after a change, and when the app goes to the background.
- Per word, the newer `updated_at` wins. For Practice (FSRS) state, the latest review wins. Deletion
  records keep deleted words deleted.
- First sign-in on a phone with words: merge both sides, never ask "replace?".
- Settings: SHARE and BACKUP scopes from `SETTING_SPECS` sync; NEVER scope (API keys, sign-ins, AI custom
  address) never leaves the phone.
- Keep every server read and write behind one sync interface in the app, so word storage can move to
  another backend (growth step 3) without touching the UI.

## Growth steps when we have more users and no income yet

Words always stay on the phone, so hitting a limit never loses data or locks anyone out. Check the
Supabase usage page monthly once accounts ship; Supabase also emails before a limit is reached.
Estimates below use about 700 bytes per saved word (measured 2026-12-07), about 1.5 KB per word in the
database with review history, and about 1 KB with only the latest state.

| Step | Do this when | What to do | Cost | Rough room |
| --- | --- | --- | --- | --- |
| 0 | Accounts launch | Supabase Free, sync full review history | $0 | 500 MB: about 1,500 to 6,000 signed-in users |
| 1 | Database passes about 350 MB (70% of 500 MB) | Sync only each word's latest Practice state, drop the server review log | $0 | About 2,300 to 9,000 signed-in users |
| 2 | Database passes 350 MB again | Keep Supabase only for sign-in (free to 50,000 monthly users); move word data to Cloudflare D1 (5 GB free) behind a small Worker that checks the Supabase sign-in token | $0 (Workers Paid $5 only past 100,000 requests a day) | About 25,000 to 90,000 signed-in users |
| 3 | D1 passes about 3.5 GB, or supporters already pay $25+/month | Supabase Pro (8 GB, daily backups), or self-host Supabase on a VPS | $25/month, or about $5 to $6 for a VPS | About 16 times step 0 on Pro |

Rules for every step:

- Never cap free accounts (word limits, sync limits) beyond the shared abuse limit. Free forever stays.
- Never move secrets into the app or the repo to save money.
- Before money is involved (phase 6), be on a plan with backups (step 3), whatever the size.
- Re-check prices before each step; the numbers above are from 2026-12-07.

## Open source: what is public and what stays secret

| Item | Where | Public? |
| --- | --- | --- |
| Supabase project URL, publishable (anon) key | App + repo | Yes, by design |
| Google Web and Android OAuth client IDs | App + repo | Yes (Android IDs are tied to our package + signing key) |
| Users' passwords | Supabase Auth, hashed | Never in our code, repo or logs |
| Supabase secret (service role) key | Supabase dashboard + GitHub Actions secrets | Never |
| Google OAuth client secret | Supabase Google provider page | Never |
| Play service-account key, SMTP password, AI keys for credits | Supabase function secrets | Never |

Every table has Row Level Security ("a user reads and writes only rows with their own `user_id`"), with a
CI check that fails if any table has it off. Ledger and subscription tables accept writes from server
functions only.

## Play and Google checklist (before phase 4)

- [ ] Delete account in the app (Account page), deleting server rows and the Auth user.
- [ ] Delete-account web page (EN + VI) linked in Play Console.
- [ ] Data safety form: email, name, photo; saved words and study history; deletable.
- [ ] Privacy policy section on accounts: what syncs, where, how long, how to delete.
- [ ] App access: give reviewers a test account.
- [ ] One Android OAuth client per package + signing key: GitHub release, Play App Signing, preview, debug.
- [ ] Own email sender (Supabase's built-in one allows 2 emails per hour) and a CAPTCHA on sign-up.

## Acceptance criteria (for this plan)

- [x] Decision, phases, growth steps with triggers, secrets table and Play checklist written down.
- [ ] Each phase links its own spec when it starts.
