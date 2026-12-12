#!/usr/bin/env python3
"""Combines the open PRs into one test PR, so the owner tests one preview APK instead of one per PR.

Owner request 2026-12-11 (docs/specs/2026-12-11-test-bundle.md). `.github/workflows/test-bundle.yml`
runs this from `main` when someone presses Run workflow, and once a day:

1. Lists the open PRs and keeps those that are ready for a phone test: not a draft, from a branch in
   this repository (never a fork), changing a file that reaches the APK, not changing a workflow, with
   every check on the PR's head finished and none failed.
2. Merges them, oldest first, on top of `main` in a separate worktree. A PR that conflicts is left out,
   with the files and the bundled PRs it conflicts with.
3. With two or more PRs merged, force-pushes the result to the `test-bundle` branch, opens or updates the
   draft test PR, starts the Android build on that branch and asks pr-preview-auto.yml to publish its
   preview APK. With fewer than two, closes the old test PR: a single PR has its own preview.

Nothing from a PR is run here. PR heads are only fetched and merged with git; the file list, titles and
check results come from GitHub's API and are read as data. A run whose PRs and `main` are unchanged since
the last bundle does nothing, so the daily run only builds when there is something new to test.

Usage: pr_test_bundle.py --repo OWNER/NAME [--branch test-bundle] [--force] [--dry-run]
Needs GH_TOKEN (contents, pull-requests and actions write) and a checkout of `main` with full history.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from device_tests_needed import device_tests_needed  # noqa: E402

BRANCH = "test-bundle"
MARKER_PREFIX = "<!-- test-bundle:"
MARKER_RE = re.compile(r"<!-- test-bundle: ([^>]*) -->")
WORKFLOWS = ".github/workflows/"
FAILED = {"failure", "cancelled", "timed_out", "action_required", "startup_failure", "stale"}
MAX_TITLE = 120


@dataclass
class Pr:
    number: int
    title: str
    head_sha: str
    head_ref: str
    head_repo: str
    draft: bool
    url: str = ""
    files: list[str] = field(default_factory=list)


@dataclass
class LeftOut:
    number: int
    title: str
    reason: str


def pr_from_json(data: dict) -> Pr:
    head = data.get("head") or {}
    repo = (head.get("repo") or {}).get("full_name") or ""
    return Pr(
        number=int(data["number"]),
        title=str(data.get("title") or ""),
        head_sha=str(head.get("sha") or ""),
        head_ref=str(head.get("ref") or ""),
        head_repo=repo,
        draft=bool(data.get("draft")),
        url=str(data.get("html_url") or ""),
    )


def checks_state(check_runs: list[dict]) -> str:
    """`passed`, `running`, `failed` or `none` for the check runs on one commit."""
    if not check_runs:
        return "none"
    if any(run.get("conclusion") in FAILED for run in check_runs):
        return "failed"
    if any(run.get("status") != "completed" for run in check_runs):
        return "running"
    return "passed"


def skip_reason(pr: Pr, repo: str, branch: str, checks: str) -> str | None:
    """Why a PR stays out of the bundle, or None when it goes in. `pr.files` must be filled in."""
    if pr.head_ref == branch and pr.head_repo == repo:
        return "it is the test bundle itself"
    if pr.head_repo != repo:
        return "it comes from a fork; fork code never goes into a build signed with the preview key"
    if pr.draft:
        return "it is a draft"
    if not device_tests_needed(pr.files):
        return "it changes nothing in the app, so there is no APK to test"
    if any(path.startswith(WORKFLOWS) for path in pr.files):
        return "it changes a workflow, which this workflow's token may not push; test it from its own PR"
    if checks == "failed":
        return "a check failed on its latest commit"
    if checks == "running":
        return "its checks are still running"
    if checks == "none":
        return "it has no checks yet"
    return None


def conflict_reason(conflicted: list[str], bundled: list[Pr]) -> str:
    files = sorted(set(conflicted))
    shown = ", ".join(f"`{clean(path)}`" for path in files[:5]) or "some files"
    if len(files) > 5:
        shown += f" and {len(files) - 5} more"
    owners = [f"#{pr.number}" for pr in bundled if set(pr.files) & set(files)]
    if owners:
        return f"it conflicts with {', '.join(owners)} in {shown}; test it from its own PR"
    return f"it conflicts with `main` in {shown}; update it from `main` first"


def fingerprint(main_sha: str, bundled: list[Pr]) -> str:
    parts = [f"main@{main_sha}"] + [f"#{pr.number}@{pr.head_sha}" for pr in sorted(bundled, key=lambda p: p.number)]
    return " ".join(parts)


def marker_of(body: str | None) -> str | None:
    match = MARKER_RE.search(body or "")
    return match.group(1).strip() if match else None


def clean(text: str) -> str:
    """Text from a PR shown in the test PR: one line, no markup that could break the table or mention anyone."""
    text = " ".join(str(text).split())
    text = re.sub(r"[<>`|\[\]*_~#\\]", "", text).replace("@", "@​")
    return text[:MAX_TITLE]


def pr_title(bundled: list[Pr]) -> str:
    numbers = ", ".join(f"#{pr.number}" for pr in bundled)
    return f"[Test bundle] Do not merge: {numbers} together"


def pr_body(repo: str, main_sha: str, bundled: list[Pr], left_out: list[LeftOut], run_url: str) -> str:
    lines = [
        "[Test bundle] Opened by: the Test bundle workflow (`.github/workflows/test-bundle.yml`)",
        "",
        "**Do not merge this PR.** It puts every open PR that is ready for a phone test on top of `main`, so "
        "one preview APK tests them all. Each change still merges through its own PR. The workflow runs "
        "again as soon as a PR in this build is merged or closed, and once a day: it replaces this branch, "
        "and closes this PR when fewer than two PRs are left to test.",
        "",
        "## In this build",
        "",
        "| PR | Change | Commit |",
        "| --- | --- | --- |",
    ]
    for pr in bundled:
        lines.append(f"| #{pr.number} | {clean(pr.title)} | {pr.head_sha[:7]} |")
    lines += ["", f"On top of `main` at {main_sha[:7]}.", ""]
    if left_out:
        lines += ["## Left out", ""]
        for item in left_out:
            lines.append(f"- #{item.number} {clean(item.title)}: {item.reason}.")
        lines.append("")
    lines += [
        "## Test it",
        "",
        "When this branch's Android build passes `verify-build`, its APK goes on the "
        f"[preview release](https://github.com/{repo}/releases/tag/preview) as "
        "`DualSub-Replay-PR<this PR>-build<run>-preview.apk`. A fix found in the test goes to that PR's own "
        "branch; then run the workflow again.",
        "",
        f"Made by [this run]({run_url}).",
        "",
        f"{MARKER_PREFIX} {fingerprint(main_sha, bundled)} -->",
    ]
    return "\n".join(lines) + "\n"


# ---- GitHub and git -------------------------------------------------------------------------------


def run(cmd: list[str], *, cwd: str | None = None, check: bool = True, data: str | None = None) -> subprocess.CompletedProcess:
    result = subprocess.run(cmd, cwd=cwd, input=data, text=True, capture_output=True)
    if check and result.returncode != 0:
        sys.stderr.write(result.stdout + result.stderr)
        raise SystemExit(f"Command failed ({result.returncode}): {' '.join(cmd[:4])} ...")
    return result


def api(path: str, method: str = "GET", payload: dict | None = None, check: bool = True):
    cmd = ["gh", "api", "-X", method, path]
    if payload is not None:
        cmd += ["--input", "-"]
    result = run(cmd, check=check, data=json.dumps(payload) if payload is not None else None)
    if result.returncode != 0:
        return None
    return json.loads(result.stdout) if result.stdout.strip() else {}


def paged(path: str, key: str | None = None) -> list:
    items: list = []
    sep = "&" if "?" in path else "?"
    for page in range(1, 31):
        data = api(f"{path}{sep}per_page=100&page={page}")
        chunk = data[key] if key else data
        items += chunk
        if len(chunk) < 100:
            break
    return items


def pr_files(repo: str, number: int) -> list[str]:
    files = []
    for item in paged(f"repos/{repo}/pulls/{number}/files"):
        files.append(item["filename"])
        if item.get("previous_filename"):
            files.append(item["previous_filename"])
    return files


def summary(text: str) -> None:
    print(text)
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as handle:
            handle.write(text + "\n")


def merge_prs(workdir: str, prs: list[Pr]) -> tuple[list[Pr], list[LeftOut]]:
    bundled: list[Pr] = []
    left_out: list[LeftOut] = []
    for pr in prs:
        run(["git", "fetch", "--no-tags", "--quiet", "origin", f"+refs/pull/{pr.number}/head:refs/test-bundle/pr-{pr.number}"], cwd=workdir)
        head = run(["git", "rev-parse", f"refs/test-bundle/pr-{pr.number}"], cwd=workdir).stdout.strip()
        if head != pr.head_sha:
            left_out.append(LeftOut(pr.number, pr.title, "it got a new commit while this ran; run the workflow again"))
            continue
        merged = run(
            ["git", "merge", "--no-ff", "--no-edit", "-m", f"Test bundle: PR #{pr.number}", pr.head_sha],
            cwd=workdir, check=False,
        )
        if merged.returncode == 0:
            bundled.append(pr)
            continue
        conflicted = run(["git", "diff", "--name-only", "--diff-filter=U"], cwd=workdir, check=False).stdout.split()
        run(["git", "merge", "--abort"], cwd=workdir, check=False)
        left_out.append(LeftOut(pr.number, pr.title, conflict_reason(conflicted, bundled)))
    return bundled, left_out


def find_bundle_pr(repo: str, branch: str) -> dict | None:
    owner = repo.split("/")[0]
    pulls = api(f"repos/{repo}/pulls?state=open&head={owner}:{branch}&per_page=10")
    return pulls[0] if pulls else None


def find_ci_run(repo: str, branch: str, sha: str) -> int | None:
    for _ in range(24):
        data = api(f"repos/{repo}/actions/workflows/android.yml/runs?branch={branch}&event=workflow_dispatch&head_sha={sha}&per_page=10")
        runs = [r for r in data.get("workflow_runs", []) if r.get("head_sha") == sha]
        if runs:
            return int(runs[0]["id"])
        time.sleep(5)
    return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--repo", required=True)
    parser.add_argument("--branch", default=BRANCH)
    parser.add_argument("--force", action="store_true", help="rebuild even when nothing changed")
    parser.add_argument("--dry-run", action="store_true", help="merge locally and print the PR body; push nothing")
    args = parser.parse_args(argv)
    repo, branch = args.repo, args.branch
    run_url = f"{os.environ.get('GITHUB_SERVER_URL', 'https://github.com')}/{repo}/actions/runs/{os.environ.get('GITHUB_RUN_ID', '0')}"

    main_sha = api(f"repos/{repo}/commits/main")["sha"]
    candidates: list[Pr] = []
    left_out: list[LeftOut] = []
    for data in sorted(paged(f"repos/{repo}/pulls?state=open&base=main"), key=lambda d: d["number"]):
        pr = pr_from_json(data)
        if pr.head_ref == branch and pr.head_repo == repo:
            continue
        pr.files = pr_files(repo, pr.number) if pr.head_repo == repo else []
        checks = checks_state(paged(f"repos/{repo}/commits/{pr.head_sha}/check-runs?filter=latest", "check_runs")) if pr.head_repo == repo else "none"
        reason = skip_reason(pr, repo, branch, checks)
        if reason:
            left_out.append(LeftOut(pr.number, pr.title, reason))
        else:
            candidates.append(pr)

    workdir = tempfile.mkdtemp(prefix="test-bundle-")
    run(["git", "fetch", "--no-tags", "--quiet", "origin", main_sha])
    run(["git", "worktree", "add", "--detach", workdir, main_sha])
    run(["git", "config", "user.name", "github-actions[bot]"], cwd=workdir)
    run(["git", "config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com"], cwd=workdir)
    bundled, conflicts = merge_prs(workdir, candidates)
    left_out = sorted(left_out + conflicts, key=lambda item: item.number)

    existing = find_bundle_pr(repo, branch)
    summary(f"### Test bundle\n\nReady for a phone test and merged: {', '.join(f'#{p.number}' for p in bundled) or 'none'}.")
    for item in left_out:
        summary(f"- Left out #{item.number}: {item.reason}.")

    if len(bundled) < 2:
        summary("\nFewer than two PRs to test together: each one's own preview APK is enough.")
        if existing and not args.dry_run:
            api(f"repos/{repo}/issues/{existing['number']}/comments", "POST",
                {"body": "[Test bundle] Closing: fewer than two open PRs are ready for a phone test together."})
            api(f"repos/{repo}/pulls/{existing['number']}", "PATCH", {"state": "closed"})
            api(f"repos/{repo}/git/refs/heads/{branch}", "DELETE", check=False)
            summary(f"Closed the old test PR #{existing['number']}.")
        return 0

    fp = fingerprint(main_sha, bundled)
    if existing and marker_of(existing.get("body")) == fp and not args.force:
        summary(f"\nNothing changed since test PR #{existing['number']} was built; nothing to do.")
        return 0

    sha = run(["git", "rev-parse", "HEAD"], cwd=workdir).stdout.strip()
    title = pr_title(bundled)
    if args.dry_run:
        print("\n--- dry run: test PR title ---\n" + title)
        print("--- body ---\n" + pr_body(repo, main_sha, bundled, left_out, run_url))
        return 0

    run(["git", "push", "--force", "origin", f"HEAD:refs/heads/{branch}"], cwd=workdir)
    body = pr_body(repo, main_sha, bundled, left_out, run_url)
    if existing:
        number = int(existing["number"])
        api(f"repos/{repo}/pulls/{number}", "PATCH", {"title": title, "body": body})
    else:
        created = api(f"repos/{repo}/pulls", "POST",
                      {"title": title, "body": body, "head": branch, "base": "main", "draft": True}, check=False)
        if not created:
            raise SystemExit(
                "GitHub refused to open the test PR. In Settings > Actions > General, turn on "
                "'Allow GitHub Actions to create and approve pull requests', then run this again."
            )
        number = int(created["number"])
    summary(f"\nTest PR: #{number} at {sha[:7]}.")

    api(f"repos/{repo}/actions/workflows/android.yml/dispatches", "POST",
        {"ref": branch, "inputs": {"preview_pr": str(number)}})
    ci_run = find_ci_run(repo, branch, sha)
    if ci_run is None:
        raise SystemExit("The Android build on the test branch did not start; run this workflow again.")
    api(f"repos/{repo}/actions/workflows/pr-preview-auto.yml/dispatches", "POST",
        {"ref": "main", "inputs": {"ci_run": str(ci_run)}})
    summary(f"Android build: run {ci_run}. Its preview APK goes up as soon as its build job passes.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
