# Thin client entrypoints (`CLAUDE.md`, `GEMINI.md`) and agent-doc checker

## Status

Implemented — local `tools/check_agent_docs.py` and `tools/tests` unit tests pass.

## Context / problem

`AGENTS.md` was already slimmed into a progressive-disclosure index (66 lines, 9.7 KB) in `docs/specs/2026-12-06-slim-agent-docs.md`, with modular docs under `docs/agents/` and `docs/project/areas/`. However:
1. Claude Code natively loads `CLAUDE.md` and Gemini CLI loads `GEMINI.md`, neither of which existed at the repository root.
2. There was no reusable local check verifying that root instruction files stay within their line/byte budgets and that all relative links and heading anchors still resolve.

## Goals

- Keep `AGENTS.md` as the single canonical root instruction file (unchanged).
- Add thin `CLAUDE.md` and `GEMINI.md` root pointers (`@AGENTS.md`, ≤ 25 lines each).
- Add a zero-dependency local checker `tools/check_agent_docs.py` with unit tests in `tools/tests/test_check_agent_docs.py`.

## Non-goals

- Rewriting or splitting `AGENTS.md` or `docs/agents/*`.
- Modifying `.github/workflows/`.
- Adding any `stdio` MCP server (built-in `rg` + `docs/project/file-map.md` + `docs/project/areas/*` outperform Kotlin LSP startup overhead for this repo).

## Release intent

`release:skip` — developer tooling and agent documentation only; no APK or user-visible change.

## Acceptance criteria

- [x] `CLAUDE.md` and `GEMINI.md` exist at repo root (≤ 25 lines, ≤ 2 KB) and point to `AGENTS.md`.
- [x] `python3 tools/check_agent_docs.py` passes with 0 errors.
- [x] `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes including `test_check_agent_docs.py`.
- [x] `tools/pr_review_flags.py` already flags `CLAUDE.md` and `GEMINI.md` under `AGENT_INSTRUCTIONS`.
