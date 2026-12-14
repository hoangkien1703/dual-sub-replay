#!/usr/bin/env python3
"""
Finds the device-test screenshots a PR changed and writes the PR comment that shows them
(owner OK 2026-12-11, docs/specs/2026-12-11-ui-screenshots-on-prs.md).

The device tests save about 250 screenshots with saveUiEvidence (CI's `pixel2-api36-test-reports`
artifact, under `.../ui-evidence/`). The status bar is in demo mode, so a screen that did not change
gives nearly the same picture on every run. Nearly: the emulator can draw the status bar's clock and
icons a shade differently from one run to the next (1 or 2 out of 255), so two pictures count as the
same when no pixel channel differs by more than PIXEL_TOLERANCE (2026-12-14,
docs/specs/2026-12-14-stable-ui-screenshots.md). This script compares the PR run's screenshots with
main's last green run, picture by picture:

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
import operator
import re
import shutil
import struct
import sys
import zlib
from itertools import accumulate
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
# Largest difference in one color channel (0-255) that still counts as the same picture. The status bar's
# run-to-run shading differs by 1 or 2; a real color change in the app is far larger.
PIXEL_TOLERANCE = 4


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


def _png_scanlines(data: bytes):
    """(width, height, bytes per pixel, decompressed filtered scanlines) of an 8-bit RGB or RGBA PNG
    without interlacing, which is what Android's Bitmap.compress writes; None for anything else."""
    size = png_size(data)
    if size is None:
        return None
    position, idat, header = len(PNG_SIGNATURE), [], None
    while position + 8 <= len(data):
        (length,) = struct.unpack(">I", data[position : position + 4])
        kind = data[position + 4 : position + 8]
        body = data[position + 8 : position + 8 + length]
        if kind == b"IHDR":
            header = struct.unpack(">IIBBBBB", body)
        elif kind == b"IDAT":
            idat.append(body)
        elif kind == b"IEND":
            break
        position += 12 + length
    if header is None:
        return None
    width, height, depth, color, _, _, interlace = header
    if depth != 8 or color not in (2, 6) or interlace != 0:
        return None
    pixel = 3 if color == 2 else 4
    expected = (width * pixel + 1) * height
    try:
        inflater = zlib.decompressobj()
        raw = inflater.decompress(b"".join(idat), expected)
    except zlib.error:
        return None
    if len(raw) != expected:
        return None
    return width, height, pixel, raw


def _byte_masks(length):
    return int.from_bytes(b"\x7f" * length, "big"), int.from_bytes(b"\x80" * length, "big")


def _unfilter(kind, line, previous, pixel, masks):
    """One scanline's pixel bytes from its filtered bytes and the row above (PNG spec, section 9)."""
    if kind == 0:
        return line
    if kind == 1:
        out = bytearray(len(line))
        for channel in range(pixel):
            out[channel::pixel] = bytes(map((255).__and__, accumulate(line[channel::pixel], operator.add)))
        return bytes(out)
    if kind == 2:
        # Byte-wise addition modulo 256 in one big-integer step: low seven bits add, top bits XOR.
        low, high = masks
        a, b = int.from_bytes(line, "big"), int.from_bytes(previous, "big")
        return (((a & low) + (b & low)) ^ ((a ^ b) & high)).to_bytes(len(line), "big")
    out = bytearray(line)
    for i in range(len(out)):
        left = out[i - pixel] if i >= pixel else 0
        up = previous[i]
        if kind == 3:
            out[i] = (out[i] + ((left + up) >> 1)) & 255
        elif kind == 4:
            corner = previous[i - pixel] if i >= pixel else 0
            estimate = left + up - corner
            pa, pb, pc = abs(estimate - left), abs(estimate - up), abs(estimate - corner)
            predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else corner)
            out[i] = (out[i] + predictor) & 255
        else:
            raise ValueError("unknown PNG filter")
    return bytes(out)


def looks_same(first: bytes, second: bytes, tolerance=PIXEL_TOLERANCE) -> bool:
    """True when two PNGs have the same size and no color channel differs by more than tolerance.

    Rows whose compressed-filtered bytes match are only decoded as far as a later row needs them, so a
    picture that differs only in the status bar decodes about 50 rows, not 1,920.
    """
    if first == second:
        return True
    a, b = _png_scanlines(first), _png_scanlines(second)
    if a is None or b is None or a[:3] != b[:3]:
        return False
    width, height, pixel, raw_a = a
    raw_b = b[3]
    stride = width * pixel + 1
    rows = [(row * stride, (row + 1) * stride) for row in range(height)]
    differing = [row for row, (start, end) in enumerate(rows) if raw_a[start:end] != raw_b[start:end]]
    if not differing:
        return True
    masks = _byte_masks(stride - 1)
    previous_a = previous_b = bytes(stride - 1)
    try:
        for row in range(differing[-1] + 1):
            line_a = raw_a[row * stride : (row + 1) * stride]
            line_b = raw_b[row * stride : (row + 1) * stride]
            pixels_a = _unfilter(line_a[0], line_a[1:], previous_a, pixel, masks)
            if line_a == line_b and previous_a == previous_b:
                pixels_b = pixels_a
            else:
                pixels_b = _unfilter(line_b[0], line_b[1:], previous_b, pixel, masks)
                if pixels_a != pixels_b and max(map(abs, map(operator.sub, pixels_a, pixels_b))) > tolerance:
                    return False
            previous_a, previous_b = pixels_a, pixels_b
    except ValueError:
        return False
    return True


def _same(first, second):
    """Whether two collect() entries show the same picture: equal files, or equal within the tolerance."""
    if first[1] == second[1]:
        return True
    return looks_same(Path(first[0]).read_bytes(), Path(second[0]).read_bytes())


def compare(before, after, unstable=None):
    """Sorts the PR's screenshots against main's. Each argument is collect()'s dictionary."""
    unstable = unstable or {}
    result = {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 0}
    for name in sorted(after):
        after_size = after[name][2]
        if name not in before:
            result["new"].append({"name": name, "size": list(after_size)})
            continue
        before_size = before[name][2]
        if _same(before[name], after[name]):
            result["unchanged"] += 1
            continue
        if name in unstable and not _same(unstable[name], before[name]):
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
