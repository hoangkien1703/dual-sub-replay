"""Unit tests for tools/english/build_english_word_parts.py (no WordNet download needed)."""

from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

TOOLS_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = TOOLS_DIR.parent
ENGLISH_DIR = TOOLS_DIR / "english"
if str(ENGLISH_DIR) not in sys.path:
    sys.path.insert(0, str(ENGLISH_DIR))

import build_english_word_parts as builder  # noqa: E402

AFFIXES = REPO_ROOT / "app" / "src" / "main" / "learner-data" / "en-affixes.txt"


def tiny_wordnet(directory: Path) -> builder.WordNet:
    """A WordNet with a few words: happy and unhappy (antonyms), teach and teacher (derivation)."""
    for name in ("noun", "verb", "adj", "adv"):
        (directory / f"index.{name}").write_text("  1 license header\n", encoding="utf-8")
        (directory / f"data.{name}").write_text("  1 license header\n", encoding="utf-8")
    (directory / "index.adj").write_text(
        "happy a 1 0 1 0 00000001\nunhappy a 1 0 1 0 00000002\n", encoding="utf-8"
    )
    (directory / "index.verb").write_text(
        "teach v 1 0 1 0 00000003\n", encoding="utf-8"
    )
    (directory / "index.noun").write_text(
        "teacher n 1 0 1 0 00000004\n", encoding="utf-8"
    )
    (directory / "data.adj").write_text(
        "00000001 00 a 01 happy 0 001 ! 00000002 a 0101 | enjoying well-being\n"
        "00000002 00 a 01 unhappy 0 001 ! 00000001 a 0101 | not happy\n",
        encoding="utf-8",
    )
    (directory / "data.verb").write_text(
        "00000003 00 v 01 teach 0 001 + 00000004 n 0101 00 | impart skills\n",
        encoding="utf-8",
    )
    (directory / "data.noun").write_text(
        "00000004 00 n 01 teacher 0 001 + 00000003 v 0101 | a person whose occupation is teaching\n",
        encoding="utf-8",
    )
    return builder.WordNet(str(directory)).finish()


class EnglishWordPartsTests(unittest.TestCase):
    def test_the_bundled_list_has_unique_ids_and_eight_fields(self) -> None:
        parts = builder.read_affixes(AFFIXES)
        self.assertGreaterEqual(len(parts), 150)
        keys = [(part.kind, part.id) for part in parts]
        self.assertEqual(len(keys), len(set(keys)))
        for part in parts:
            self.assertIn(part.kind, {"prefix", "suffix", "root"})
            self.assertTrue(part.meaning_en and part.meaning_vi and part.example, part.id)

    def test_stem_candidates_undo_spelling_changes(self) -> None:
        self.assertIn("happy", builder.stem_candidates("happiness", "happi", "ness"))
        self.assertIn("run", builder.stem_candidates("runner", "runn", "er"))
        self.assertIn("educate", builder.stem_candidates("education", "educat", "ion"))
        self.assertNotIn("okay", builder.stem_candidates("okay", "okay", "y"))

    def test_affix_keeps_a_spelling_that_is_not_the_first_form(self) -> None:
        part = builder.Part("prefix", "in.not", ["in", "im"], "a", "checked", "not", "không", "impossible")
        self.assertEqual("p:in.not", builder.affix("p", part, "in"))
        self.assertEqual("p:in.not:im", builder.affix("p", part, "im"))

    def test_splits_need_wordnet_backing(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            wordnet = tiny_wordnet(Path(temp))
            splitter = builder.Splitter(builder.read_affixes(AFFIXES), wordnet)
            self.assertEqual(["p:un.not", "w:happy"], splitter.split("unhappy"))
            self.assertEqual(["w:teach", "s:er.agent"], splitter.split("teacher"))
            self.assertIsNone(splitter.split("happy"))
            for word in builder.NEVER_SPLIT:
                self.assertIsNone(splitter.split(word))


if __name__ == "__main__":
    unittest.main()
