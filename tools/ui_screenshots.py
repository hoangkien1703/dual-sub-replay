#!/usr/bin/env python3
"""
Finds the device-test screenshots a PR changed and writes the PR comment that shows them
(owner OK 2026-12-11, docs/specs/2026-12-11-ui-screenshots-on-prs.md).

The device tests save about 250 screenshots with saveUiEvidence (CI's `pixel2-api36-test-reports`
artifact, under `.../ui-evidence/`). The status bar is in demo mode, so a screen that did not change
gives the same file on every run. This script compares the PR run's screenshots with main's last green
run, file by file:

  changed   the same name, a different picture
  new       only the PR has it (a new test or a renamed picture)
  removed   only main has it (listed only when the PR's device tests all passed)
  unstable  differs, but also differs between main's last two green runs: an animation or a clock
            the test catches at a different moment, not this PR

  compare --before MAIN_DIR --after PR_DIR [--unstable OLDER_MAIN_DIR] --out DIR [--max-pictures N]
        copies the changed and new pictures to DIR/before and DIR/after and writes DIR/result.json
  comment DIR/result.json --base-url URL --run-url URL --commit SHA [--tests-failed]
        prints the comment's Markdown

Every file is checked before it is copied: a PNG signature, a sane size, and a plain name. Nothing in
the artifacts is ever run. Standard library only.
"""

import argparse
import hashlib
import json
import re
import shutil
import struct
import sys
from pathlib import Path

MARKER = "<!-- ui-screenshots -->"
EVIDENCE_FOLDER = "ui-evidence"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$")
MAX_FILE_BYTES = 8 * 1024 * 1024
MAX_SIDE = 4096
DEFAULT_MAX_PICTURES = 24
# GitHub refuses comments over 65,536 characters; long name lists are cut well before that.
MAX_LISTED_NAMES = 120
PICTURE_WIDTH = 270


def png_size(data: bytes):
    """(width, height) of a PNG, or None when the bytes are not a plain PNG of a sane size."""
    if len(data) < 33 or not data.startswith(PNG_SIGNATURE) or data[12:16] != b"IHDR":
        return None
    width, height = struct.unpack(">II", data[16:24])
    if not (0 < width <= MAX_SIDE and 0 < height <= MAX_SIDE):
        return None
    return width, height


def collect(root):
    """{name: (path, sha256, (width, height))} for every screenshot under an `ui-evidence` folder.

    A name that shows up twice keeps its first file in path order. Files with odd names, over the
    size limit, or that are not PNGs are left out and named in the returned notes.
    """
    shots = {}
    notes = []
    if root is None or not Path(root).is_dir():
        return shots, notes
    for path in sorted(Path(root).rglob("*.png")):
        if EVIDENCE_FOLDER not in path.parts[:-1] or path.is_symlink() or not path.is_file():
            continue
        name = path.stem
        if not NAME.match(name):
            notes.append(f"skipped a picture with an unusual name in {path.parent.name}")
            continue
        if path.stat().st_size > MAX_FILE_BYTES:
            notes.append(f"skipped {name}: larger than {MAX_FILE_BYTES // (1024 * 1024)} MB")
            continue
        data = path.read_bytes()
        size = png_size(data)
        if size is None:
            notes.append(f"skipped {name}: not a readable PNG")
            continue
        if name in shots:
            notes.append(f"{name} was saved twice; kept the first")
            continue
        shots[name] = (path, hashlib.sha256(data).hexdigest(), size)
    return shots, notes


def compare(before, after, unstable=None):
    """Sorts the PR's screenshots against main's. Each argument is collect()'s dictionary."""
    unstable = unstable or {}
    result = {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 0}
    for name in sorted(after):
        _, after_hash, after_size = after[name]
        if name not in before:
            result["new"].append({"name": name, "size": list(after_size)})
            continue
        _, before_hash, before_size = before[name]
        if before_hash == after_hash:
            result["unchanged"] += 1
            continue
        if name in unstable and unstable[name][1] != before_hash:
            result["unstable"].append(name)
            continue
        result["changed"].append(
            {"name": name, "before_size": list(before_size), "size": list(after_size)}
        )
    result["removed"] = sorted(set(before) - set(after))
    return result


def copy_pictures(result, before, after, out, max_pictures):
    """Copies the first max_pictures changed (then new) pictures; marks each entry `pictured`."""
    out = Path(out)
    (out / "before").mkdir(parents=True, exist_ok=True)
    (out / "after").mkdir(parents=True, exist_ok=True)
    budget = max_pictures
    for entry in result["changed"]:
        entry["pictured"] = budget > 0
        if entry["pictured"]:
            shutil.copyfile(before[entry["name"]][0], out / "before" / f"{entry['name']}.png")
            shutil.copyfile(after[entry["name"]][0], out / "after" / f"{entry['name']}.png")
            budget -= 1
    for entry in result["new"]:
        entry["pictured"] = budget > 0
        if entry["pictured"]:
            shutil.copyfile(after[entry["name"]][0], out / "after" / f"{entry['name']}.png")
            budget -= 1


def _names(names):
    shown = [f"`{name}`" for name in names[:MAX_LISTED_NAMES]]
    more = len(names) - len(shown)
    return ", ".join(shown) + (f" and {more} more" if more > 0 else "")


def _picture(base_url, side, name):
    return f'<img src="{base_url}/{side}/{name}.png" width="{PICTURE_WIDTH}" alt="{name} ({side})">'


def comment(result, base_url, run_url, commit, tests_failed=False):
    """The PR comment. It starts with MARKER so the workflow can find and update its own comment."""
    base_url = base_url.rstrip("/")
    changed, new = result["changed"], result["new"]
    lines = [MARKER, "### UI screenshots", ""]
    if not changed and not new:
        lines.append(
            f"No screen looks different from main in [this run's device tests]({run_url}) "
            f"(commit `{commit[:7]}`, {result['unchanged']} screenshots compared)."
        )
    else:
        counts = []
        if changed:
            counts.append(f"{len(changed)} changed")
        if new:
            counts.append(f"{len(new)} new")
        lines.append(
            f"{' and '.join(counts)} compared with main, from [this run's device tests]({run_url}) "
            f"(commit `{commit[:7]}`). Before is main's last green run."
        )
    if tests_failed:
        lines += ["", "Some device tests failed, so some screenshots may be missing from this run."]

    pictured_changed = [entry for entry in changed if entry.get("pictured")]
    if pictured_changed:
        lines += ["", "| Screenshot | Main | This PR |", "| --- | --- | --- |"]
        for entry in pictured_changed:
            name = entry["name"]
            label = f"`{name}`"
            if entry["before_size"] != entry["size"]:
                label += "<br>size changed"
            lines.append(
                f"| {label} | {_picture(base_url, 'before', name)} | {_picture(base_url, 'after', name)} |"
            )
    pictured_new = [entry for entry in new if entry.get("pictured")]
    if pictured_new:
        lines += ["", "| New screenshot | This PR |", "| --- | --- |"]
        for entry in pictured_new:
            lines.append(f"| `{entry['name']}` | {_picture(base_url, 'after', entry['name'])} |")
    left_out = [entry["name"] for entry in changed + new if not entry.get("pictured")]
    if left_out:
        lines += ["", f"Also different, without pictures here (see the run's artifact): {_names(left_out)}."]
    if result["removed"] and not tests_failed:
        lines += ["", f"No longer saved by this PR's tests: {_names(result['removed'])}."]
    if result["unstable"]:
        lines += [
            "",
            "<details><summary>"
            f"{len(result['unstable'])} more differ, but they also differ between main's last two runs"
            "</summary>",
            "",
            _names(result["unstable"]) + ".",
            "</details>",
        ]
    lines += ["", "_Posted by the UI screenshots workflow. Agents check these pictures before handing a PR over._"]
    return "\n".join(lines) + "\n"


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    run = commands.add_parser("compare")
    run.add_argument("--before", required=True)
    run.add_argument("--after", required=True)
    run.add_argument("--unstable")
    run.add_argument("--out", required=True)
    run.add_argument("--max-pictures", type=int, default=DEFAULT_MAX_PICTURES)
    write = commands.add_parser("comment")
    write.add_argument("result")
    write.add_argument("--base-url", required=True)
    write.add_argument("--run-url", required=True)
    write.add_argument("--commit", required=True)
    write.add_argument("--tests-failed", action="store_true")
    args = parser.parse_args(argv)

    if args.command == "compare":
        before, before_notes = collect(args.before)
        after, after_notes = collect(args.after)
        unstable, _ = collect(args.unstable)
        if not after:
            print("The PR run saved no screenshots; nothing to compare.", file=sys.stderr)
        result = compare(before, after, unstable)
        copy_pictures(result, before, after, args.out, args.max_pictures)
        result["notes"] = sorted(set(before_notes + after_notes))
        result["compared"] = bool(before and after)
        Path(args.out, "result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
        print(
            f"{len(after)} PR screenshots, {len(before)} on main: {len(result['changed'])} changed, "
            f"{len(result['new'])} new, {len(result['removed'])} removed, "
            f"{len(result['unstable'])} unstable, {result['unchanged']} unchanged."
        )
        for note in result["notes"]:
            print(f"Note: {note}")
        return 0

    result = json.loads(Path(args.result).read_text(encoding="utf-8"))
    sys.stdout.write(comment(result, args.base_url, args.run_url, args.commit, args.tests_failed))
    return 0


if __name__ == "__main__":
    sys.exit(main())
