#!/usr/bin/env python3
"""Packs the example mods that the website's mods guide offers as downloads.

The files in site/mods/*.dsrmod are plain zips of docs/examples/mods/<name>/. Run without arguments after changing one
of those folders; `--check` only says whether the packed files are up to date (tools/tests/test_example_mods.py).
"""

import io
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs" / "examples" / "mods"
TARGET = ROOT / "site" / "mods"
# The page-script examples are tests for example.com, so the guide does not offer them.
OFFERED = ("ocean-high-contrast", "line-flash-quiz")


def pack(folder):
    """The folder as zip bytes: stored, sorted and with one fixed date, so the same files always give the same bytes."""
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_STORED) as archive:
        for path in sorted(p for p in folder.rglob("*") if p.is_file()):
            info = zipfile.ZipInfo(path.relative_to(folder).as_posix(), (2026, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.external_attr = 0o644 << 16
            archive.writestr(info, path.read_bytes())
    return buffer.getvalue()


def main(argv):
    stale = []
    for name in OFFERED:
        target = TARGET / f"{name}.dsrmod"
        packed = pack(SOURCE / name)
        if not target.is_file() or target.read_bytes() != packed:
            stale.append(target)
            if "--check" not in argv:
                target.write_bytes(packed)
    for target in stale:
        print(("Out of date: " if "--check" in argv else "Packed ") + str(target.relative_to(ROOT)))
    return 1 if stale and "--check" in argv else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
