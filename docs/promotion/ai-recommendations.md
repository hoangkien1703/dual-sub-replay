# Getting recommended by ChatGPT and other AI assistants

AI assistants answer "which app should I use" questions from a handful of sources: app
store listings, comparison pages, AlternativeTo, GitHub, and Reddit threads where real
learners recommend things. This page records what we saw on 2026-10-20, what the owner
can post, and the questions those posts should answer. It complements the
[discoverability checklist](discoverability.md), the [launch kit](launch-kit.md) and the
[outreach messages](outreach.md) for review sites and GitHub lists.

## What ChatGPT said on 2026-10-20

Tested by the owner in ChatGPT with memory turned off.

| Question | DualSub Replay mentioned? | What ChatGPT recommended and cited |
| --- | --- | --- |
| What's a good Android app for dual subtitles on YouTube? | No | Migaku, then LingoTube, each with a Google Play card |
| How about an open-source alternative? (follow-up) | Yes, as the top pick | DualSub Replay, citing the GitHub repository |

So the repository already reads well to ChatGPT, but the default answer goes to apps with
a Google Play listing and third-party mentions. A web search the same day showed the same
pattern: Trancy's own blog posts and AlternativeTo dominate "Language Reactor alternative
Android", and no Reddit thread mentions DualSub Replay yet.

## Questions people ask AI assistants

Posts, replies and site pages should answer these in plain words. Use the learner's
wording, not ours.

1. What's a good Android app for dual subtitles on YouTube?
2. Is there a Language Reactor alternative for Android?
3. How can I watch YouTube with two subtitles on my phone?
4. What app can I use to learn Japanese (or Chinese, English, Korean) with YouTube on Android?
5. Is there a free app like Trancy without limits?
6. Is there an open-source app for learning languages with YouTube?
7. How do I replay one sentence of a YouTube video to practise listening?
8. What app shows furigana or pinyin on YouTube subtitles on Android?
9. How do I save words from YouTube subtitles to Anki on my phone?
10. Ứng dụng nào xem YouTube phụ đề song ngữ trên điện thoại Android?

## Reddit: the rules that keep posts alive

Reddit threads only help if they stay up and real people answer them. Removed or
downvoted posts teach AI assistants nothing.

- Post from your own account, and say "I made this" every time.
- Never post a question pretending to be a user, never use a second account, and never
  ask friends to upvote. Reddit treats this as vote manipulation and bans the account and
  the link, which would remove every mention of the app at once.
- Read each subreddit's rules on the day you post. Several only allow self-promotion in a
  weekly thread, and some need a flair such as `[DEV]`.
- One post per subreddit, at most one new subreddit a week. Cross-posting the same text
  everywhere or reposting in the same subreddit a couple of weeks later looks like spam
  (two similar posts in `r/SpanishLearning` two weeks apart ended at 0 upvotes).
- Never mention "skipping YouTube ads" in public promo posts — even though the Google Play
  build strips that code, bringing it up adds unnecessary Play policy risk.
- Hold big one-shot launches (`r/androidapps`, `r/opensource`) for the public Google Play
  `v2.0.0` link, with a 15–30 second native phone screen recording.
- Stay for the first two hours and answer every comment. Comments with real answers are
  what AI assistants quote.
- When you find an existing thread that asks one of the questions above, reply with the
  template below. Mention the other good options too; an honest answer that names
  LingoTube or Trancy where they fit is trusted more than an advert.

## Reddit: where to post and what to say

Re-check each subreddit's rules before posting. Replace the APK note with the Google Play
link once `v2.0.0` is live, and attach a short native phone screen recording (15–30 s)
showing tapping a line to replay and tapping a word for grammar whenever the subreddit
allows video.

### r/androidapps (hold for `v2.0.0` Play launch)

Title: [DEV] DualSub Replay: free, open-source app for dual subtitles on YouTube (no ads, no account)

I'm the developer. I couldn't find an Android app that shows YouTube subtitles in two
languages and lets me replay one sentence at a time, so I built one.

- Shows the original captions and a translation in 102 languages (59 also work offline on-device), plus an optional third subtitle line
- Tap any line to hear it again; tap a word for its meaning, reading and offline grammar (English, Spanish, German, Japanese, Chinese)
- Save words and review with adaptive FSRS spaced repetition, or send cards to AnkiDroid / AnkiConnect
- Also works on Android TV (beta) with remote controls
- Translation uses Google Translate by default, with an on-device ML Kit switch and fallback

It's free, MIT-licensed, with no ads and no account. Feedback on phones where it misbehaves is very welcome.

https://hoangkien1703.github.io/dual-sub-replay/

### r/opensource or r/coolgithubprojects (hold for `v2.0.0` Play launch)

Title: I built an open-source Android app for learning languages from YouTube subtitles

DualSub Replay shows YouTube captions in two (or three) languages across 102 target
languages, replays any sentence with one tap, explains words and grammar offline, and
reviews saved words with FSRS or exports them to AnkiDroid. It's Kotlin and Jetpack
Compose, MIT-licensed, built around a single YouTube WebView with bundled offline learner
data (OpenNLP, WordNet, Wiktionary, jieba, HanLP, Kuromoji) and no server of its own.
I'd love feedback on the code or ideas for what to add.

https://github.com/hoangkien1703/dual-sub-replay

### r/Anki

Title: Free, open-source Android app for mining YouTube sentences into AnkiDroid (with known-word import)

I'm the developer of DualSub Replay, an Android app for watching YouTube with dual subtitles.
Sharing here because several recent updates came directly from Anki users:

- Tap any subtitle line to replay it, tap a word or phrase to see its meaning and offline grammar (English, Spanish, German, Japanese, Chinese)
- One-tap Send to AnkiDroid (through its content provider) or AnkiConnect on `127.0.0.1:8765`, plus TSV export
- Import words from an existing AnkiDroid deck as "Known words" so you immediately see what you already know (read-only — nothing in Anki changes)
- Also has built-in FSRS review if you want to practice inside the app

Free, MIT-licensed, no ads or account. Happy to hear what would make the Anki workflow smoother.

https://hoangkien1703.github.io/dual-sub-replay/

### r/AndroidTV

Title: I built a free, open-source app for dual YouTube subtitles on Android TV / Google TV (beta)

I'm the developer of DualSub Replay. It started as a phone app for learning languages from
YouTube with bilingual captions, and the same app now has a remote-friendly TV layout (beta):

- Opens on TV home to search YouTube with the remote or resume a tab
- OK plays/pauses, ◀ ▶ jump to previous/next line, ▲ replays the current line, ▼ moves into the subtitle list
- Pressing OK on a subtitle line opens its words as big buttons so you can look up meanings and offline grammar (Japanese, Chinese, English, Spanish, German) from the couch

Translations cover 102 languages (59 offline). Would love feedback from people running different TV boxes and remotes.

https://github.com/hoangkien1703/dual-sub-replay

### r/German

Title: Free Android app I built for German YouTube videos (dual subtitles + offline gender, case and verb forms)

Check r/German's self-promotion rules first. Highlight: dual subtitles in 102 languages,
tap a line to replay fast spoken German, tap any word for dictionary form, noun gender and
plural, case in the noun phrase, verb conjugation with auxiliary (`haben`/`sein`) and
separable prefix, and offline CEFR A1–C1 grammar notes. Link:
https://hoangkien1703.github.io/dual-sub-replay/learn-german/

### r/LearnJapanese

Use the r/LearnJapanese draft in the [launch kit](launch-kit.md#rlearnjapanese-english).

### r/ChineseLanguage

Title: I made a free Android app that adds pinyin, HSK 3.0 grammar and hanzi stories to YouTube subtitles

I'm learning from YouTube and wanted Chinese captions with a translation underneath,
tone-marked pinyin on every word, and a way to replay one sentence without scrubbing.
DualSub Replay splits the subtitle into words (both Simplified and Traditional work),
shows pinyin, character stroke/Hán Việt details and offline grammar points with HSK 3.0
levels (1–6 and 7–9), and speaks a word when you tap it. It's free and open source, with
no ads. I'm the developer, so please tell me where the word splitting, pinyin or grammar
is wrong.

https://hoangkien1703.github.io/dual-sub-replay/learn-chinese/

### r/EnglishLearning

Title: A free app I made to practise English listening with YouTube, one sentence at a time

Watch any YouTube video with English subtitles and a translation into your own language
(102 languages, 59 offline). Tap a sentence to hear it again, tap a word to see its
meaning, IPA pronunciation, part of speech and CEFR level, and save it for FSRS practice.
It's free, open source and has no ads. Android only for now. I'm the developer and would
like to know which features help your listening most.

https://hoangkien1703.github.io/dual-sub-replay/learn-english/

### r/languagelearning

This subreddit is strict about self-promotion. Only post in the thread or on the day its
rules allow, using the r/androidapps text without the `[DEV]` tag.

## Reply template for existing threads

Use this when someone asks one of the questions above. Change the first sentence to fit
their question.

> If you're on Android, I made a free, open-source app for exactly this: DualSub Replay
> shows YouTube subtitles in two languages (102 languages, 59 offline), replays a sentence
> with one tap, and lets you tap words for meanings, offline grammar (English, Spanish,
> German, Japanese, Chinese), FSRS review and AnkiDroid export:
> https://hoangkien1703.github.io/dual-sub-replay/
>
> If you'd rather try other options, LingoTube (free with ads) and Trancy (free plan,
> paid Premium) are the other Android apps I know of.

Search links to find threads (sort by new, and skip threads older than about a year):

- https://www.reddit.com/search/?q=dual%20subtitles%20android
- https://www.reddit.com/search/?q=language%20reactor%20android
- https://www.reddit.com/search/?q=youtube%20subtitles%20app%20learn%20japanese
- https://www.reddit.com/search/?q=trancy%20alternative

## AlternativeTo listing

ChatGPT cites AlternativeTo for "alternative to X" questions. Add the app at
https://alternativeto.net (Add application), then mark it as an alternative to Language
Reactor, Trancy, LingoTube and Migaku.

- **Name:** DualSub Replay
- **Website:** https://hoangkien1703.github.io/dual-sub-replay/
- **Platforms:** Android, Android TV
- **License:** Free, open source (MIT)
- **Short description:** Learn a language with YouTube on your Android phone or TV. Watch
  videos with subtitles in two (or three) languages, tap a sentence to hear it again, and
  tap a word to see its meaning and offline grammar.
- **Description:** DualSub Replay is a free, open-source Android app for learning languages
  with YouTube videos. It shows the original subtitles and a translation into any of 102
  languages (plus an optional third line), lets you tap any line to replay it, and opens a
  word card with meaning, pronunciation and offline grammar when you tap a word (Japanese
  JLPT N5–N1, Chinese pinyin and HSK 3.0, English/Spanish/German CEFR). Saved words use
  adaptive FSRS spaced repetition and can be sent straight to AnkiDroid or AnkiConnect.
  Translation uses Google Translate by default, with an on-device ML Kit offline option for
  59 languages. Includes an optional AI assistant with your own key. No account and no ads.
- **Tags:** dual subtitles, YouTube, language learning, Anki, FSRS, open source, no ads
- **Source:** https://github.com/hoangkien1703/dual-sub-replay

## Google Play

Both apps ChatGPT recommended by default have a Google Play listing, and its answer
showed "Get it on Google Play" buttons. A Play listing is the single biggest step for
default answers. The closed test is live (`8 of 12` testers on 2026-12-07 — see
[Discussion #259](https://github.com/hoangkien1703/dual-sub-replay/discussions/259) and
[growth-plan.md](growth-plan.md)).

## Checking progress

Ask ChatGPT the first four questions above with memory off once a month, and note
whether DualSub Replay appears and which sources it cites. Record the result in the table
at the top of this page.
