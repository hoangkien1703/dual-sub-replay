# DualSub Replay launch kit

Use these drafts as starting points. Check each community's current rules, participate genuinely, and disclose that you built the project. Do not post the same wording everywhere.

## Direct links

- Repository: https://github.com/hoangkien1703/dual-sub-replay
- Official APK: https://github.com/hoangkien1703/dual-sub-replay/releases/latest/download/DualSub-Replay.apk
- Latest release: https://github.com/hoangkien1703/dual-sub-replay/releases/latest
- Demo video: https://github.com/hoangkien1703/dual-sub-replay/blob/main/docs/media/dualsub-replay-promo.mp4

## Suggested titles

### English

- I built a free Android app for dual YouTube subtitles and tap-to-replay
- DualSub Replay: learn from YouTube one sentence at a time
- Show HN: DualSub Replay – dual YouTube subtitles and tap-to-replay on Android

### Vietnamese

- Mình làm ứng dụng Android miễn phí để xem phụ đề song ngữ YouTube và chạm để nghe lại
- DualSub Replay: học ngoại ngữ trên YouTube theo từng câu
- Ứng dụng mã nguồn mở với phụ đề song ngữ và dịch ngay trên thiết bị

## Facebook

### English

I built DualSub Replay, a free and open-source Android app for learning languages with YouTube. It keeps original and translated subtitles together (102 languages, 59 offline, plus an optional third line), and you can tap any subtitle line to replay that exact moment. Tap a word for its meaning, pronunciation and offline grammar for English, Spanish, German, Japanese and Chinese, then review saved words with FSRS or send them to AnkiDroid. There is no account, no ads, and no API key needed.

The app is still evolving, especially because YouTube's caption interfaces can change. I would value honest feedback from language learners: what would make this useful in your daily study?

Repository: https://github.com/hoangkien1703/dual-sub-replay
Website: https://hoangkien1703.github.io/dual-sub-replay/

### Vietnamese

Mình vừa làm DualSub Replay, một ứng dụng Android miễn phí và mã nguồn mở để học ngoại ngữ qua YouTube. Ứng dụng hiển thị phụ đề gốc và bản dịch cùng lúc (102 ngôn ngữ, 59 ngoại tuyến, hỗ trợ dòng phụ đề thứ ba); bạn chỉ cần chạm vào một câu để nghe lại đúng thời điểm đó. Chạm vào một từ để xem nghĩa, phát âm và ngữ pháp ngoại tuyến cho tiếng Anh, Tây Ban Nha, Đức, Nhật và Trung, rồi ôn bằng FSRS hoặc gửi sang AnkiDroid. Không quảng cáo, không cần API key hay tài khoản riêng.

Ứng dụng vẫn đang được hoàn thiện, đặc biệt vì giao diện phụ đề nội bộ của YouTube có thể thay đổi. Mình rất mong nhận góp ý thật từ người học ngoại ngữ: điều gì sẽ giúp ứng dụng hữu ích hơn trong việc học hằng ngày của bạn?

Mã nguồn: https://github.com/hoangkien1703/dual-sub-replay
Trang web: https://hoangkien1703.github.io/dual-sub-replay/vi/

Guidance: choose a relevant language-learning or Android group, read its self-promotion rules, use one short demo, and respond to every substantive question. Avoid asking only for stars.

## Reddit

### English

I made an open-source Android app that shows original and translated YouTube captions together. Tapping a subtitle paragraph seeks the same YouTube webpage player back to that moment, which has made sentence repetition much less tedious for me. Translation uses Google Translate by default, or ML Kit on the phone if you turn that off.

The main limitation is that public caption retrieval relies on an undocumented YouTube transcript interface, so I have isolated that code and documented the risk. I would appreciate feedback on the learning flow, subtitle readability, and device compatibility.

Repo and demo: https://github.com/hoangkien1703/dual-sub-replay

### Vietnamese

Mình làm một ứng dụng Android mã nguồn mở để hiển thị đồng thời phụ đề gốc và bản dịch trên YouTube. Khi chạm vào một đoạn phụ đề, ứng dụng tua chính trình phát trên trang YouTube về đúng thời điểm đó, giúp luyện nghe từng câu nhanh hơn. Mặc định dùng Google Dịch, hoặc tắt đi để ML Kit dịch ngay trên điện thoại.

Giới hạn chính là việc lấy phụ đề công khai đang dựa vào một giao diện transcript không chính thức của YouTube; phần này đã được tách riêng và ghi rõ rủi ro. Mình mong nhận góp ý về quy trình học, khả năng đọc phụ đề và độ tương thích thiết bị.

Mã nguồn và demo: https://github.com/hoangkien1703/dual-sub-replay

Guidance: tailor the post to one subreddit, add the required flair, disclose that you are the developer, and lead with a useful technical or learning discussion. Do not cross-post broadly or vote-manipulate.

### r/LearnJapanese (English)

Title: I made a free Android app that explains the grammar in YouTube subtitles as you watch

I built DualSub Replay to study Japanese from YouTube. It shows the Japanese captions with a translation underneath, and tapping a line jumps the video back so you can hear it again. Tapping a word shows its reading, meaning and part of speech, and explains the grammar around it, such as the particle after it or an ending like 〜てくれました. You can save words with their sentence and review them later or export them to Anki.

It is free, open source and has no account or ads. It is an APK from GitHub, not Google Play yet. I am the developer and would like to hear where the grammar explanations are wrong or missing.

https://github.com/hoangkien1703/dual-sub-replay

Guidance: check the subreddit's current self-promotion rules (some only allow it in a weekly thread) and post a short screen recording of tapping a word.

## Show HN (hold for `v2.0.0` Google Play launch)

### English

Title: Show HN: DualSub Replay – dual YouTube subtitles and tap-to-replay on Android

DualSub Replay is a free, open-source Android app I built for sentence-by-sentence language learning with YouTube. It uses one embedded YouTube webpage player, displays original and translated captions together (102 languages, 59 offline via ML Kit, plus an optional third line), lets a learner tap a subtitle line to seek that same player back to its start, and explains word forms and grammar offline for English, Spanish, German, Japanese and Chinese. Saved words use adaptive FSRS spaced repetition or export straight to AnkiDroid / AnkiConnect. The same app also has a remote-friendly Android TV layout (beta).

The project is Kotlin/Jetpack Compose with no backend server and no required API key (the optional AI assistant uses the user's own key). Caption retrieval is deliberately isolated because it depends on YouTube's undocumented transcript interface. I would especially value feedback about the single-player architecture, caption resilience, and whether the interaction is useful for real study.

https://github.com/hoangkien1703/dual-sub-replay

### Vietnamese reference

DualSub Replay là ứng dụng Android miễn phí, mã nguồn mở để học ngoại ngữ theo từng câu trên YouTube. Ứng dụng dùng một trình phát trang web YouTube duy nhất, hiển thị phụ đề gốc cùng bản dịch (102 ngôn ngữ, 59 ngoại tuyến, hỗ trợ thêm dòng phụ đề thứ ba), chạm vào câu để nghe lại, phân tích từ loại và ngữ pháp ngoại tuyến (Anh, Tây Ban Nha, Đức, Nhật, Trung), ôn tập FSRS và xuất sang AnkiDroid.

Guidance: submit the repository URL (add the Google Play link in the top comment once live), stay available for technical questions, and avoid marketing language or hashtags. Never mention ad-skipping. Show HN works best as a candid explanation of what was built, how it works, and what remains imperfect.

## Vietnamese tech and language communities

Good places for the `v2.0.0` launch (write a fresh, natural post for each — do not copy-paste identically):

- **Tinh tế / Viblo:** focus on the engineering story (Kotlin + Jetpack Compose, single WebView, offline OpenNLP/WordNet/jieba/HanLP data without a backend server, FSRS, open source under MIT) and attach a 20-second screen recording.
- **IELTS / JLPT / HSK / tiếng Đức / tiếng Tây Ban Nha Facebook groups:** lead with the learner problem (stopping to copy words breaks focus; Language Reactor doesn't have an Android app) and attach a real video showing a clip in that exact language.

## Short vertical videos (TikTok / Shorts / Reels)

Raw 15–30 second phone screen recordings often outperform polished animations. Show the real tap-to-replay and word-card grammar flow in the first 3 seconds.

- **Hook 1 (English):** "Language Reactor doesn't work on Android, so I built a free open-source app that does."
- **Hook 2 (Vietnamese):** "Xem YouTube song ngữ trên Android miễn phí, không quảng cáo, chạm vào từ ra luôn ngữ pháp và lưu sang Anki."
- **Hook 3 (Japanese / Chinese / German / Spanish):** Record one fast native sentence, tap the line twice to replay it, tap the hardest word to reveal its offline JLPT / HSK 3.0 / CEFR grammar note, and tap **Save**.

## LinkedIn and X

### LinkedIn English

I built DualSub Replay, a free and open-source Android app that turns captioned YouTube videos into a sentence-by-sentence language-learning experience.

• Original and translated subtitles together (102 languages, 59 offline, optional 3rd line)
• Tap any subtitle line to replay it
• Tap a word for meaning, pronunciation and offline grammar (English, Spanish, German, Japanese, Chinese)
• FSRS spaced repetition, AnkiDroid export, and Android TV support (beta)
• Kotlin, Jetpack Compose, and one persistent YouTube WebView — no ads, no account, no server

Demo, source, and download: https://github.com/hoangkien1703/dual-sub-replay

I would love practical feedback from Android developers and language learners.

### LinkedIn Vietnamese

Mình vừa hoàn thiện DualSub Replay, một ứng dụng Android miễn phí và mã nguồn mở giúp biến video YouTube có phụ đề thành trải nghiệm học ngoại ngữ theo từng câu.

• Phụ đề gốc và bản dịch hiển thị cùng nhau (102 ngôn ngữ, 59 ngoại tuyến, hỗ trợ dòng thứ ba)
• Chạm vào câu phụ đề để nghe lại ngay
• Chạm vào từ để xem nghĩa, phát âm và ngữ pháp ngoại tuyến (Anh, Tây Ban Nha, Đức, Nhật, Trung)
• Ôn tập FSRS, xuất sang AnkiDroid và hỗ trợ Android TV (beta)
• Kotlin, Jetpack Compose và một YouTube WebView duy nhất — không quảng cáo, không cần tài khoản

Demo, mã nguồn và tải về: https://github.com/hoangkien1703/dual-sub-replay

Mình rất mong nhận góp ý thực tế từ cộng đồng Android và người học ngoại ngữ.

### X English

I built DualSub Replay: a free, open-source Android app for dual YouTube subtitles (102 languages), one-tap sentence replay, offline grammar for 5 languages, FSRS review and Anki export. Demo + source: https://github.com/hoangkien1703/dual-sub-replay

### X Vietnamese

Mình làm DualSub Replay: ứng dụng Android miễn phí, mã nguồn mở với phụ đề song ngữ YouTube (102 ngôn ngữ), chạm để nghe lại từng câu, tra ngữ pháp ngoại tuyến 5 ngôn ngữ và xuất sang Anki. Demo + mã nguồn: https://github.com/hoangkien1703/dual-sub-replay

Guidance: use the social card or a short native video, add a personal lesson learned, and keep the call to action focused on feedback.

## Hashtags

Use no more than three or four when the platform supports them.

- English: `#AndroidDev` `#LanguageLearning` `#OpenSource` `#Kotlin`
- Vietnamese: `#HocNgoaiNgu` `#Android` `#MaNguonMo` `#Kotlin`

## Posting checklist

- Re-check the destination's rules and title format on posting day.
- Test the repository, website, release, and demo links.
- Use a fresh 15–30 s native screen recording whenever video is allowed (and the social card for link previews).
- Never copy-paste identical wording across subreddits or repost in the same subreddit within weeks.
- Never mention skipping YouTube ads in public promo posts.
- Disclose that you are the developer and describe known limitations honestly.
- Ask for specific feedback, not votes or stars.
- Reply constructively and record recurring feedback as genuine issues only when appropriate.
