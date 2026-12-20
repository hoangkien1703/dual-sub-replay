"""Unit tests for tools/check_agent_docs.py."""

from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

TOOLS_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = TOOLS_DIR.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import check_agent_docs  # noqa: E402


class CheckAgentDocsTests(unittest.TestCase):
    def test_real_repo_passes(self) -> None:
        errors, files_checked, links_checked = check_agent_docs.check_repo(REPO_ROOT)
        self.assertEqual(errors, [])
        self.assertGreaterEqual(files_checked, 3)
        self.assertGreaterEqual(links_checked, 30)

    def test_catches_missing_link_and_bad_anchor(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "docs").mkdir()
            (root / "docs" / "guide.md").write_text("# Real Heading & Notes\n", encoding="utf-8")
            (root / "AGENTS.md").write_text(
                "# AGENTS\n"
                "- [ok](docs/guide.md#real-heading--notes)\n"
                "- [bad anchor](docs/guide.md#missing-heading)\n"
                "- [missing](docs/nope.md)\n",
                encoding="utf-8",
            )
            errors, _, _ = check_agent_docs.check_repo(root)
            self.assertEqual(len(errors), 2)
            self.assertTrue(any("broken anchor '#missing-heading'" in e for e in errors))
            self.assertTrue(any("broken link target 'docs/nope.md'" in e for e in errors))

    def test_catches_broken_at_import(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "AGENTS.md").write_text("# AGENTS\n", encoding="utf-8")
            (root / "CLAUDE.md").write_text("# CLAUDE\n\n@MISSING.md\n", encoding="utf-8")
            errors, _, _ = check_agent_docs.check_repo(root)
            self.assertEqual(len(errors), 1)
            self.assertIn("broken @import target '@MISSING.md'", errors[0])

    def test_catches_line_and_byte_budget_overflow(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "AGENTS.md").write_text("# AGENTS\n", encoding="utf-8")
            (root / "CLAUDE.md").write_text("\n".join(f"line {i}" for i in range(30)), encoding="utf-8")
            (root / "GEMINI.md").write_text("x" * 2500 + "\n", encoding="utf-8")
            errors, _, _ = check_agent_docs.check_repo(root)
            self.assertTrue(any("CLAUDE.md" in e and "lines exceeds budget" in e for e in errors))
            self.assertTrue(any("GEMINI.md" in e and "bytes exceeds budget" in e for e in errors))


if __name__ == "__main__":
    unittest.main()
