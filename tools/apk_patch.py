#!/usr/bin/env python3
"""Small update patches between two APKs (owner picks 2026-11-08 and 2026-12-20).

Between releases most of an APK stays byte for byte the same: the native libraries and data files
keep their compressed bytes, and only classes.dex, resources.arsc and a few small files change. A
patch lists the new APK as pieces copied from the installed APK plus the new bytes, so a phone
downloads a few MB instead of the whole 30 MB file. The app (`data/UpdatePatches.kt`) rebuilds the
new APK from its own installed copy and still checks the result against the release's SHA-256.

Format 1 (all numbers big-endian) sends each changed file whole (about 4.3 MB in December 2026):

    "DSRPATCH" 1                       magic and format version
    old size (8) old SHA-256 (32)      the APK the patch starts from
    new size (8) new SHA-256 (32)      the APK it makes
    zlib stream of operations:
      1, offset (8), length (8)        copy bytes from the old APK
      2, length (4), bytes             new bytes
      0                                end

Format 2 ("DSRPATCH" 2, docs/specs/2026-12-20-finer-update-patches.md) adds one operation that
patches inside a changed file (about 1.7 MB). The phone unpacks the old file, applies a bsdiff-style
difference to its bytes and, for a deflated file, compresses the result again with zlib level 6,
the setting Gradle's APK packager uses; the tool only writes this operation when that gives back the
new APK's exact bytes, and the app checks the whole APK's SHA-256 as always:

      3, old start (8), old length (8), old method (1), new method (1),
         old size (8), new size (8), new length (8), steps (4),
         then per step: add (4), copy (4), seek (8, signed);
         then every step's add bytes (added to the old bytes), then every step's copy bytes
                                       methods: 0 stored, 8 deflated; sizes unpacked
"""

import argparse
import hashlib
import io
import json
from pathlib import Path
import struct
import zipfile
import zlib


MAGIC = b"DSRPATCH"
VERSION = 1
FINE_VERSION = 2
COPY = 1
DATA = 2
ENTRY = 3
END = 0
STORED = 0
DEFLATED = 8
# Files smaller than this are sent whole: a difference saves little on them.
MIN_FINE = 4096
# The app unpacks one file in memory (MAX_ENTRY_BYTES in UpdatePatches.kt).
MAX_ENTRY_BYTES = 64 * 1024 * 1024
# A format 2 patch is published only when it is at least this much smaller than format 1.
MIN_FINE_SAVING = 64 * 1024
# Pieces shorter than this are cheaper as new bytes than as a copy.
MIN_COPY = 64
# Never more new bytes in one operation than this; the app reads them in one buffer.
MAX_DATA = 1 << 20
# The app refuses a patch that would make a bigger APK (MAX_UPDATE_BYTES in AppUpdates.kt).
MAX_APK_BYTES = 150 * 1024 * 1024


def _entry_ranges(data):
    """Each entry's compressed bytes in [data]: {name: (start, length, crc, compress_type, size)}."""
    ranges = {}
    try:
        archive = zipfile.ZipFile(io.BytesIO(data))
    except zipfile.BadZipFile:
        return ranges  # Not an archive: the whole file goes as new bytes.
    with archive:
        for info in archive.infolist():
            header = info.header_offset
            if data[header:header + 4] != b"PK\x03\x04":
                continue
            name_length, extra_length = struct.unpack("<HH", data[header + 26:header + 30])
            start = header + 30 + name_length + extra_length
            ranges[info.filename] = (start, info.compress_size, info.CRC, info.compress_type, info.file_size)
    return ranges


def copy_plan(old, new):
    """Sorted (new_start, old_start, length) pieces of [new] that are the same bytes in [old]."""
    old_ranges = _entry_ranges(old)
    plan = []
    for name, (start, length, crc, kind, _) in _entry_ranges(new).items():
        match = old_ranges.get(name)
        if match is None or length < MIN_COPY:
            continue
        old_start, old_length, old_crc, old_kind, _ = match
        if (old_length, old_crc, old_kind) != (length, crc, kind):
            continue
        if old[old_start:old_start + length] != new[start:start + length]:
            continue
        plan.append((start, old_start, length))
    plan.sort()
    # Entries never overlap in a valid archive; drop any piece that would.
    result, end = [], 0
    for piece in plan:
        if piece[0] >= end:
            result.append(piece)
            end = piece[0] + piece[2]
    return result


def deflate(raw):
    """[raw] compressed like Gradle's APK packager does (zlib level 6, raw deflate); the app does the same."""
    compressor = zlib.compressobj(6, zlib.DEFLATED, -15, 8)
    return compressor.compress(raw) + compressor.flush()


def _unpack(data, kind, size):
    if kind == STORED:
        return data
    raw = zlib.decompress(data, -15)
    if len(raw) != size:
        raise ValueError("A file in the APK is not the size it says")
    return raw


def _difference(old, new):
    """bsdiff steps that turn [old] into [new]: [(add bytes, copy bytes, seek)]."""
    import bsdiff4.core  # Pinned in tools/requirements-patches.txt; only patch makers need it.

    control, added, extra = bsdiff4.core.diff(bytes(old), bytes(new))
    numbers = []
    for at in range(0, len(control), 8):
        # bsdiff's numbers: 63 bits little-endian, the top bit of the last byte is the sign.
        value = int.from_bytes(control[at:at + 8], "little")
        numbers.append(-(value & ~(1 << 63)) if value >> 63 else value)
    steps, a, e = [], 0, 0
    for at in range(0, len(numbers), 3):
        add, copy, seek = numbers[at:at + 3]
        steps.append((added[a:a + add], extra[e:e + copy], seek))
        a += add
        e += copy
    return steps


def fine_plan(old, new, copied):
    """{new_start: operation bytes} for changed files that patch smaller than they download whole.

    [copied] is the copy plan; those files need nothing. A deflated file is only patched when zlib
    level 6 gives back its exact bytes, because the phone has to make them again.
    """
    old_ranges = _entry_ranges(old)
    copied_starts = {start for start, _, _ in copied}
    plan = {}
    for name, (start, length, _, kind, size) in _entry_ranges(new).items():
        match = old_ranges.get(name)
        if match is None or start in copied_starts or length < MIN_FINE or kind not in (STORED, DEFLATED):
            continue
        old_start, old_length, _, old_kind, old_size = match
        if old_kind not in (STORED, DEFLATED) or max(size, old_size) > MAX_ENTRY_BYTES:
            continue
        new_bytes = new[start:start + length]
        try:
            old_raw = _unpack(old[old_start:old_start + old_length], old_kind, old_size)
            new_raw = _unpack(new_bytes, kind, size)
        except (ValueError, zlib.error):
            continue
        if kind == DEFLATED and deflate(new_raw) != new_bytes:
            continue
        steps = _difference(old_raw, new_raw)
        op = bytearray(struct.pack(">BQQBBQQQI", ENTRY, old_start, old_length, old_kind, kind,
                                   len(old_raw), len(new_raw), length, len(steps)))
        # All steps first, then all added bytes, then all new bytes: each part compresses better alone.
        for added, extra, seek in steps:
            op.extend(struct.pack(">IIq", len(added), len(extra), seek))
        for added, _, _ in steps:
            op.extend(added)
        for _, extra, _ in steps:
            op.extend(extra)
        if len(zlib.compress(bytes(op), 6)) < len(zlib.compress(new_bytes, 6)):
            plan[start] = (length, bytes(op))
    return plan


def make_patch(old, new, fine=False):
    """The patch that turns [old] into [new]; [fine] patches inside changed files (format 2)."""
    if len(new) > MAX_APK_BYTES:
        raise ValueError("The new APK is too big for the app to accept")
    ops = bytearray()

    def data(start, end):
        while start < end:
            chunk = new[start:min(end, start + MAX_DATA)]
            ops.extend(struct.pack(">BI", DATA, len(chunk)))
            ops.extend(chunk)
            start += len(chunk)

    copied = copy_plan(old, new)
    pieces = [(new_start, length, struct.pack(">BQQ", COPY, old_start, length))
              for new_start, old_start, length in copied]
    if fine:
        pieces += [(start, length, op) for start, (length, op) in fine_plan(old, new, copied).items()]
    pieces.sort()
    position = 0
    for start, length, op in pieces:
        data(position, start)
        ops.extend(op)
        position = start + length
    data(position, len(new))
    ops.append(END)
    header = (MAGIC + bytes([FINE_VERSION if fine else VERSION])
              + struct.pack(">Q", len(old)) + hashlib.sha256(old).digest()
              + struct.pack(">Q", len(new)) + hashlib.sha256(new).digest())
    return header + zlib.compress(bytes(ops), 9)


def _patched_entry(old, ops, index):
    """The new file bytes of the ENTRY operation at [index] (after its kind), and the next index."""
    (old_start, old_length, old_kind, kind, old_size, size, length,
     count) = struct.unpack(">QQBBQQQI", ops[index:index + 46])
    index += 46
    if old_start + old_length > len(old) or max(old_size, size) > MAX_ENTRY_BYTES:
        raise ValueError("Damaged patch")
    if old_kind not in (STORED, DEFLATED) or kind not in (STORED, DEFLATED):
        raise ValueError("Damaged patch")
    if count > size + 1:
        raise ValueError("Damaged patch")
    try:
        source = _unpack(old[old_start:old_start + old_length], old_kind, old_size)
    except zlib.error as error:
        raise ValueError("The patch starts from another APK") from error
    if len(source) != old_size:
        raise ValueError("The patch starts from another APK")
    steps = [struct.unpack(">IIq", ops[index + 16 * step:index + 16 * step + 16]) for step in range(count)]
    index += 16 * count
    added_at = index
    extra_at = added_at + sum(add for add, _, _ in steps)
    raw = bytearray()
    at = 0
    for add, copy, seek in steps:
        if at < 0 or at + add > len(source) or len(raw) + add + copy > size:
            raise ValueError("Damaged patch")
        raw.extend((a + b) & 0xFF for a, b in zip(ops[added_at:added_at + add], source[at:at + add]))
        added_at += add
        raw.extend(ops[extra_at:extra_at + copy])
        extra_at += copy
        at += add + seek
    index = extra_at
    if len(raw) != size:
        raise ValueError("Damaged patch")
    result = deflate(bytes(raw)) if kind == DEFLATED else bytes(raw)
    if len(result) != length:
        raise ValueError("The patched APK is not the one the patch names")
    return result, index


def apply_patch(old, patch):
    """The APK [patch] makes from [old]; raises ValueError when it does not fit [old] or is damaged."""
    if patch[:8] != MAGIC or patch[8] not in (VERSION, FINE_VERSION):
        raise ValueError("Not an update patch")
    fine = patch[8] == FINE_VERSION
    old_size, = struct.unpack(">Q", patch[9:17])
    old_hash = patch[17:49]
    new_size, = struct.unpack(">Q", patch[49:57])
    new_hash = patch[57:89]
    if len(old) != old_size or hashlib.sha256(old).digest() != old_hash:
        raise ValueError("The patch starts from another APK")
    ops = zlib.decompress(patch[89:])
    out = bytearray()
    index = 0
    while True:
        kind = ops[index]
        index += 1
        if kind == END:
            break
        if kind == COPY:
            offset, length = struct.unpack(">QQ", ops[index:index + 16])
            index += 16
            if offset + length > len(old):
                raise ValueError("The patch copies past the end of the old APK")
            out.extend(old[offset:offset + length])
        elif kind == DATA:
            length, = struct.unpack(">I", ops[index:index + 4])
            index += 4
            out.extend(ops[index:index + length])
            index += length
        elif kind == ENTRY and fine:
            entry, index = _patched_entry(old, ops, index)
            out.extend(entry)
        else:
            raise ValueError("Unknown patch operation")
        if len(out) > new_size:
            raise ValueError("The patch makes a bigger APK than it says")
    if len(out) != new_size or hashlib.sha256(out).digest() != new_hash:
        raise ValueError("The patched APK is not the one the patch names")
    return bytes(out)


def patch_name(version, fine=False):
    """The release asset of the patch from [version] (`update-from-v1.8.24.patch`, or `...-v2.patch`)."""
    return f"update-from-v{version}-v2.patch" if fine else f"update-from-v{version}.patch"


def fine_patches_available():
    """Whether format 2 can be made here: it needs bsdiff4 (tools/requirements-patches.txt)."""
    try:
        import bsdiff4.core  # noqa: F401
    except ImportError:
        return False
    return True


def make_release_patches(new_apk, old_dir, out_dir, fine=True):
    """Patches from each `<old_dir>/<version>/` (its DualSub-Replay.apk and update-info.json) to [new_apk].

    Returns the `patches` entries for the new release's update-info.json, newest first. An old
    release whose APK does not match its own update-info.json is left out. Each release gets a
    format 1 patch, which every app reads, and, when [fine] and bsdiff4 is installed, a smaller
    format 2 patch (`"format": 2`, a `-v2` name that apps before format 2 skip).
    """
    new = Path(new_apk).read_bytes()
    fine = fine and fine_patches_available()
    if not fine:
        print("No format 2 patches: bsdiff4 is not installed")
    entries = []
    for folder in sorted(Path(old_dir).iterdir()):
        info_file, apk_file = folder / "update-info.json", folder / "DualSub-Replay.apk"
        if not info_file.is_file() or not apk_file.is_file():
            continue
        info = json.loads(info_file.read_text())
        old = apk_file.read_bytes()
        if hashlib.sha256(old).hexdigest() != info.get("sha256") or not info.get("version_code"):
            print(f"Skipping {folder.name}: its APK does not match its update-info.json")
            continue
        patch = make_patch(old, new)
        # A patch that saves little is not worth the extra step on the phone.
        if len(patch) > len(new) // 2:
            print(f"Skipping {folder.name}: the patch saves too little ({len(patch):,} bytes)")
            continue
        apply_patch(old, patch)
        common = {"from_version_code": int(info["version_code"]), "from_sha256": info["sha256"]}
        name = patch_name(info["version"])
        Path(out_dir, name).write_bytes(patch)
        print(f"{name}: {len(patch):,} bytes instead of {len(new):,}")
        entries.append({**common, "name": name, "sha256": hashlib.sha256(patch).hexdigest(), "size": len(patch)})
        if not fine:
            continue
        try:
            fine_patch = make_patch(old, new, fine=True)
            apply_patch(old, fine_patch)
        except (ValueError, zlib.error) as error:
            print(f"No format 2 patch from {folder.name}: {error}")
            continue
        # Format 2 costs the phone more work, so it is only offered when it saves a real amount.
        if len(fine_patch) > len(patch) - MIN_FINE_SAVING:
            print(f"No format 2 patch from {folder.name}: it saves too little")
            continue
        fine_name = patch_name(info["version"], fine=True)
        Path(out_dir, fine_name).write_bytes(fine_patch)
        print(f"{fine_name}: {len(fine_patch):,} bytes")
        entries.append({**common, "format": FINE_VERSION, "name": fine_name,
                        "sha256": hashlib.sha256(fine_patch).hexdigest(), "size": len(fine_patch)})
    entries.sort(key=lambda entry: (entry["from_version_code"], entry.get("format", VERSION)), reverse=True)
    return entries


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = parser.add_subparsers(dest="action", required=True)
    make = sub.add_parser("make", help="make one patch")
    make.add_argument("old")
    make.add_argument("new")
    make.add_argument("patch")
    make.add_argument("--fine", action="store_true", help="format 2: patch inside changed files (needs bsdiff4)")
    apply = sub.add_parser("apply", help="apply one patch (for checks)")
    apply.add_argument("old")
    apply.add_argument("patch")
    apply.add_argument("new")
    release = sub.add_parser("release", help="patches from earlier releases, as update-info.json entries")
    release.add_argument("--apk", required=True)
    release.add_argument("--old-releases", required=True)
    release.add_argument("--output-dir", required=True)
    release.add_argument("--entries", required=True, help="JSON file for update_info's patches")
    args = parser.parse_args()
    if args.action == "make":
        old, new = Path(args.old).read_bytes(), Path(args.new).read_bytes()
        patch = make_patch(old, new, fine=args.fine)
        apply_patch(old, patch)
        Path(args.patch).write_bytes(patch)
    elif args.action == "apply":
        Path(args.new).write_bytes(apply_patch(Path(args.old).read_bytes(), Path(args.patch).read_bytes()))
    else:
        Path(args.output_dir).mkdir(parents=True, exist_ok=True)
        entries = make_release_patches(args.apk, args.old_releases, args.output_dir)
        Path(args.entries).write_text(json.dumps(entries, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
