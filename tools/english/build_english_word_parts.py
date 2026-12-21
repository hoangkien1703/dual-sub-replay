#!/usr/bin/env python3
"""Builds app/src/main/learner-data/en-word-parts.txt, the word parts the word card shows.

Usage:
  python3 tools/english/build_english_word_parts.py WORDNET_DIR en_50k.txt app/src/main/learner-data

Inputs:
- app/src/main/learner-data/en-affixes.txt: the project's own list of English prefixes, suffixes
  and roots (MIT). Edit that file by hand, never the output.
- WordNet 3.1 (WordNet License), the dict files (index.*, data.*) from the Maven artifact
  net.sf.extjwnl:extjwnl-data-wn31:1.2 (net/sf/extjwnl/data/wordnet/wn31/ in the jar), the same
  WordNet the app already bundles. Only its word lists, its derivation, pertainym and antonym links
  and its definitions are read, to check each split; nothing of WordNet's text is written out.
- hermitdave/FrequencyWords, OpenSubtitles 2018 English top 50,000 words (content/2018/en/en_50k.txt),
  CC BY-SA 4.0. Only these words get parts, so the file stays small; the output is therefore
  CC BY-SA 4.0 too (credited in THIRD_PARTY_NOTICES.md and the licence screen).

A split is written only when it holds up, so a word with no line simply shows no parts:
- word + suffix: WordNet links the two words (teacher and teach, happiness and happy, quickly and quick);
- prefix + word: WordNet backs it with an antonym (unhappy, happy), a derivation link, or a definition
  that uses the word (rewrite: "write again"); a "not" prefix also needs a definition that says "not",
  "without" or "lacking";
- prefix + root: a "latin" prefix (or re, in, de...) before one of the list's roots (inspect, reject);
- root + suffix: a root before -ion, -ible, -ive or -ure (vision, visible, motive), and an "open" suffix
  after a root or a combining prefix (biology, geography).
NEVER_SPLIT and PREFERRED_PREFIX below fix the few words a review found wrong.

Output: "word<TAB>part part..." sorted by word, each part "p:id" (prefix), "s:id" (suffix),
"r:id:spelling" (root as spelled in the word) or "w:word" (a base word, in its dictionary form).
"""

import hashlib
import os
import re
import sys

MIN_STEM = 3
MIN_WORD = 4
MAX_DEPTH = 4
VOWELS = set("aeiou")
NEGATIVE_WORDS = {"not", "without", "lacking", "no", "never"}

# Suffix spellings a root may take alone (vision, visible, motive); never -er, -or or -al (sister, terror, local).
ROOT_SUFFIX_FORMS = {"ion", "sion", "tion", "ible", "able", "ive", "itive", "ure"}

# Words whose split is wrong though the checks pass (a false friend of the parts).
NEVER_SPLIT = {
    "outrage",
    "outrageous",
    "outrageously",
    "better",
    "letter",
    "terrible",
    "terribly",
    "putting",
    # -er words that are not "a person or thing that does" (butter is not "one who butts").
    "butter", "tower", "liver", "supper", "poker", "counter", "sewer", "gutter", "tier", "lister",
    "lauder", "muller", "feller", "lander", "quaker", "hollander", "tucker", "thatcher", "turner",
    "carter", "harper", "corner", "border", "matter", "ladder", "copper", "pepper", "hammer",
    # Words that only look like a prefix and a word.
    "entrance", "recover", "deluxe", "omnibus", "postcard", "postman", "postmark", "envision",
}

# Words where two meanings of one spelling both pass, and only one is right (in- "not" or "into").
PREFERRED_PREFIX = {
    "implant": "in.into",
    "implanted": "in.into",
    "indignity": "in.not",
    "indigestion": "in.not",
}

HEADER = (
    "# English word parts for DualSub Replay, made by tools/english/build_english_word_parts.py.\n"
    "# Parts from en-affixes.txt (the project's own, MIT); splits checked against WordNet 3.1 (WordNet License);\n"
    "# words limited to hermitdave/FrequencyWords en_50k (OpenSubtitles 2018, CC BY-SA 4.0).\n"
    "# This file is licensed CC BY-SA 4.0. Format: word<TAB>part part..., p:prefix s:suffix r:root:spelling w:word.\n"
    "# Do not edit: run the script.\n"
)


class Part:
    def __init__(self, kind, ident, forms, pos, use, meaning_en, meaning_vi, example):
        self.kind = kind
        self.id = ident
        self.forms = forms
        self.pos = set(pos.split(",")) if pos != "*" else None
        self.use = use
        self.meaning_en = meaning_en
        self.meaning_vi = meaning_vi
        self.example = example

    def fits(self, word_pos):
        return self.pos is None or bool(self.pos & word_pos)

    def fits_primary(self, primary):
        return self.pos is None or primary in self.pos

    @property
    def negation(self):
        return self.id.endswith(".not") or self.id == "non"


def read_affixes(path):
    parts = []
    with open(path, encoding="utf-8") as source:
        for number, line in enumerate(source, 1):
            line = line.rstrip("\n")
            if not line or line.startswith("#"):
                continue
            fields = line.split("\t")
            if len(fields) != 8:
                raise ValueError(f"{path}:{number}: expected 8 tab-separated fields, got {len(fields)}")
            kind, ident, forms, pos, use, meaning_en, meaning_vi, example = fields
            parts.append(Part(kind, ident, forms.split(","), pos, use, meaning_en, meaning_vi, example))
    return parts


class WordNet:
    """WordNet's words (with parts of speech), lexical links and definitions, read from its dict files."""

    POS_FILES = {"n": "noun", "v": "verb", "a": "adj", "r": "adv"}
    LINKS = {"+", "\\", "<", "!"}

    def __init__(self, directory):
        self.pos = {}
        self.tagged = {}
        self.links = {}
        self.antonyms = {}
        self.glosses = {}
        for part, name in self.POS_FILES.items():
            with open(os.path.join(directory, f"index.{name}"), encoding="utf-8") as source:
                for line in source:
                    if line.startswith(" "):
                        continue
                    fields = line.split()
                    lemma = fields[0]
                    if lemma.isalpha():
                        self.pos.setdefault(lemma, set()).add(part)
                        # index line: lemma pos synset_cnt p_cnt [ptr...] sense_cnt tagsense_cnt offsets...
                        pointer_count = int(fields[3])
                        senses = int(fields[2])
                        tagged = int(fields[5 + pointer_count])
                        self.tagged.setdefault(lemma, {})[part] = (tagged, senses)
        for name in self.POS_FILES.values():
            self._read_data(os.path.join(directory, f"data.{name}"))

    def _read_data(self, path):
        synsets = {}
        with open(path, encoding="utf-8") as source:
            for line in source:
                if line.startswith(" "):
                    continue
                head, _, gloss = line.partition(" | ")
                fields = head.split()
                offset, ss_type = fields[0], fields[2]
                count = int(fields[3], 16)
                words = [fields[4 + 2 * i].lower() for i in range(count)]
                words = [re.sub(r"\(.*\)$", "", word) for word in words]
                index = 4 + 2 * count
                pointers = []
                for _ in range(int(fields[index])):
                    symbol, target, target_pos, source_target = fields[index + 1 : index + 5]
                    pointers.append((symbol, target, target_pos, source_target))
                    index += 4
                synsets[(offset, ss_type)] = (words, pointers)
                for word in words:
                    self.glosses.setdefault(word, []).append(gloss.strip().lower())
        self._pending = getattr(self, "_pending", [])
        self._pending.append(synsets)

    def finish(self):
        everything = {}
        for synsets in self._pending:
            for (offset, ss_type), value in synsets.items():
                everything[(offset, "a" if ss_type == "s" else ss_type)] = value
        for (offset, _), (words, pointers) in everything.items():
            for symbol, target, target_pos, source_target in pointers:
                if symbol not in self.LINKS or source_target == "0000":
                    continue
                source_index = int(source_target[:2], 16) - 1
                target_index = int(source_target[2:], 16) - 1
                target_pos = "a" if target_pos == "s" else target_pos
                target_words = everything.get((target, target_pos), ([], []))[0]
                if source_index >= len(words) or target_index >= len(target_words):
                    continue
                first, second = words[source_index], target_words[target_index]
                bucket = self.antonyms if symbol == "!" else self.links
                bucket.setdefault(first, set()).add(second)
                bucket.setdefault(second, set()).add(first)
        del self._pending
        return self

    def is_word(self, word):
        return word in self.pos

    def primary_pos(self, word):
        """The part of speech [word] is used as most (WordNet's tagged sense counts), or None."""
        counts = self.tagged.get(word)
        if not counts:
            return None
        order = "nvar"
        return max(counts, key=lambda part: (counts[part][0], counts[part][1], -order.index(part)))

    def linked(self, first, second):
        return second in self.links.get(first, ())

    def opposite(self, first, second):
        return second in self.antonyms.get(first, ())

    def defined_as_not(self, word):
        """Whether one of [word]'s definitions says "not", "without" or "lacking" (unkind: "not kind")."""
        return any(NEGATIVE_WORDS & set(re.findall(r"[a-z]+", gloss)) for gloss in self.glosses.get(word, ()))

    def defined_with(self, word, inner):
        """Whether one of [word]'s definitions uses [inner] or a form of it (rewrite: "write again")."""
        forms = {inner, inner + "s", inner + "es", inner + "ed", inner + "d", inner + "ing", inner + "er"}
        if inner.endswith("e"):
            forms.add(inner[:-1] + "ing")
        if inner.endswith("y"):
            forms.update({inner[:-1] + "ies", inner[:-1] + "ied", inner[:-1] + "ier"})
        forms |= self.links.get(inner, set())
        for gloss in self.glosses.get(word, ()):
            if forms & set(re.findall(r"[a-z]+", gloss)):
                return True
        return False


def stem_candidates(word, stem, form):
    """The dictionary words a stem may come from once a suffix is taken off (happi → happy)."""
    candidates = [stem, stem + "e", stem + "y"]
    if stem.endswith("i"):
        candidates.append(stem[:-1] + "y")
    if stem.endswith("abil"):
        candidates.append(stem[:-4] + "able")
    if stem.endswith("ibil"):
        candidates.append(stem[:-4] + "ible")
    if form[0] in VOWELS and len(stem) >= 4 and stem[-1] == stem[-2] and stem[-1] not in VOWELS:
        candidates.append(stem[:-1])
    if stem.endswith("t") and form in ("ion", "ive", "ure"):
        candidates.append(stem[:-1] + "te")
    seen = []
    for candidate in candidates:
        if len(candidate) >= MIN_STEM and candidate != word and candidate not in seen:
            seen.append(candidate)
    return seen


def affix(kind, part, form):
    """A prefix or suffix part, with the spelling when it is not the one the card shows (im, ation)."""
    return f"{kind}:{part.id}" if form == part.forms[0] else f"{kind}:{part.id}:{form}"


class Splitter:
    def __init__(self, parts, wordnet):
        self.wordnet = wordnet
        self.prefixes = sorted(
            ((form, part) for part in parts if part.kind == "prefix" for form in part.forms),
            key=lambda item: -len(item[0]),
        )
        self.suffixes = sorted(
            ((form, part) for part in parts if part.kind == "suffix" for form in part.forms),
            key=lambda item: -len(item[0]),
        )
        self.roots = {form: part for part in parts if part.kind == "root" for form in part.forms}
        self.cache = {}

    def split(self, word):
        """The best split of [word] as a list of part strings, or None."""
        if word in NEVER_SPLIT:
            return None
        found = self._word(word, 0)
        if not found or len(found) < 2:
            return None
        # growing = grow + ing teaches nothing the card's base form does not already show.
        if len(found) == 2 and found[0].startswith("w:") and found[1] == "s:ing.noun":
            return None
        return found

    def _word(self, word, depth):
        key = (word, depth)
        if key in self.cache:
            return self.cache[key]
        self.cache[key] = None
        best = None
        if depth < MAX_DEPTH and word not in NEVER_SPLIT:
            preferred = PREFERRED_PREFIX.get(word)
            for candidate in self._candidates(word, depth):
                if preferred and candidate[0].startswith("p:") and candidate[0].split(":")[1] != preferred:
                    continue
                if best is None or len(candidate) > len(best):
                    best = candidate
        self.cache[key] = best
        return best

    def _expand(self, word, depth):
        """[word] as parts: its own split, or the word itself."""
        inner = self._word(word, depth + 1)
        return inner if inner else [f"w:{word}"]

    def _candidates(self, word, depth):
        yield from self._suffixed(word, depth)
        yield from self._prefixed(word, depth)

    def _suffixed(self, word, depth):
        """Suffix first: unhappiness = unhappy + ness, then unhappy = un + happy."""
        primary = self.wordnet.primary_pos(word)
        for form, part in self.suffixes:
            if not word.endswith(form) or len(word) - len(form) < 2 or not part.fits_primary(primary):
                continue
            stem = word[: -len(form)]
            ending = affix("s", part, form)
            if part.use == "open":
                prefix = self._combining(stem)
                root = self.roots.get(stem)
                if prefix:
                    yield [prefix, ending]
                elif root and len(stem) >= MIN_STEM:
                    yield [f"r:{root.id}:{stem}", ending]
                elif len(stem) >= MIN_WORD and self.wordnet.is_word(stem):
                    yield self._expand(stem, depth) + [ending]
                continue
            for candidate in stem_candidates(word, stem, form):
                if self._suffix_backed(word, candidate, part, form):
                    yield self._expand(candidate, depth) + [ending]
            root = self.roots.get(stem)
            if root and form in ROOT_SUFFIX_FORMS and len(stem) >= MIN_STEM:
                yield [f"r:{root.id}:{stem}", ending]

    def _suffix_backed(self, word, stem, part, form):
        wordnet = self.wordnet
        if not wordnet.is_word(stem) or not wordnet.linked(word, stem):
            return False
        # longer = long + er is a comparative, not "a person who longs".
        if part.id == "er.agent" and wordnet.primary_pos(stem) == "a" and word.startswith(stem[: len(stem) - 1]):
            return False
        # wooden = wood + en ("made of"); beaten is a verb form, not "made of beat".
        if part.id == "en.adj" and wordnet.primary_pos(stem) != "n":
            return False
        return True

    def _prefixed(self, word, depth):
        wordnet = self.wordnet
        word_pos = wordnet.pos.get(word, set())
        for form, part in self.prefixes:
            if not word.startswith(form) or len(word) - len(form) < MIN_STEM:
                continue
            rest = word[len(form) :]
            start = affix("p", part, form)
            if not part.negation and part.fits(word_pos):
                root = self.roots.get(rest)
                if root:
                    yield [start, f"r:{root.id}:{rest}"]
                    continue
                rooted = self._root_with_suffix(rest, word)
                if rooted:
                    yield [start] + rooted
                    continue
            if part.use == "latin" or not part.fits(word_pos) or not wordnet.is_word(rest):
                continue
            if self._prefix_backed(word, rest, part):
                yield [start] + self._expand(rest, depth)

    def _prefix_backed(self, word, rest, part):
        wordnet = self.wordnet
        if wordnet.opposite(word, rest):
            return True
        if part.negation:
            return wordnet.defined_with(word, rest) and wordnet.defined_as_not(word)
        return wordnet.linked(word, rest) or wordnet.defined_with(word, rest)

    def _root_with_suffix(self, rest, word):
        """A root and a suffix after a prefix (in + spect + ion)."""
        # The suffix of the word's main part of speech first (important: -ant "having", not -ant "a person").
        primary = self.wordnet.primary_pos(word)
        word_pos = self.wordnet.pos.get(word, set())
        # A noun made from an adjective keeps its adjective suffix (a depressive, a perspective).
        passes = (lambda part: part.fits_primary(primary), lambda part: part.fits(word_pos), lambda part: part.id != "ing.noun")
        for fits in passes:
            for form, part in self.suffixes:
                if part.use == "open" or not rest.endswith(form) or not fits(part):
                    continue
                stem = rest[: -len(form)]
                root = self.roots.get(stem)
                if root:
                    return [f"r:{root.id}:{stem}", affix("s", part, form)]
        return None

    def _combining(self, stem):
        for form, part in self.prefixes:
            if part.use == "open" and stem in (form, form + "o"):
                return affix("p", part, form)
        return None


def read_frequent_words(path):
    words = []
    with open(path, encoding="utf-8") as source:
        for line in source:
            word = line.split(" ", 1)[0].strip().lower()
            if word.isalpha() and word.isascii():
                words.append(word)
    return words


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as source:
        for block in iter(lambda: source.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def build(parts, wordnet, frequent):
    splitter = Splitter(parts, wordnet)
    table = {}
    for word in frequent:
        if len(word) < MIN_WORD or not wordnet.is_word(word) or word in table:
            continue
        found = splitter.split(word)
        if found:
            table[word] = found
    return table


def main(argv):
    if len(argv) != 4:
        print(__doc__)
        return 2
    wordnet_dir, frequency_path, output_dir = argv[1:]
    affix_path = os.path.join(output_dir, "en-affixes.txt")
    parts = read_affixes(affix_path)
    wordnet = WordNet(wordnet_dir).finish()
    table = build(parts, wordnet, read_frequent_words(frequency_path))
    output = os.path.join(output_dir, "en-word-parts.txt")
    with open(output, "w", encoding="utf-8", newline="\n") as target:
        target.write(HEADER)
        target.write(f"# en_50k.txt SHA-256 {sha256(frequency_path)}\n")
        for word in sorted(table):
            target.write(f"{word}\t{' '.join(table[word])}\n")
    print(f"{len(table)} words written to {output}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
