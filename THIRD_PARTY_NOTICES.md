# Distribution and source notices

Linami copyright (c) 2026 Hoang Trung Kien. Original repository source is released under the [MIT License](LICENSE).

Offline video downloading (`yt-dlp`, `FFmpeg`), local media playback (`Media3`), and `WorkManager` were removed to simplify the app and drastically reduce APK size.

## Historical release notices (v0.9.7 and earlier)

For historical releases (v0.9.7 and earlier) that bundled the optional downloader:
- Combined applications were distributed under GNU GPL version 3.
- `io.github.junkfood02.youtubedl-android:library:0.18.1` and `:ffmpeg:0.18.1`: GPL-3.0 Android wrapper, by yausername, JunkFood02, xibr, and contributors. [Versioned source](https://github.com/yausername/youtubedl-android/tree/0.18.1), [source archive](https://github.com/yausername/youtubedl-android/archive/refs/tags/0.18.1.tar.gz), [license](https://github.com/yausername/youtubedl-android/blob/0.18.1/LICENSE).
- Upstream terms for bundled yt-dlp, CPython, QuickJS, FFmpeg continue to apply for those releases. [Python build instructions](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_PYTHON.md) and [FFmpeg build instructions](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_FFMPEG.md) describe the build process.
- Media3 ExoPlayer/UI 1.5.1 and WorkManager 2.10.1: Android Open Source Project contributors, Apache-2.0. Sources from Google Maven and [AndroidX](https://android.googlesource.com/platform/frameworks/support/).

## Current dependencies

Current releases bundle only:
- AndroidX / Jetpack Compose libraries: Apache-2.0.
- Google ML Kit Translate: Google APIs Terms of Service / Apache-2.0.
- Mozilla Bergamot translator (GitHub build only; `libdualsub_bergamot.so`, `arm64-v8a`, compiled from [mozilla/translations](https://github.com/mozilla/translations) commit `69455acaecbe8650cdba988dbcf7c10ca20e7c48` and [PCRE2](https://github.com/PCRE2Project/pcre2) `pcre2-10.44` via `tools/build_bergamot.sh`, for offline Azerbaijani, Bosnian, Basque, Malayalam, Serbian, and Uyghur on 64-bit devices): Bergamot translator and on-demand Firefox Translations models under [Mozilla Public License 2.0](https://www.mozilla.org/en-US/MPL/2.0/); Marian NMT under MIT; ssplit-cpp, SentencePiece, and Ruy under Apache-2.0; PCRE2 under BSD-3-Clause with the PCRE2 exception.
- Google ML Kit text recognition through Google Play services (`com.google.android.gms:play-services-mlkit-text-recognition*`; the model is downloaded by Play services, not bundled): ML Kit Terms of Service / Google APIs Terms of Service.
- Square OkHttp: Apache-2.0. It includes the [Public Suffix List](https://publicsuffix.org), under the [Mozilla Public License 2.0](https://mozilla.org/MPL/2.0/).
- Google Play In-App Updates (`com.google.android.play:app-update`, Google Play build only): Play Core Software Development Kit Terms of Service ([terms](https://developer.android.com/guide/playcore#license)).
- Kotlin / Coroutines: Apache-2.0.
- Kuromoji 0.9.0 (`com.atilika.kuromoji:kuromoji-ipadic`, code only): Apache-2.0, copyright 2010-2015 Atilika Inc. and contributors. Its license and notice files are kept in the APK under `META-INF/`.

- English learner data (data files only, no library code), taken at build time from Maven Central into the APK's `assets/learner-data/` (the three OpenNLP models, here and under Spanish, are changed: the build repacks them into `en-pos.zip`, `es-pos.zip` and `de-pos.zip` with sorted names and weights rounded to 1/2048, see `app/learner-data-packing.gradle.kts`):
  - Apache OpenNLP's English part-of-speech model (`opennlp-en-ud-ewt-pos-1.3-2.5.4.bin` in `org.apache.opennlp:opennlp-models-pos-en:1.3.0`): Apache-2.0, copyright The Apache Software Foundation. It was trained on the Universal Dependencies English Web Treebank (CC BY-SA 4.0); the Apache OpenNLP project releases the trained model under Apache-2.0.
  - Apache OpenNLP's German part-of-speech model (`opennlp-de-ud-gsd-pos-1.3-2.5.4.bin` in `org.apache.opennlp:opennlp-models-pos-de:1.3.0`): Apache-2.0, copyright The Apache Software Foundation. It was trained on the Universal Dependencies German GSD treebank (CC BY-SA 4.0; Google dropped the NC restriction for the UD annotations); the Apache OpenNLP project releases the trained model under Apache-2.0.
  - WordNet 3.1's single-word lists and irregular-form lists (`index.*` and `*.exc` in `net.sf.extjwnl:extjwnl-data-wn31:1.2`), reduced to words and their parts of speech: WordNet License, WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved. The licence text is on the app's licence screen.
- English IPA (`app/src/main/learner-data/en-ipa.txt`, made by `tools/english/build_english_ipa.py`): American English pronunciations from [open-dict-data/ipa-dict](https://github.com/open-dict-data/ipa-dict) `en_US.txt` (MIT, Copyright (c) 2016 dohliam), which comes from [cmudict-ipa](https://github.com/lingz/cmudict-ipa) (MIT, Copyright (c) 2016 Lingliang Zhang), a conversion of the [CMU Pronouncing Dictionary](https://github.com/cmusphinx/cmudict) (Copyright (C) 1993-2015 Carnegie Mellon University, BSD-style licence; its text is on the licence screen). Only the words of the English OpenSubtitles 2018 top 50,000 list of [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords) (CC BY-SA 4.0) are kept, so the file is shared under CC BY-SA 4.0.
- English word parts (2026-12-21, GitHub build only for now): the prefixes, suffixes and roots with their English and Vietnamese meanings (`app/src/main/learner-data/en-affixes.txt`) are written for this app (MIT); no list from a dictionary, textbook or website was copied. `en-word-parts.txt`, which says which words split into which parts, is made by `tools/english/build_english_word_parts.py` from that list, checked against WordNet 3.1's word lists, derivation links, antonyms and definitions (WordNet License; no WordNet text is written out), for the words of the English OpenSubtitles 2018 top 50,000 list of [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords) (CC BY-SA 4.0), so it is shared under CC BY-SA 4.0.
- English word levels (`app/src/main/learner-data/en-levels.txt`, packaged in the same folder) come from the CEFR-J Wordlist Version 1.5, compiled by Yukio Tono, Tokyo University of Foreign Studies ([cefr-j.org](http://www.cefr-j.org/download.html), via [Open Language Profiles](https://github.com/openlanguageprofiles/olp-en-cefrj)), reduced to word, part of speech and level. The CEFR-J vocabulary and grammar profiles may be used for research and commercial purposes with no charge, provided the dataset is cited. The CEFR levels of the English grammar points follow the CEFR-J Grammar Profile Version 20180315 (only the levels are used; the profile is not part of the app).

- Spanish learner data (data files only, no library code):
  - Apache OpenNLP's Spanish part-of-speech model (`opennlp-es-ud-gsd-pos-1.3-2.5.4.bin` in `org.apache.opennlp:opennlp-models-pos-es:1.3.0`), repacked at build time into `assets/learner-data/` as above: Apache-2.0, copyright The Apache Software Foundation. It was trained on the Universal Dependencies Spanish GSD treebank (CC BY-SA 4.0); the Apache OpenNLP project releases the trained model under Apache-2.0.
  - Spanish verbs with their irregular forms and Spanish nouns, adjectives and other words with their irregular plurals and feminines (`app/src/main/learner-data/es-verbs.txt` and `es-words.txt`), made by `tools/spanish/build_spanish_data.py` from [Wiktionary](https://es.wiktionary.org/) entries as extracted by [Wiktextract](https://github.com/tatuylonen/wiktextract) ([kaikki.org](https://kaikki.org/dictionary/Spanish/), English Wiktionary), ranked by the Spanish OpenSubtitles 2018 frequency list of [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords). Wiktionary text is licensed CC BY-SA 4.0 by its contributors, and FrequencyWords' content is CC BY-SA 4.0; these two files are licensed CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/).
  - German verbs with their irregular principal parts and German nouns and adjectives with their genders, genitives, plurals and irregular comparatives (`app/src/main/learner-data/de-verbs.txt` and `de-words.txt`), made by `tools/german/build_german_data.py`. Source: [English Wiktionary](https://en.wiktionary.org/) entries (text by the contributors named in each entry's history, dual-licensed [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) and GFDL; see https://en.wiktionary.org/wiki/Wiktionary:Copyrights) as extracted by [Wiktextract](https://github.com/tatuylonen/wiktextract) (software under the MIT licence; the extract used is [kaikki.org's German dictionary](https://kaikki.org/dictionary/German/), a stable copy of the reused entries). **Changes made:** only inflection facts (principal parts, genders, genitives, plurals, comparatives) were kept, in a compact format, for the most frequent words; no definition or example text is included. The words were ranked by the German OpenSubtitles 2018 frequency list of [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords) (content CC BY-SA 4.0 per its README), which counts words in the [OpenSubtitles](http://www.opensubtitles.org/) corpus ([OPUS OpenSubtitles2018](http://opus.nlpl.eu/OpenSubtitles2018.php); Pierre Lison and Jörg Tiedemann, "OpenSubtitles2016: Extracting Large Parallel Corpora from Movie and TV Subtitles", LREC 2016). The corpus states no licence of its own, only a request for this link and citation; the app contains no subtitle text, only the order that count gave. Wiktextract asks for the citation Tatu Ylonen, "Wiktextract: Wiktionary as Machine-Readable Structured Data", LREC 2022, pp. 1317-1325. These two files are licensed CC BY-SA 4.0 (ShareAlike) and stay separate from the app's code licence. The files' headers record the SHA-256 of the exact inputs. `app/src/test/resources/de-*-golden.tsv` are test fixtures taken from the same extract under the same licence.

- Chinese learner data (data files only, no library code), copied at build time from Maven Central into the APK's `assets/learner-data/`:
  - jieba's Chinese word list (`dict.txt` in `com.huaban:jieba-analysis:1.0.2`, an Apache-2.0 jar): MIT, copyright (c) 2013 Sun Junyi. The app keeps the words seen at least 4 times, sorted.
  - HanLP's pinyin and Chinese script conversion tables (`pinyin.txt`, `t2s.txt`, `s2t.txt`, `t2tw.txt` in `com.hankcs:hanlp:portable-1.8.6`): Apache-2.0, copyright hankcs.

The HSK levels of the Chinese grammar points are taken from the grammar syllabus and word list of the *Chinese Proficiency Grading Standards for International Chinese Language Education* (GF0025-2021), as published in [ivankra/hsk30](https://github.com/ivankra/hsk30) (MIT). Only the level numbers are used; the lists are not part of the app.

- Japanese kanji data (data files only, `app/src/main/learner-data/`, made by `tools/kanji/build_kanji_data.py`):
  - `ja-kanji.txt` (readings, meanings, stroke counts, grades and Hán Việt readings of the 2,136 jōyō and 863 jinmeiyō kanji) comes from [KANJIDIC2](https://www.edrdg.org/kanjidic/kanjidic2.xml.gz) database version 2026-296, Copyright James William Breen and the Electronic Dictionary Research and Development Group, used under [CC BY-SA 4.0](https://www.edrdg.org/edrdg/licence.html). Fifteen Hán Việt readings KANJIDIC2 gives for another form of the character are corrected (listed in the build script). Each kanji's parts in the same file come from KanjiVG.
  - `ja-kanji-strokes.txt` (stroke order paths) comes from [KanjiVG](https://kanjivg.tagaini.net) release r20260714, Copyright Ulrich Apel and contributors, used under CC BY-SA 3.0. The APK holds it packed as `ja-kanji-strokes.bin` (positions rounded to 1/100, made by `app/learner-data-packing.gradle.kts`).
  - Both files are adaptations shared under the same licences (CC BY-SA 4.0 and CC BY-SA 3.0); the app's code stays MIT. `ja-radicals.txt` (the 214 Kangxi radicals' names) and the memory stories `ja-kanji-stories-en.txt` and `ja-kanji-stories-vi.txt` are written for this app (MIT). No mnemonics from WaniKani, Koohii, Kanji alive or other sources are used.

- Chinese character data (data files only, `app/src/main/learner-data/`, made by `tools/hanzi/build_hanzi_data.py`):
  - `zh-hanzi-strokes.txt` (stroke outlines and centre lines of the 3,000 HSK 3.0 characters and their traditional forms) comes from [Make Me a Hanzi](https://github.com/skishore/makemeahanzi)'s `graphics.txt`, derived from the fonts AR PL KaitiM GB and AR PL UKai, Copyright 1999 Arphic Technology Co., Ltd., used and shared under the Arphic Public License (text in `app/src/main/assets/licenses/hanzi.txt`). The file says how it was changed. The APK holds the same strokes packed as `zh-hanzi-strokes.bin` (made by `app/learner-data-packing.gradle.kts`), and `hanzi.txt` says so and where the readable file is.
  - `zh-hanzi.txt` (pinyin, meanings, radicals, parts with the meaning and sound part) comes from Make Me a Hanzi's `dictionary.txt` (Copyright Shaunak Kishore, derived from Unihan and CJKlib), used and shared under the GNU LGPL 3.0 or later, with HSK 3.0 levels and words from [ivankra/hsk30](https://github.com/ivankra/hsk30) (MIT, Copyright 2023 Ivan Krasilnikov) and traditional forms from Unihan (Unicode License).
  - `zh-hanviet.txt` (Hán Việt readings) comes from KANJIDIC2 (CC BY-SA 4.0, credited above) and Unihan, with about 170 readings checked and corrected by hand (listed in the build script); it is shared under CC BY-SA 4.0.
  - The memory stories `zh-hanzi-stories-en.txt` and `zh-hanzi-stories-vi.txt` are written for this app (MIT), some starting from the app's own kanji stories. No mnemonics from Remembering the Hanzi, Mandarin Blueprint, Outlier, Skritter or other sources are used. Simplified radical forms (钅, 鸟 …) were added to `ja-radicals.txt`.

Study tools (2026-10-20) include no third-party code or data. Load captions with a page token (beta) follows the proof-of-origin token flow that LuanRT's [BgUtils](https://github.com/LuanRT/BgUtils) (MIT) documents, written for this app; it uses YouTube's own public web values that the web player sends. Send to AnkiDroid talks to AnkiDroid's public content provider directly, without the AnkiDroid API library. Send to AnkiConnect (2026-10-23) speaks AnkiConnect's public JSON protocol to the phone's own address; no code of AnkiConnect or AnkiConnect Android (GPL-3.0) is used. The play modes, known words and blur box are ideas seen in Migaku and jidoujisho (GPL-3.0); none of their code, assets, data, keys or endpoints are used.

The app's licence screen (Settings → Licenses) shows the MIT licence, the libraries and data above with the Apache-2.0 text, jieba's MIT notice and the WordNet License, the Spanish Wiktionary and FrequencyWords credits, the English IPA credits with the ipa-dict and cmudict-ipa MIT notice and the CMU Pronouncing Dictionary licence, the English word parts credits, the KANJIDIC2 and KanjiVG credits, the Chinese character data credits with the Arphic Public License and the GNU LGPL, and the ML Kit translation terms; the Google Play build adds the Play Core terms for its in-app updates library.

## LRCLIB lyrics (asked for after a tap)

"Get real lyrics" on a song asks [LRCLIB](https://lrclib.net), a free, open database of synced lyrics, for the song's timed lyrics. The app does not include or redistribute the database, keeps a matched song's lyrics in its private cache only, and uses no LRCLIB code. Lyrics belong to their rights holders.

## SponsorBlock segments (asked for while a video plays)

Settings → Ads & sponsors → Skip sponsors (GitHub build only) uses sponsor segments from [SponsorBlock](https://sponsor.ajay.app) by Ajay Ramachandran and contributors. The app asks SponsorBlock's public API for the open video's segments, keeps them in memory only, and does not include or redistribute the database. SponsorBlock's data is licensed under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/); no SponsorBlock code is used.

## Japanese dictionary (downloaded on first use)

The IPADIC dictionary that Kuromoji uses is not bundled in the APK. The first time Japanese subtitles load, the app downloads the same `kuromoji-ipadic-0.9.0.jar` from Maven Central, checks its size and SHA-256, and stores it in the app's private storage (see [PRIVACY.md](PRIVACY.md)). The jar contains data from `mecab-ipadic-2.7.0-20070801` ([source archive](http://atilika.com/releases/mecab-ipadic/mecab-ipadic-2.7.0-20070801.tar.gz)), distributed under this notice:

    Nara Institute of Science and Technology (NAIST),
    the copyright holders, disclaims all warranties with regard to this
    software, including all implied warranties of merchantability and
    fitness, in no event shall NAIST be liable for
    any special, indirect or consequential damages or any damages
    whatsoever resulting from loss of use, data or profits, whether in an
    action of contract, negligence or other tortuous action, arising out
    of or in connection with the use or performance of this software.

    A large portion of the dictionary entries
    originate from ICOT Free Software.  The following conditions for ICOT
    Free Software applies to the current dictionary as well.

    Each User may also freely distribute the Program, whether in its
    original form or modified, to any third party or parties, PROVIDED
    that the provisions of Section 3 ("NO WARRANTY") will ALWAYS appear
    on, or be attached to, the Program, which is distributed substantially
    in the same form as set out herein and that such intended
    distribution, if actually made, will neither violate or otherwise
    contravene any of the laws and regulations of the countries having
    jurisdiction over the User or the intended distribution itself.

    NO WARRANTY

    The program was produced on an experimental basis in the course of the
    research and development conducted during the project and is provided
    to users as so produced on an experimental basis.  Accordingly, the
    program is provided without any warranty whatsoever, whether express,
    implied, statutory or otherwise.  The term "warranty" used herein
    includes, but is not limited to, any warranty of the quality,
    performance, merchantability and fitness for a particular purpose of
    the program and the nonexistence of any infringement or violation of
    any right of any third party.

    Each user of the program will agree and understand, and be deemed to
    have agreed and understood, that there is no warranty whatsoever for
    the program and, accordingly, the entire risk arising from or
    otherwise connected with the program is assumed by the user.

    Therefore, neither ICOT, the copyright holder, or any other
    organization that participated in or was otherwise related to the
    development of the program and their respective officials, directors,
    officers and other employees shall be held liable for any and all
    damages, including, without limitation, general, special, incidental
    and consequential damages, arising out of or otherwise in connection
    with the use or inability to use the program or any product, material
    or result produced or otherwise obtained by using the program,
    regardless of whether they have been advised of, or otherwise had
    knowledge of, the possibility of such damages at any time during the
    project or thereafter.  Each user will be deemed to have agreed to the
    foregoing by his or her commencement of use of the program.  The term
    "use" as used herein includes, but is not limited to, the use,
    modification, copying and distribution of the program and the
    production of secondary products from the program.

    In the case where the program, whether in its original form or
    modified, was distributed or delivered to or received by a user from
    any person, organization or entity other than ICOT, unless it makes or
    grants independently of ICOT any specific warranty to the user in
    writing, such person, organization or entity, will also be exempted
    from and not be held liable to the user for any such damages as noted
    above as far as the program is concerned.

## Obtain and build this application's source

The complete application source and build scripts are available without charge at https://github.com/hoangkien1703/dual-sub-replay. For a PR preview, select the PR's exact commit; for a tagged release, select that tag. GitHub provides downloadable source archives for both commits and tags. Keep these source links beside redistributed APKs and retain upstream notices and access to the corresponding dependency sources.

Use JDK 17, Android SDK 36, and the committed Gradle wrapper. Run `bash ./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`. Dependencies are pinned in `app/build.gradle.kts` and resolved from Maven Central/Google Maven. Building a modified debug APK requires no production signing key. Install with Android's normal APK installation flow or `adb install`; uninstall a differently signed build first if Android reports a signature mismatch (uninstalling erases local data).

The release signing keys are not necessary to build or install modified versions. This application does not restrict installation of user-built variants.

## Website (`site/`)

The website on GitHub Pages serves these files from `site/` (they are not part of the APK):
- GSAP 3.13.0 with ScrollTrigger (`site/vendor/gsap.min.js`, `ScrollTrigger.min.js`, from the `gsap` npm package): copyright GreenSock, Inc. (Webflow), under GSAP's Standard "No Charge" License ([terms](https://gsap.com/standard-license)). This is a free licence but not an OSI open-source licence.
- Lenis 1.3.4 (`site/vendor/lenis.min.js`, from the `lenis` npm package): MIT, copyright darkroom.engineering. Licence in `site/vendor/LICENSE-lenis.txt`.
- Inter (`site/fonts/inter-*.woff2`, from `@fontsource/inter`): SIL Open Font License 1.1, copyright The Inter Project Authors. Licence in `site/fonts/LICENSE-Inter.txt`.
- Plus Jakarta Sans (`site/fonts/plus-jakarta-sans-*.woff2`, from `@fontsource/plus-jakarta-sans`): SIL Open Font License 1.1, copyright The Plus Jakarta Sans Project Authors. Licence in `site/fonts/LICENSE-PlusJakartaSans.txt`.

## Browser extension (`browser-extension/`)

The Chrome extension carries these data files (the first two are copies of the app's own):

- **English word levels** (`browser-extension/data/learner-data/en-levels.txt`): from the CEFR-J Wordlist Version 1.5,
  compiled by Yukio Tono, Tokyo University of Foreign Studies ([cefr-j.org](http://www.cefr-j.org/download.html), via
  [Open Language Profiles](https://github.com/openlanguageprofiles/olp-en-cefrj)), reduced to word, part of speech and
  level. Free for research and commercial purposes with this citation.
- **English IPA** (`browser-extension/data/learner-data/en-ipa.txt`): American English pronunciations from
  [open-dict-data/ipa-dict](https://github.com/open-dict-data/ipa-dict) `en_US.txt` (MIT, Copyright (c) 2016
  dohliam), from [cmudict-ipa](https://github.com/lingz/cmudict-ipa) (MIT, Copyright (c) 2016 Lingliang Zhang), a
  conversion of the [CMU Pronouncing Dictionary](https://github.com/cmusphinx/cmudict) (Copyright (C) 1993-2015
  Carnegie Mellon University, BSD-style licence). Only the words of the English OpenSubtitles 2018 top 50,000 list of
  [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords) (CC BY-SA 4.0) are kept, so this file is
  shared under CC BY-SA 4.0.
- **Dictionary meanings** are fetched from [Wiktionary](https://en.wiktionary.org/) at lookup time (CC BY-SA 4.0 and
  GFDL) and are only stored when the user saves a word.
- **English part-of-speech model** (`browser-extension/data/learner-data/en-pos.model`): `pos.model` from
  `opennlp-en-ud-ewt-pos-1.3-2.5.4.bin` in `org.apache.opennlp:opennlp-models-pos-en:1.3.0` (Maven Central), Apache
  OpenNLP's model trained on the Universal Dependencies English Web Treebank, under the Apache License 2.0
  (https://www.apache.org/licenses/LICENSE-2.0). Its NOTICE: "Apache OpenNLP Models :: Part-Of-Speech :: English. Copyright 2025
  The Apache Software Foundation. This product includes software developed at The Apache Software Foundation
  (http://www.apache.org/)."
- **WordNet word and exception lists** (`browser-extension/data/learner-data/en-words.txt`, `en-exceptions.txt`): WordNet 3.1's
  `index.*` and `*.exc` files in `net.sf.extjwnl:extjwnl-data-wn31:1.2`, reduced to words with their parts of speech and
  irregular forms, under the WordNet License:

  > WordNet Release 3.0
  >
  > This software and database is being provided to you, the LICENSEE, by Princeton University under the following
  > license. By obtaining, using and/or copying this software and database, you agree that you have read, understood,
  > and will comply with these terms and conditions.:
  >
  > Permission to use, copy, modify and distribute this software and database and its documentation for any purpose
  > and without fee or royalty is hereby granted, provided that you agree to comply with the following copyright notice
  > and statements, including the disclaimer, and that the same appear on ALL copies of the software, database and
  > documentation, including modifications that you make for internal use or for distribution.
  >
  > WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved.
  >
  > THIS SOFTWARE AND DATABASE IS PROVIDED "AS IS" AND PRINCETON UNIVERSITY MAKES NO REPRESENTATIONS OR WARRANTIES,
  > EXPRESS OR IMPLIED. BY WAY OF EXAMPLE, BUT NOT LIMITATION, PRINCETON UNIVERSITY MAKES NO REPRESENTATIONS OR
  > WARRANTIES OF MERCHANT-ABILITY OR FITNESS FOR ANY PARTICULAR PURPOSE OR THAT THE USE OF THE LICENSED SOFTWARE,
  > DATABASE OR DOCUMENTATION WILL NOT INFRINGE ANY THIRD PARTY PATENTS, COPYRIGHTS, TRADEMARKS OR OTHER RIGHTS.
  >
  > The name of Princeton University or Princeton may not be used in advertising or publicity pertaining to
  > distribution of the software and/or database. Title to copyright in this software, database and any associated
  > documentation shall at all times remain with Princeton University and LICENSEE agrees to preserve same.
- **English grammar points** (`browser-extension/data/english-grammar.js`): the Android app's catalogue and explanations,
  generated from its source (MIT). Their CEFR levels follow the CEFR-J Grammar Profile Version 20180315 (only the
  levels are used).
