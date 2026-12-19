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
  status bar  differs only in the status bar's rows: the emulator sometimes draws an extra icon there
            (a satellite, 2026-12-19), so these are listed by name without pictures
  unstable  differs, but also differs between main's last two green runs: an animation or a clock
            the test catches at a different moment, not this PR

New pictures get the comment's picture budget before changed ones, since a new screen has never been
looked at (2026-12-19: about 57 status-bar diffs once filled the budget and hid a PR's 4 new screens).

Animation clips (docs/specs/2026-12-14-motion-clips-on-prs.md) are frame series saved by saveUiMotion and
the holiday effect tests as `frames-<name>[.<N>ms]-<NNN>.webp` in the same folder (100 ms frames when the
name has no `.<N>ms`). A clip counts as unchanged when every frame file is identical, as changed, new,
removed or unstable like a screenshot otherwise. Changed and new clips are copied frame by frame to
DIR/motion/before/<name>/ and DIR/motion/after/<name>/ (frame-000.webp ...); the workflow turns each
folder into <name>.gif.

  compare --before MAIN_DIR --after PR_DIR [--unstable OLDER_MAIN_DIR] --out DIR [--max-pictures N]
          [--max-clips N]
        copies the changed and new pictures to DIR/before and DIR/after, the clips to DIR/motion, and
        writes DIR/result.json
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
# The CI emulator is a Pixel 2 (420 dpi): its status bar is 24 dp, 63 pixel rows at the top of a picture.
# Only whole-screen pictures, upright or sideways, have it; any other picture is compared in full.
STATUS_BAR_ROWS = 63
SCREEN_SIZES = {(1080, 1920), (1920, 1080)}

MOTION_FRAME = re.compile(r"^frames-([A-Za-z0-9][A-Za-z0-9_-]{0,79})(?:\.([1-9][0-9]{1,3})ms)?-([0-9]{3})\.webp$")
DEFAULT_FRAME_MS = 100
MAX_CLIP_FRAMES = 200
MAX_FRAME_BYTES = 2 * 1024 * 1024
DEFAULT_MAX_CLIPS = 6
GIF_WIDTH = 270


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


def is_webp(data: bytes) -> bool:
    """True for a RIFF WebP file whose RIFF size matches its length (what Bitmap.compress writes)."""
    if len(data) < 16 or data[:4] != b"RIFF" or data[8:12] != b"WEBP":
        return False
    (riff_size,) = struct.unpack("<I", data[4:8])
    return riff_size + 8 == len(data) and data[12:15] == b"VP8"


def collect_clips(root):
    """{name: {"frame_ms": N, "frames": [(path, sha256), ...]}} for every animation clip under `ui-evidence`.

    A clip is left out, with a note, when a frame is not a WebP, is too large, its frames don't number
    0, 1, 2 ... without gaps, it has more than MAX_CLIP_FRAMES frames, or two frame rates share a name.
    """
    clips, notes, broken = {}, [], set()
    if root is None or not Path(root).is_dir():
        return clips, notes
    found = {}
    for path in sorted(Path(root).rglob("frames-*.webp")):
        if EVIDENCE_FOLDER not in path.parts[:-1] or path.is_symlink() or not path.is_file():
            continue
        match = MOTION_FRAME.match(path.name)
        if not match:
            notes.append(f"skipped an animation frame with an unusual name in {path.parent.name}")
            continue
        name, frame_ms, number = match.group(1), int(match.group(2) or DEFAULT_FRAME_MS), int(match.group(3))
        clip = found.setdefault(name, {"frame_ms": frame_ms, "frames": {}})
        if clip["frame_ms"] != frame_ms:
            notes.append(f"skipped clip {name}: frames with two different frame rates")
            broken.add(name)
            continue
        if number in clip["frames"]:
            continue
        if path.stat().st_size > MAX_FRAME_BYTES:
            notes.append(f"skipped clip {name}: a frame is larger than {MAX_FRAME_BYTES // (1024 * 1024)} MB")
            broken.add(name)
            continue
        data = path.read_bytes()
        if not is_webp(data):
            notes.append(f"skipped clip {name}: a frame is not a readable WebP")
            broken.add(name)
            continue
        clip["frames"][number] = (path, hashlib.sha256(data).hexdigest())
    for name, clip in sorted(found.items()):
        if name in broken:
            continue
        numbers = sorted(clip["frames"])
        if len(numbers) > MAX_CLIP_FRAMES:
            notes.append(f"skipped clip {name}: more than {MAX_CLIP_FRAMES} frames")
            continue
        if numbers != list(range(len(numbers))):
            notes.append(f"skipped clip {name}: frames are missing")
            continue
        clips[name] = {"frame_ms": clip["frame_ms"], "frames": [clip["frames"][n] for n in numbers]}
    return clips, notes


def _same_clip(first, second):
    return first["frame_ms"] == second["frame_ms"] and [f[1] for f in first["frames"]] == [
        f[1] for f in second["frames"]
    ]


def compare_clips(before, after, unstable=None):
    """Sorts the PR's clips against main's, like compare() does for screenshots."""
    unstable = unstable or {}
    result = {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 0}
    for name in sorted(after):
        entry = {"name": name, "frame_ms": after[name]["frame_ms"], "frames": len(after[name]["frames"])}
        if name not in before:
            result["new"].append(entry)
        elif _same_clip(before[name], after[name]):
            result["unchanged"] += 1
        elif name in unstable and not _same_clip(unstable[name], before[name]):
            result["unstable"].append(name)
        else:
            entry["before_frame_ms"] = before[name]["frame_ms"]
            result["changed"].append(entry)
    result["removed"] = sorted(set(before) - set(after))
    return result


def copy_clips(result, before, after, out, max_clips):
    """Copies the frames of the first max_clips changed (then new) clips; marks each entry `pictured`."""
    budget = max_clips
    for kind in ("changed", "new"):
        for entry in result[kind]:
            entry["pictured"] = budget > 0
            if not entry["pictured"]:
                continue
            sides = [("after", after)] + ([("before", before)] if kind == "changed" else [])
            for side, clips in sides:
                folder = Path(out) / "motion" / side / entry["name"]
                folder.mkdir(parents=True, exist_ok=True)
                for number, (path, _) in enumerate(clips[entry["name"]]["frames"]):
                    shutil.copyfile(path, folder / f"frame-{number:03d}.webp")
            budget -= 1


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


def looks_same(first: bytes, second: bytes, tolerance=PIXEL_TOLERANCE, skip_rows=0) -> bool:
    """True when two PNGs have the same size and no color channel differs by more than tolerance.

    Differences in the first skip_rows rows (the status bar) don't count when skip_rows is given.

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
    if not differing or differing[-1] < skip_rows:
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
                if row >= skip_rows and pixels_a != pixels_b and max(map(abs, map(operator.sub, pixels_a, pixels_b))) > tolerance:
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


def _same_below_status_bar(first, second):
    """Whether two whole-screen collect() entries differ only in the status bar's rows."""
    if tuple(first[2]) not in SCREEN_SIZES or tuple(second[2]) not in SCREEN_SIZES:
        return False
    return looks_same(Path(first[0]).read_bytes(), Path(second[0]).read_bytes(), skip_rows=STATUS_BAR_ROWS)


def compare(before, after, unstable=None):
    """Sorts the PR's screenshots against main's. Each argument is collect()'s dictionary."""
    unstable = unstable or {}
    result = {"changed": [], "new": [], "removed": [], "status_bar": [], "unstable": [], "unchanged": 0}
    for name in sorted(after):
        after_size = after[name][2]
        if name not in before:
            result["new"].append({"name": name, "size": list(after_size)})
            continue
        before_size = before[name][2]
        if _same(before[name], after[name]):
            result["unchanged"] += 1
            continue
        if _same_below_status_bar(before[name], after[name]):
            result["status_bar"].append(name)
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
    """Copies the first max_pictures new (then changed) pictures; marks each entry `pictured`.

    New pictures go first: nobody has seen them yet, while a changed one can be compared with main's.
    """
    out = Path(out)
    (out / "before").mkdir(parents=True, exist_ok=True)
    (out / "after").mkdir(parents=True, exist_ok=True)
    budget = max_pictures
    for entry in result["new"]:
        entry["pictured"] = budget > 0
        if entry["pictured"]:
            shutil.copyfile(after[entry["name"]][0], out / "after" / f"{entry['name']}.png")
            budget -= 1
    for entry in result["changed"]:
        entry["pictured"] = budget > 0
        if entry["pictured"]:
            shutil.copyfile(before[entry["name"]][0], out / "before" / f"{entry['name']}.png")
            shutil.copyfile(after[entry["name"]][0], out / "after" / f"{entry['name']}.png")
            budget -= 1


def _names(names):
    shown = [f"`{name}`" for name in names[:MAX_LISTED_NAMES]]
    more = len(names) - len(shown)
    return ", ".join(shown) + (f" and {more} more" if more > 0 else "")


def _picture(base_url, side, name):
    return f'<img src="{base_url}/{side}/{name}.png" width="{PICTURE_WIDTH}" alt="{name} ({side})">'


def _clip(base_url, side, name):
    return f'<img src="{base_url}/motion/{side}/{name}.gif" width="{GIF_WIDTH}" alt="{name} ({side}, animation)">'


def _clip_lines(motion, base_url, tests_failed):
    """The Animations part of the comment: changed clips beside main's, then new ones, then the lists."""
    lines = []
    changed = [entry for entry in motion["changed"] if entry.get("pictured")]
    if changed:
        lines += ["", "| Animation | Main | This PR |", "| --- | --- | --- |"]
        for entry in changed:
            label = f"`{entry['name']}`<br>{entry['frames']} frames, {entry['frame_ms']} ms each"
            lines.append(
                f"| {label} | {_clip(base_url, 'before', entry['name'])} | {_clip(base_url, 'after', entry['name'])} |"
            )
    new = [entry for entry in motion["new"] if entry.get("pictured")]
    if new:
        lines += ["", "| New animation | This PR |", "| --- | --- |"]
        for entry in new:
            label = f"`{entry['name']}`<br>{entry['frames']} frames, {entry['frame_ms']} ms each"
            lines.append(f"| {label} | {_clip(base_url, 'after', entry['name'])} |")
    left_out = [entry["name"] for entry in motion["changed"] + motion["new"] if not entry.get("pictured")]
    if left_out:
        lines += ["", f"Animations also different, without clips here (see the run's artifact): {_names(left_out)}."]
    if motion["removed"] and not tests_failed:
        lines += ["", f"Animations no longer saved by this PR's tests: {_names(motion['removed'])}."]
    if motion["unstable"]:
        lines += [
            "",
            f"Animations that also differ between main's last two runs (not shown): {_names(motion['unstable'])}.",
        ]
    return lines


def comment(result, base_url, run_url, commit, tests_failed=False):
    """The PR comment. It starts with MARKER so the workflow can find and update its own comment."""
    base_url = base_url.rstrip("/")
    changed, new = result["changed"], result["new"]
    motion = result.get("motion") or {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 0}
    lines = [MARKER, "### UI screenshots", ""]
    if not changed and not new and (motion["changed"] or motion["new"]):
        lines.append(
            f"No still screen looks different from main in [this run's device tests]({run_url}) "
            f"(commit `{commit[:7]}`, {result['unchanged']} screenshots compared), but some animations do."
        )
    elif not changed and not new:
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

    pictured_new = [entry for entry in new if entry.get("pictured")]
    if pictured_new:
        lines += ["", "| New screenshot | This PR |", "| --- | --- |"]
        for entry in pictured_new:
            lines.append(f"| `{entry['name']}` | {_picture(base_url, 'after', entry['name'])} |")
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
    left_out = [entry["name"] for entry in new + changed if not entry.get("pictured")]
    if left_out:
        lines += ["", f"Also different, without pictures here (see the run's artifact): {_names(left_out)}."]
    if result["removed"] and not tests_failed:
        lines += ["", f"No longer saved by this PR's tests: {_names(result['removed'])}."]
    status_bar = result.get("status_bar") or []
    if status_bar:
        lines += [
            "",
            "<details><summary>"
            f"{len(status_bar)} more differ only in the status bar (the emulator's icons), not shown"
            "</summary>",
            "",
            _names(status_bar) + ".",
            "</details>",
        ]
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
    if motion["changed"] or motion["new"] or motion["removed"] or motion["unstable"]:
        lines += ["", "#### Animations"]
        lines += _clip_lines(motion, base_url, tests_failed)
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
    run.add_argument("--max-clips", type=int, default=DEFAULT_MAX_CLIPS)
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
        clips_before, clip_notes_before = collect_clips(args.before)
        clips_after, clip_notes_after = collect_clips(args.after)
        clips_unstable, _ = collect_clips(args.unstable)
        result["motion"] = compare_clips(clips_before, clips_after, clips_unstable)
        copy_clips(result["motion"], clips_before, clips_after, args.out, args.max_clips)
        result["notes"] = sorted(set(before_notes + after_notes + clip_notes_before + clip_notes_after))
        result["compared"] = bool(before and after)
        Path(args.out, "result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
        print(
            f"{len(after)} PR screenshots, {len(before)} on main: {len(result['changed'])} changed, "
            f"{len(result['new'])} new, {len(result['removed'])} removed, "
            f"{len(result['status_bar'])} status bar only, {len(result['unstable'])} unstable, "
            f"{result['unchanged']} unchanged."
        )
        motion = result["motion"]
        print(
            f"{len(clips_after)} PR clips, {len(clips_before)} on main: {len(motion['changed'])} changed, "
            f"{len(motion['new'])} new, {len(motion['removed'])} removed, "
            f"{len(motion['unstable'])} unstable, {motion['unchanged']} unchanged."
        )
        for note in result["notes"]:
            print(f"Note: {note}")
        return 0

    result = json.loads(Path(args.result).read_text(encoding="utf-8"))
    sys.stdout.write(comment(result, args.base_url, args.run_url, args.commit, args.tests_failed))
    return 0


if __name__ == "__main__":
    sys.exit(main())
