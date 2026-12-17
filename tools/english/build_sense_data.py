"""Verify the bundled English sense data or rebuild the dictionary from a local ECDICT CSV.

Use ecdict.csv at skywind3000/ECDICT revision 39cfb9672c0906b63569e0453c2e6abfb9ab182a.
No network access or caption input is required. See the sense groups spec for the
boundary model format and training provenance.
"""

import argparse
import collections
import csv
import hashlib
import re
import struct
from pathlib import Path

DATA = Path(__file__).resolve().parents[2] / "app/src/main/learner-data"
CSV_HASH = "d1ecbdf9ee2b920afb6f430ca6b6bb9f559588cf0dff86e04bd255f9390843cc"
EXPECTED = {
    "sense-boundaries.bin": "e8a2034a05d41d32d930ebdca09da7cee06fe7ad53c4d279379766f798376ea9",
    "sense-lexicon.bin": "21d940418dd7d7b32e3347d7e034a1c051a492ecf0dc6dc9b4b480e0c8694132",
    "ECDICT-LICENSE.txt": "f8552dd246f61a4e064569eae6194a01c6b3d63b03bf27c6ca863593c549ed0f",
}
WORD = re.compile(r"[a-z][a-z-]{2,29}")


def lookup_hash(word):
    """Signed FNV-1a, sorted in the same order as Java long."""
    value = 0xCBF29CE484222325
    for byte in word.encode():
        value = ((value ^ byte) * 1099511628211) % (2**64)
    return value if value < 2**63 else value - 2**64


def meanings(translation):
    for line in translation.split(r"\n"):
        if line.startswith("["):
            continue
        clean = re.sub(r"\[.*?\]|\(.*?\)|（.*?）", "", line)
        for item in re.split(r"[,;，；、]", clean):
            gloss = re.sub(r"^[a-z. ]+", "", item.strip()).rstrip("的了")
            if re.fullmatch("[一-龥]{2,6}", gloss):
                yield gloss


def build_index(path):
    glosses = collections.defaultdict(set)
    aliases = collections.defaultdict(set)
    counts = collections.Counter()
    with path.open(encoding="utf-8-sig", newline="") as source:
        for entry in csv.DictReader(source):
            word = entry["word"]
            if not WORD.fullmatch(word):
                continue
            frequent = any(0 < int(entry[k] or 0) <= 40000 for k in ("frq", "bnc"))
            if not (entry["oxford"] == "1" or entry["tag"] or frequent):
                continue
            for kind, form in re.findall(r"(?:^|/)([ip3dsrt0]):([a-z-]+)", entry["exchange"]):
                if WORD.fullmatch(form):
                    if kind == "0":
                        aliases[word].add(form)
                    else:
                        aliases[form].add(word)
            glosses[word].update(meanings(entry["translation"]))
            counts.update(glosses[word])

    entries = []
    for word in sorted(set(glosses) | set(aliases)):
        choices = {g for w in [word, *aliases[word]] for g in glosses[w] if counts[g] <= 18}
        selected = sorted(choices, key=lambda g: (counts[g], g))[:15]
        if selected:
            entries.append((lookup_hash(word), " ".join([word, *selected]).encode()))
    entries.sort()
    if len(entries) != len({key for key, _ in entries}):
        raise ValueError("Dictionary hash collision")
    header = bytearray(struct.pack(">ii", 0x4C583031, len(entries)))
    payload = bytearray()
    for key, row in entries:
        header.extend(struct.pack(">qi", key, len(payload)))
        payload.extend(row)
    return header + payload


def verify(payload, digest, name):
    if hashlib.sha256(payload).hexdigest() != digest:
        raise SystemExit(f"Unexpected digest for {name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--csv", type=Path, help="Reconstruct and compare the dictionary")
    parser.add_argument("--write", action="store_true", help="Write the verified dictionary")
    args = parser.parse_args()
    if args.write and not args.csv:
        parser.error("--write needs --csv")
    if args.csv:
        verify(args.csv.read_bytes(), CSV_HASH, args.csv.name)
        rebuilt = build_index(args.csv)
        name = "sense-lexicon.bin"
        verify(rebuilt, EXPECTED[name], name)
        if args.write:
            (DATA / name).write_bytes(rebuilt)
        if rebuilt != (DATA / name).read_bytes():
            raise SystemExit("Stale dictionary")
    for name, digest in EXPECTED.items():
        payload = (DATA / name).read_bytes()
        verify(payload, digest, name)
        print(f"{name} {len(payload)} bytes verified")


if __name__ == "__main__":
    main()
