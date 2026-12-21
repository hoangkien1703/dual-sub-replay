#!/usr/bin/env python3
"""Verify agent instruction entrypoints stay within budget and all links resolve.

Checks root instruction files (`AGENTS.md`, plus optional `CLAUDE.md` and `GEMINI.md`)
for line and byte budgets, and verifies that every relative Markdown link (including
optional `#heading` anchors) and `@file` import across those entrypoints and
`docs/agents/*.md` points to an existing target.

Usage:
    python3 tools/check_agent_docs.py [--root PATH]
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT_BUDGETS: dict[str, tuple[int, int]] = {
    # (max_lines, max_bytes)
    "AGENTS.md": (100, 18_000),
    "CLAUDE.md": (25, 2_000),
    "GEMINI.md": (25, 2_000),
}

MD_LINK_RE = re.compile(r"(?<!!)\[[^\]]+\]\(([^)]+)\)")
AT_IMPORT_RE = re.compile(r"^\s*@([^\s]+)\s*$", re.MULTILINE)
HEADING_RE = re.compile(r"^#{1,6}\s+(.*?)\s*#*\s*$", re.MULTILINE)
FENCED_CODE_RE = re.compile(r"```.*?```", re.DOTALL)


def github_slug(heading: str) -> str:
    """Convert a Markdown heading to its GitHub-style anchor slug."""
    # Strip inline Markdown links [text](url) -> text and backticks.
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", heading)
    text = text.replace("`", "").strip().lower()
    text = re.sub(r"[^\w\s-]", "", text)
    text = text.replace(" ", "-")
    return text


def heading_slugs(md_path: Path) -> set[str]:
    """Return all GitHub-style heading anchors in a Markdown file."""
    raw = md_path.read_text(encoding="utf-8")
    stripped = FENCED_CODE_RE.sub("", raw)
    slugs: set[str] = set()
    counts: dict[str, int] = {}
    for match in HEADING_RE.finditer(stripped):
        base = github_slug(match.group(1))
        if not base:
            continue
        seen = counts.get(base, 0)
        slugs.add(base if seen == 0 else f"{base}-{seen}")
        counts[base] = seen + 1
    return slugs


def iter_doc_files(repo_root: Path) -> list[Path]:
    """Return existing root agent files plus any docs/agents/*.md files."""
    files: list[Path] = []
    for name in ROOT_BUDGETS:
        candidate = repo_root / name
        if candidate.is_file():
            files.append(candidate)
    agents_dir = repo_root / "docs" / "agents"
    if agents_dir.is_dir():
        files.extend(sorted(agents_dir.glob("*.md")))
    return files


def check_repo(repo_root: Path) -> tuple[list[str], int, int]:
    """Validate budgets and links under repo_root.

    Returns (errors, files_checked, links_checked).
    """
    errors: list[str] = []
    files = iter_doc_files(repo_root)
    if not (repo_root / "AGENTS.md").is_file():
        errors.append("Missing required root file: AGENTS.md")

    slug_cache: dict[Path, set[str]] = {}
    links_checked = 0

    for doc_path in files:
        rel = doc_path.relative_to(repo_root).as_posix()
        raw_bytes = doc_path.read_bytes()
        text = raw_bytes.decode("utf-8")
        line_count = len(text.splitlines())

        if rel in ROOT_BUDGETS:
            max_lines, max_bytes = ROOT_BUDGETS[rel]
            if line_count > max_lines:
                errors.append(f"{rel}: {line_count} lines exceeds budget of {max_lines}")
            if len(raw_bytes) > max_bytes:
                errors.append(f"{rel}: {len(raw_bytes)} bytes exceeds budget of {max_bytes}")

        body = FENCED_CODE_RE.sub("", text)

        for match in MD_LINK_RE.finditer(body):
            target = match.group(1).strip()
            if not target or target.startswith(("http://", "https://", "mailto:")):
                continue
            links_checked += 1
            path_part, _, anchor = target.partition("#")
            resolved = doc_path if not path_part else (doc_path.parent / path_part).resolve()
            if not resolved.exists():
                errors.append(f"{rel}: broken link target '{target}'")
                continue
            if anchor and resolved.is_file() and resolved.suffix.lower() == ".md":
                if resolved not in slug_cache:
                    slug_cache[resolved] = heading_slugs(resolved)
                if anchor.lower() not in slug_cache[resolved]:
                    errors.append(f"{rel}: broken anchor '#{anchor}' in '{path_part or rel}'")

        if rel in ROOT_BUDGETS:
            for match in AT_IMPORT_RE.finditer(body):
                imported = match.group(1).strip()
                links_checked += 1
                resolved = (doc_path.parent / imported).resolve()
                if not resolved.is_file():
                    errors.append(f"{rel}: broken @import target '@{imported}'")

    return errors, len(files), links_checked


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Check agent instruction budgets and links.")
    parser.add_argument(
        "--root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="Repository root directory (defaults to this repo root).",
    )
    args = parser.parse_args(argv)
    repo_root = args.root.resolve()

    errors, files_checked, links_checked = check_repo(repo_root)
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        print(
            f"FAILED: {len(errors)} issue(s) across {files_checked} files ({links_checked} links).",
            file=sys.stderr,
        )
        return 1

    print(f"OK: checked {files_checked} agent doc file(s) and {links_checked} link(s) in {repo_root.name}.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
