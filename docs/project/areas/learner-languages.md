# Learner languages

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- `data/JapaneseGrammar.kt` finds Japanese grammar points from Kuromoji morphemes: a data
  catalogue of N5 to N1 patterns (`JapaneseGrammarCatalogue.kt`, matched by `GrammarPattern.kt`)
  plus hand-written rules for context-dependent points. Every catalogue point needs an example
  sentence in `JapaneseGrammarCatalogueTest`. `ui/GrammarExplanations.kt` words them
  (`strings_grammar.xml`, `strings_grammar_points.xml`) with a JLPT badge in the word card.
  Explanations are this project's own text, not copied from other grammar resources.
  While the assistant is on, the card's "Explain the grammar with AI" queues a question about the
  whole line (`AiAssistantController.askFromApp`). See the [N1 spec](../../specs/archive/2026-10-07-grammar-to-n1-and-auto-caption-language.md)
  and the [everyday points spec](../../specs/archive/2026-10-17-more-grammar-and-stop-ai-reply.md).
  Chinese (`ChineseGrammar.kt`, HSK 3.0 levels 1 to 6 and 7–9) works the same way: a catalogue
  (`ChineseGrammarCatalogue.kt`) plus a few rules, shared matching in `GrammarMatcher.kt`, text in
  `strings_grammar_zh.xml` and an example sentence per point in `ChineseGrammarCatalogueTest`.
  English (`EnglishGrammar.kt`, CEFR A1 to B2 from the CEFR-J Grammar Profile) is the same again:
  `EnglishGrammarCatalogue.kt`, a few rules, `strings_grammar_en.xml` and `EnglishGrammarCatalogueTest`.
  Spanish (`SpanishGrammar.kt`, CEFR A1 to C1 placed from the PCIC) has more rules: every verb's
  tense and mood, commands, ser / estar, clitic pronouns and se, and si / cuando / aunque clauses;
  `SpanishGrammarCatalogue.kt`, `strings_grammar_es.xml` and `SpanishGrammarCatalogueTest`.
  `LearnerGrammar.kt` picks the language's grammar for the word card. See the
  [Chinese spec](../../specs/archive/2026-10-18-chinese-learner-help.md) and the
  [English spec](../../specs/archive/2026-10-18-english-learner-help.md) and the
  [Spanish spec](../../specs/archive/2026-11-13-spanish-learner-help.md).
- `data/LanguageAwareTokenizer.kt` splits subtitle words. Japanese goes through
  `data/JapaneseMorphology.kt`, which loads Kuromoji lazily on a background thread and groups
  its morphemes into learner words; until it loads, the script-boundary heuristic is used.
  The APK excludes Kuromoji's dictionary files; `data/JapaneseDictionaryStore.kt` downloads the
  Maven artifact (pinned SHA-256) into app storage and reads the dictionary from it.
  Chinese (caption language `zh*`) goes through `data/ChineseMorphology.kt`: jieba's most
  probable split over its word list, traditional characters read through the simplified table,
  and tone-marked pinyin per word. It loads from `LearnerData` (APK assets) on a background
  thread; until then the script-boundary heuristic is used. English (caption language `en*`)
  goes through `data/EnglishMorphology.kt`: `OpenNlpPosTagger` runs OpenNLP's model without the
  library (same features; the build packs the model into `en-pos.zip`, `data/PosModel.kt`, so a near tie can fall the other way), `EnglishLexicon` gives dictionary forms (WordNet's
  morphy after the app's irregular-verb table) and CEFR-J word levels, homograph verb forms
  (`felt`, `left`, `saw`, `rose`, `leaves`, etc.) set `AnalyzedToken.meaningQuery` to their base
  form so both the tap bar and word card translate the verb rather than an unrelated noun, and
  `ui/EnglishWordForm.kt` shows the inflection (`Past tense`, `Past participle`, `Plural`…) in
  both the tap bar and word card.
  Spanish (caption language `es*`) goes through `data/SpanishMorphology.kt`: the same tagger with
  OpenNLP's Spanish model, then del / al and attached pronouns are split off, and `SpanishVerbs`
  (`SpanishConjugation.kt`) reads each verb's dictionary form, tense and person from regular
  endings plus the irregular forms in `es-verbs.txt`; `SpanishWords` gives noun and adjective
  dictionary forms (canciones → canción). `ui/SpanishVerbForm.kt` shows the form on the word card.
- Word colors (Settings → Study → Word colors, owner pick 2026-12-07,
  [spec](../../specs/2026-12-07-better-word-colors.md)): only lines with a real tagger
  (`LanguageAwareTokenizer.hasWordTagger`: English, Spanish, German, Japanese, Chinese) get parts of
  speech; any other explicit language comes out `OTHER` (no color, "Other" on the word card). The
  translation line uses its own tagger when it has one; otherwise `alignAndTokenizeTranslation`
  colors only words matched through `data/WordLinks.kt` (`WordLinkStore`: the original words
  translated one by one by `ui/WordLinking.kt`, one request per six rows through the chosen
  translator, or the AI's line meanings while Match words with AI is on), same whole words, and
  Vietnamese grammar word lists. Never a substring or position guess. Tap word for definition does
  not depend on the colors switch.
- Linked words light up (owner request 2026-12-08, [spec](../../specs/2026-12-08-linked-word-glow.md),
  `ui/LinkedWords.kt`): a selection in one line of a subtitle glows the words that carry it in the
  other line, both ways, with no extra request, only while Word learning → Light up matching words
  (`linked_word_glow`) is on (off by default, owner pick 2026-12-08): `WordLinkStore` links first, else the
  tap bar's own translation (and its Meaning in this sentence answer while that is on), each only
  when found as whole words exactly once. German split verbs light both parts (`DE_TRENNBARES_VERB`).
  Never write to `WordLinkStore` at tap time: a new revision clears the open selection.

## Invariants

- Chinese learner help (owner decision 2026-10-18, [spec](../../specs/archive/2026-10-18-chinese-learner-help.md)) bundles data files only: jieba's word list and HanLP's pinyin and traditional-to-simplified tables, extracted at build time into `assets/learner-data/` (`LearnerLanguageData` in `app/build.gradle.kts`). No jieba or HanLP code and no download. Words are spoken with Google Translate's online voice (`translation/GoogleWebSpeech.kt`) while Google translates subtitles, in every language (owner decision, [spec](../../specs/archive/2026-10-19-google-voice-every-language.md)): three Google addresses, then the phone's voices; after no address answers, the phone speaks at once for 2 minutes. Chinese grammar points (`data/ChineseGrammarCatalogue.kt` plus rules in `ChineseGrammar.kt`) share `data/GrammarMatcher.kt` with Japanese and carry HSK 3.0 levels (1–6 and 7–9) from the GF0025-2021 grammar syllabus, or the HSK 3.0 word list for points it does not list; every point needs its own example sentence in `ChineseGrammarCatalogueTest` and its text in all 9 interface languages.
- English learner help (owner request 2026-10-18, [spec](../../specs/archive/2026-10-18-english-learner-help.md)) also bundles data files only: OpenNLP's English part-of-speech model and WordNet 3.1's word and irregular-form lists, extracted at build time into `assets/learner-data/`, plus the CEFR-J word levels committed in `app/src/main/learner-data/` (free for commercial use with citation; keep the citation in `THIRD_PARTY_NOTICES.md` and the licence screen). No OpenNLP or WordNet code. English grammar points carry CEFR levels from the CEFR-J Grammar Profile (the rule is in the spec); every point needs its own example sentence in `EnglishGrammarCatalogueTest` and its text in all 9 interface languages.
- English IPA (25kiuo, #81, owner pick 2026-11-16, [spec](../../specs/archive/2026-11-16-instant-word-card-read-aloud-ipa-sleep-timer.md)): `en-ipa.txt` in `app/src/main/learner-data/`, made by `tools/english/build_english_ipa.py` from ipa-dict's American English (MIT, from cmudict-ipa and the CMU Pronouncing Dictionary) for the words of FrequencyWords' English top 50,000 (CC BY-SA 4.0: keep the credits in `THIRD_PARTY_NOTICES.md` and the licence screen; regenerate, never hand-edit). `wordReading()` in `data/EnglishIpa.kt` gives the word card and the card's Reading field the analyzer's own reading (kana, pinyin) first, else an English single word's IPA; other languages get none. The app keeps the file's bytes and looks words up in them (`SortedLines`), so the list must stay sorted ([spec](../../specs/2026-12-23-lighter-pronunciations.md)).
- English word parts (25kiuo's request, Kien's task 2026-12-21, [spec](../../specs/2026-12-21-word-parts-on-word-card.md); GitHub build only until Kien says otherwise): `en-affixes.txt` in `app/src/main/learner-data/` is the project's own list of about 200 prefixes, suffixes and roots with English and Vietnamese meanings (MIT; edit by hand, never copy from a dictionary or textbook). `en-word-parts.txt` is made from it by `tools/english/build_english_word_parts.py` (WordNet 3.1 checks, FrequencyWords' English top 50,000, CC BY-SA 4.0: keep the credits; regenerate, never hand-edit; fix a wrong split with `NEVER_SPLIT` or `PREFERRED_PREFIX` in the script). `EnglishWordPartsSection` shows it on the word card for an English single word the table lists; meanings are Vietnamese when the meaning or interface language is Vietnamese, else English, like the kanji stories.
- Spanish learner help (owner request 2026-11-13, [spec](../../specs/archive/2026-11-13-spanish-learner-help.md)) bundles data files only: OpenNLP's Spanish part-of-speech model (extracted at build time) and `es-verbs.txt` / `es-words.txt` in `app/src/main/learner-data/`, generated from Wiktionary (Wiktextract) and FrequencyWords by `tools/spanish/build_spanish_data.py` (CC BY-SA 4.0: keep the credit in `THIRD_PARTY_NOTICES.md` and the licence screen; regenerate, never hand-edit; the plural rules in `tools/spanish/spanish_rules.py` and `SpanishLexicon.kt` must stay the same). Spanish grammar levels are placed by hand from the Instituto Cervantes PCIC and textbook order (see the spec); every point needs its own example sentence in `SpanishGrammarCatalogueTest` and its text in all 9 interface languages (`strings_grammar_es.xml`).
- German learner help (contributor request, mrAlishah, PR #233, [spec](../../specs/archive/2026-11-14-german-grammar.md)) bundles data files only: OpenNLP's German part-of-speech model (extracted at build time) and `de-verbs.txt` / `de-words.txt` in `app/src/main/learner-data/`, generated by `tools/german/build_german_data.py` from Wiktionary (Wiktextract) and FrequencyWords (CC BY-SA 4.0: keep the credit in `THIRD_PARTY_NOTICES.md` and the licence screen; regenerate, never hand-edit; the weak-verb rules in the script and `GermanConjugation.kt` must stay the same). German grammar never calls an AI; every point needs its example in `GermanGrammarTest` / `GermanRulePointsTest`, its level in `GERMAN_RULE_LEVELS` and its text in all 9 interface languages (`strings_grammar_de.xml`). Points made of words that are not next to each other use `GrammarMatch.evidence`.
- Kanji details on the word card (owner request 2026-10-24, [spec](../../specs/archive/2026-10-24-word-meaning-and-kanji-details.md)) bundle data files only in `app/src/main/learner-data/`: `ja-kanji.txt` and `ja-kanji-strokes.txt` are made by `tools/kanji/build_kanji_data.py` from KANJIDIC2 and KanjiVG and stay CC BY-SA (keep the credits in `THIRD_PARTY_NOTICES.md` and the licence screen; Hán Việt corrections go in the script's `HAN_VIET_FIXES`). The build packs both stroke lists (`ja-` and `zh-`) into `.bin` files (`app/learner-data-packing.gradle.kts`, read by `data/PackedStrokes.kt`): edit the `.txt`, and change packer and reader together ([spec](../../specs/2026-12-23-smaller-app.md)). `ja-radicals.txt` and the memory stories `ja-kanji-stories-en.txt` / `-vi.txt` are the project's own (MIT): never copy WaniKani, Koohii or Kanji alive mnemonics. Every jōyō kanji needs both stories (`JapaneseKanjiTest`); a Vietnamese story names a Hán Việt reading in capitals.
- Chinese character details (owner request 2026-10-24, [spec](../../specs/archive/2026-10-24-chinese-character-details.md)) share the "Character details" setting with kanji. `zh-hanzi.txt`, `zh-hanzi-strokes.txt` and `zh-hanviet.txt` are made by `tools/hanzi/build_hanzi_data.py` from Make Me a Hanzi (strokes: Arphic Public License, keep the change notice in the file; facts: LGPL-3+), HSK 3.0 (ivankra/hsk30, MIT), Unihan and KANJIDIC2; Hán Việt corrections go in the script's `HAN_VIET_FIXES`. The stories `zh-hanzi-stories-en.txt` / `-vi.txt` are the project's own (MIT): never copy Remembering the Hanzi, Mandarin Blueprint, Outlier or Skritter mnemonics. Every HSK character needs both stories, a story uses only the character and its own parts as Chinese characters, and a Vietnamese story names the Hán Việt reading in capitals when there is one (`ChineseCharactersTest`).

The GitHub build also opens the English word card from Explore → Files & web → Dictionary, above Mods. The family index groups alternate spellings by affix identity. Lookups have no video or clip. Saved examples are matched locally against the language side of each card. See [Explore Dictionary](../../specs/2027-01-01-explore-dictionary.md).
