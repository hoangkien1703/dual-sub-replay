"""The app's name is Linami. Names that phones, links and Anki decks rely on keep the old name for good."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CODE = "app/src/main/java/com/kienhoang/dualsubreplay"
# Changing one of these loses people's words and settings, breaks updates or links, or splits an Anki deck in two.
NEVER_CHANGE = [
    ("app/build.gradle.kts", 'applicationId = "com.kienhoang.dualsubreplay"'),
    (f"{CODE}/data/AppUpdates.kt", 'UPDATE_REPOSITORY = "hoangkien1703/dual-sub-replay"'),
    (f"{CODE}/data/AnkiDroidNotes.kt", 'ANKI_DECK_NAME = "DualSub Replay"'),
    (f"{CODE}/data/AnkiDroidNotes.kt", 'ANKI_TAG = "DualSubReplay"'),
    (f"{CODE}/data/SettingsTransfer.kt", 'BACKUP_FORMAT = "DualSubReplayBackup"'),
    (f"{CODE}/data/PracticeTransfer.kt", 'put("format", "DualSubReplay")'),
    (f"{CODE}/ui/StudySettings.kt", 'getSharedPreferences("dual_sub_preferences"'),
    ("tools/automatic_release.py", "DualSub-Replay.apk"),
]
# These texts name the Anki deck, not the app.
ANKI_TEXTS = "strings_study.xml"


class AppNamesTest(unittest.TestCase):
    def test_names_that_must_never_change(self):
        for name, text in NEVER_CHANGE:
            with self.subTest(text=text):
                self.assertIn(text, (ROOT / name).read_text(encoding="utf-8"))

    def test_app_texts_say_linami(self):
        old = re.compile(r"Dual ?Sub Replay")
        for path in sorted((ROOT / "app/src/main/res").glob("values*/*.xml")):
            if path.name != ANKI_TEXTS:
                with self.subTest(file=str(path.relative_to(ROOT))):
                    self.assertIsNone(old.search(path.read_text(encoding="utf-8")))


if __name__ == "__main__":
    unittest.main()
