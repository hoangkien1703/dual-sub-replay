"""The mods that the website's mods guide offers are the example folders, packed."""

import io
import json
import sys
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

import build_example_mods  # noqa: E402


class ExampleModsTest(unittest.TestCase):
    def test_downloads_match_their_example_folders(self):
        for name in build_example_mods.OFFERED:
            with self.subTest(mod=name):
                packed = (build_example_mods.TARGET / f"{name}.dsrmod").read_bytes()
                self.assertEqual(
                    build_example_mods.pack(build_example_mods.SOURCE / name), packed,
                    "Run: python3 tools/build_example_mods.py",
                )

    def test_manifest_sits_at_the_top_and_every_file_type_is_allowed(self):
        allowed = {".json", ".html", ".css", ".js", ".svg", ".png", ".webp", ".txt", ".woff2"}
        for name in build_example_mods.OFFERED:
            with self.subTest(mod=name):
                packed = (build_example_mods.TARGET / f"{name}.dsrmod").read_bytes()
                with zipfile.ZipFile(io.BytesIO(packed)) as archive:
                    self.assertEqual(1, json.loads(archive.read("manifest.json"))["schemaVersion"])
                    self.assertLessEqual({Path(item).suffix for item in archive.namelist()}, allowed)

    def test_guide_offers_each_download(self):
        html = (build_example_mods.TARGET / "index.html").read_text(encoding="utf-8")
        for name in build_example_mods.OFFERED:
            self.assertIn(f'href="{name}.dsrmod" download', html)


if __name__ == "__main__":
    unittest.main()
