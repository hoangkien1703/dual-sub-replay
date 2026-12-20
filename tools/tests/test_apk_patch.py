import hashlib
import io
import json
from pathlib import Path
import random
import struct
import sys
import tempfile
import unittest
from unittest import mock
import zipfile
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import apk_patch
import automatic_release as release

# The app's unit test applies this patch (UpdatePatchesTest), so both sides read the same format.
FIXTURE = Path(__file__).resolve().parents[2] / "app/src/test/resources/update-patch"


def archive(entries):
    """A zip like an APK: fixed dates, some entries stored and some deflated."""
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as output:
        for name, data, kind in entries:
            info = zipfile.ZipInfo(name, date_time=(1981, 1, 1, 1, 1, 2))
            info.compress_type = kind
            output.writestr(info, data)
    return buffer.getvalue()


def fixture_archives():
    """Old and new 'APKs': the same library and data, a changed classes.dex and a new file."""
    noise = random.Random(7)
    library = bytes(noise.getrandbits(8) for _ in range(20_000))
    data = ("word\tmeaning\n" * 800).encode()
    old = archive([("AndroidManifest.xml", b"<manifest version='1'/>", zipfile.ZIP_DEFLATED),
                   ("classes.dex", b"dex one " * 600, zipfile.ZIP_DEFLATED),
                   ("lib/arm64-v8a/libtranslate_jni.so", library, zipfile.ZIP_DEFLATED),
                   ("assets/words.txt", data, zipfile.ZIP_STORED)])
    new = archive([("AndroidManifest.xml", b"<manifest version='2'/>", zipfile.ZIP_DEFLATED),
                   ("classes.dex", b"dex two " * 600, zipfile.ZIP_DEFLATED),
                   ("lib/arm64-v8a/libtranslate_jni.so", library, zipfile.ZIP_DEFLATED),
                   ("assets/words.txt", data, zipfile.ZIP_STORED),
                   ("assets/new.txt", b"new file", zipfile.ZIP_STORED)])
    return old, new


def fine_fixture_archives():
    """Old and new 'APKs' whose classes.dex and resources.arsc change in a few places only."""
    noise = random.Random(11)
    words = [bytes(noise.choice(b"abcdefghijklmnop") for _ in range(noise.randint(3, 9))) for _ in range(400)]
    dex = b" ".join(noise.choice(words) for _ in range(9_000))
    new_dex = dex[:5_000] + b"a new method" + dex[5_000:30_000] + dex[30_100:] + b" one more class"
    arsc = bytes(noise.getrandbits(8) for _ in range(12_000))
    new_arsc = arsc[:6_000] + b"new string" + arsc[6_010:]
    # Most of an APK is files that do not change, so a format 1 patch is worth making too.
    library = bytes(noise.getrandbits(8) for _ in range(80_000))
    old = archive([("AndroidManifest.xml", b"<manifest version='1'/>", zipfile.ZIP_DEFLATED),
                   ("classes.dex", dex, zipfile.ZIP_DEFLATED),
                   ("resources.arsc", arsc, zipfile.ZIP_STORED),
                   ("lib/arm64-v8a/libtranslate_jni.so", library, zipfile.ZIP_DEFLATED)])
    new = archive([("AndroidManifest.xml", b"<manifest version='2'/>", zipfile.ZIP_DEFLATED),
                   ("classes.dex", new_dex, zipfile.ZIP_DEFLATED),
                   ("resources.arsc", new_arsc, zipfile.ZIP_STORED),
                   ("lib/arm64-v8a/libtranslate_jni.so", library, zipfile.ZIP_DEFLATED)])
    return old, new


class ApkPatchTest(unittest.TestCase):
    def setUp(self):
        self.old, self.new = fixture_archives()

    def test_patch_rebuilds_the_new_apk_exactly(self):
        patch = apk_patch.make_patch(self.old, self.new)
        self.assertEqual(apk_patch.apply_patch(self.old, patch), self.new)

    def test_unchanged_entries_are_copied_not_downloaded(self):
        plan = apk_patch.copy_plan(self.old, self.new)
        copied = sum(length for _, _, length in plan)
        # The 20 kB library and the stored word list come from the installed APK.
        self.assertGreater(copied, 30_000)
        self.assertLess(len(apk_patch.make_patch(self.old, self.new)), len(self.new) // 4)

    def test_patch_refuses_another_old_apk(self):
        patch = apk_patch.make_patch(self.old, self.new)
        with self.assertRaisesRegex(ValueError, "another APK"):
            apk_patch.apply_patch(self.old + b"x", patch)

    def test_damaged_patch_is_refused(self):
        patch = bytearray(apk_patch.make_patch(self.old, self.new))
        patch[0] ^= 1
        with self.assertRaisesRegex(ValueError, "Not an update patch"):
            apk_patch.apply_patch(self.old, bytes(patch))
        # New SHA-256 in the header no longer matches what the operations make.
        patch = bytearray(apk_patch.make_patch(self.old, self.new))
        patch[60] ^= 1
        with self.assertRaisesRegex(ValueError, "not the one"):
            apk_patch.apply_patch(self.old, bytes(patch))

    def test_unrelated_files_still_patch(self):
        old, new = b"not a zip at all", b"neither is this"
        self.assertEqual(apk_patch.apply_patch(old, apk_patch.make_patch(old, new)), new)

    def test_release_patches_name_each_earlier_release(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "new.apk").write_bytes(self.new)
            for version, code, apk in (("1.8.23", 115, self.old), ("1.8.24", 116, self.old)):
                (root / "old" / version).mkdir(parents=True)
                (root / "old" / version / "DualSub-Replay.apk").write_bytes(apk)
                (root / "old" / version / "update-info.json").write_text(json.dumps(
                    {"version": version, "version_code": code, "sha256": hashlib.sha256(apk).hexdigest()}))
            # An APK that does not match its own update-info.json gets no patch.
            (root / "old" / "1.8.22").mkdir()
            (root / "old" / "1.8.22" / "DualSub-Replay.apk").write_bytes(b"other")
            (root / "old" / "1.8.22" / "update-info.json").write_text(json.dumps(
                {"version": "1.8.22", "version_code": 114, "sha256": "0" * 64}))
            (root / "out").mkdir()
            entries = apk_patch.make_release_patches(root / "new.apk", root / "old", root / "out")
            self.assertEqual([entry["from_version_code"] for entry in entries], [116, 115])
            first = entries[0]
            self.assertEqual(first["name"], "update-from-v1.8.24.patch")
            self.assertEqual(first["from_sha256"], hashlib.sha256(self.old).hexdigest())
            patch = (root / "out" / first["name"]).read_bytes()
            self.assertEqual(first["sha256"], hashlib.sha256(patch).hexdigest())
            self.assertEqual(first["size"], len(patch))
            info = release.update_info("1.8.25", 117, 0, root / "new.apk", entries)
            self.assertEqual(info["patches"], entries)
            self.assertNotIn("patches", release.update_info("1.8.25", 117, 0, root / "new.apk", []))

    def test_app_fixture_matches_this_tool(self):
        # The fixture was made by this tool (python3 tools/tests/test_apk_patch.py --write-fixture);
        # zlib versions may compress differently, so check that it applies rather than byte equality.
        old = (FIXTURE / "old.zip").read_bytes()
        patch = (FIXTURE / "new-from-old.patch").read_bytes()
        self.assertEqual(apk_patch.apply_patch(old, patch), (FIXTURE / "new.zip").read_bytes())
        self.assertGreater(sum(length for _, _, length in apk_patch.copy_plan(old, (FIXTURE / "new.zip").read_bytes())), 30_000)


def deflate_sample():
    """400 kB of made-up words and noise; FineUpdatePatchesTest and ApkDeflateDeviceTest make the same bytes."""
    seed = 20261220

    def next_number():
        nonlocal seed
        seed = (seed * 1103515245 + 12345) & 0x7FFFFFFF
        return seed

    words = [bytes(97 + next_number() % 26 for _ in range(2 + next_number() % 10)) for _ in range(500)]
    out = bytearray()
    while len(out) < 400_000:
        roll = next_number()
        if roll % 7 == 0:
            out.extend(next_number() & 0xFF for _ in range(1 + roll % 50))
        else:
            out.extend(words[(roll >> 3) % 500] + b" ")
    return bytes(out[:400_000])


class DeflateTest(unittest.TestCase):
    def test_this_zlib_deflates_like_the_app_expects(self):
        # The app's tests check the same numbers with Android's and the JVM's zlib.
        raw = deflate_sample()
        self.assertEqual(hashlib.sha256(raw).hexdigest(), "7842984308ca1b558bf7fa88a03cb8f81daf3d2efa4d148986b189a2a4e1e2f7")
        deflated = apk_patch.deflate(raw)
        self.assertEqual(len(deflated), 91_474)
        self.assertEqual(hashlib.sha256(deflated).hexdigest(), "788f324fdd76b043c4efcf6253011f9fb8af49ad36a6ebe69f1d7f610ca2b2a5")


@unittest.skipUnless(apk_patch.fine_patches_available(), "bsdiff4 is not installed (tools/requirements-patches.txt)")
class FinePatchTest(unittest.TestCase):
    def setUp(self):
        self.old, self.new = fine_fixture_archives()

    def test_fine_patch_rebuilds_the_new_apk_exactly(self):
        patch = apk_patch.make_patch(self.old, self.new, fine=True)
        self.assertEqual(patch[8], 2)
        self.assertEqual(apk_patch.apply_patch(self.old, patch), self.new)

    def test_fine_patch_is_much_smaller_than_sending_changed_files_whole(self):
        whole = apk_patch.make_patch(self.old, self.new)
        fine = apk_patch.make_patch(self.old, self.new, fine=True)
        self.assertLess(len(fine) * 3, len(whole))

    def test_both_changed_files_are_patched_inside(self):
        plan = apk_patch.fine_plan(self.old, self.new, apk_patch.copy_plan(self.old, self.new))
        names = {name for name, (start, *_rest) in apk_patch._entry_ranges(self.new).items() if start in plan}
        self.assertEqual(names, {"classes.dex", "resources.arsc"})

    def test_a_file_this_zlib_cannot_compress_again_is_sent_whole(self):
        # Level 9 bytes differ from what the phone makes with level 6, so that file is not patched inside.
        old, new = (self.old, archive([("classes.dex", b"x" * 100 + bytes(range(256)) * 40, zipfile.ZIP_DEFLATED)]))
        with zipfile.ZipFile(io.BytesIO(new)) as original:
            raw = original.read("classes.dex")
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, "w") as output:
            info = zipfile.ZipInfo("classes.dex", date_time=(1981, 1, 1, 1, 1, 2))
            output.writestr(info, raw, compress_type=zipfile.ZIP_DEFLATED, compresslevel=1)
        new = buffer.getvalue()
        self.assertEqual(apk_patch.fine_plan(old, new, apk_patch.copy_plan(old, new)), {})
        self.assertEqual(apk_patch.apply_patch(old, apk_patch.make_patch(old, new, fine=True)), new)

    def test_format_1_tools_refuse_the_new_operation(self):
        patch = bytearray(apk_patch.make_patch(self.old, self.new, fine=True))
        patch[8] = 1
        with self.assertRaisesRegex(ValueError, "Unknown patch operation"):
            apk_patch.apply_patch(self.old, bytes(patch))

    def test_damaged_fine_patch_is_refused(self):
        patch = apk_patch.make_patch(self.old, self.new, fine=True)
        ops = bytearray(zlib.decompress(patch[89:]))
        at = ops.index(bytes([apk_patch.ENTRY]) + struct.pack(">Q", apk_patch._entry_ranges(self.old)["classes.dex"][0]))
        ops[at + 18] = 3  # An old compression method the format does not know.
        with self.assertRaisesRegex(ValueError, "Damaged"):
            apk_patch.apply_patch(self.old, patch[:89] + zlib.compress(bytes(ops)))

    def test_release_offers_both_formats_from_each_release(self):
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(apk_patch, "MIN_FINE_SAVING", 0):
            root = Path(folder)
            (root / "new.apk").write_bytes(self.new)
            (root / "old" / "1.8.24").mkdir(parents=True)
            (root / "old" / "1.8.24" / "DualSub-Replay.apk").write_bytes(self.old)
            (root / "old" / "1.8.24" / "update-info.json").write_text(json.dumps(
                {"version": "1.8.24", "version_code": 116, "sha256": hashlib.sha256(self.old).hexdigest()}))
            (root / "out").mkdir()
            entries = apk_patch.make_release_patches(root / "new.apk", root / "old", root / "out")
            self.assertEqual([entry["name"] for entry in entries],
                             ["update-from-v1.8.24-v2.patch", "update-from-v1.8.24.patch"])
            self.assertEqual(entries[0]["format"], 2)
            self.assertNotIn("format", entries[1])
            self.assertLess(entries[0]["size"], entries[1]["size"])
            fine = (root / "out" / entries[0]["name"]).read_bytes()
            self.assertEqual(apk_patch.apply_patch(self.old, fine), self.new)

    def test_app_fine_fixture_matches_this_tool(self):
        old = (FIXTURE / "fine-old.zip").read_bytes()
        patch = (FIXTURE / "fine-new-from-old.patch").read_bytes()
        self.assertEqual(patch[8], 2)
        self.assertEqual(apk_patch.apply_patch(old, patch), (FIXTURE / "fine-new.zip").read_bytes())


if __name__ == "__main__":
    if "--write-fixture" in sys.argv:
        old, new = fixture_archives()
        FIXTURE.mkdir(parents=True, exist_ok=True)
        (FIXTURE / "old.zip").write_bytes(old)
        (FIXTURE / "new.zip").write_bytes(new)
        (FIXTURE / "new-from-old.patch").write_bytes(apk_patch.make_patch(old, new))
        old, new = fine_fixture_archives()
        (FIXTURE / "fine-old.zip").write_bytes(old)
        (FIXTURE / "fine-new.zip").write_bytes(new)
        (FIXTURE / "fine-new-from-old.patch").write_bytes(apk_patch.make_patch(old, new, fine=True))
    else:
        unittest.main()
