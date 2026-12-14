"""Checks tools/lunar_new_year.py against known Lunar New Year days and the app's committed table."""

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

import lunar_new_year  # noqa: E402


class LunarNewYearTest(unittest.TestCase):
    def test_known_days(self):
        # Published calendars: Tết 2024 Feb 10, 2025 Jan 29, 2026 Feb 17, 2027 Feb 6.
        self.assertEqual((2024, 2, 10), lunar_new_year.lunar_new_year(2024, 7))
        self.assertEqual((2025, 1, 29), lunar_new_year.lunar_new_year(2025, 7))
        self.assertEqual((2026, 2, 17), lunar_new_year.lunar_new_year(2026, 7))
        self.assertEqual((2027, 2, 6), lunar_new_year.lunar_new_year(2027, 7))
        self.assertEqual((2027, 2, 6), lunar_new_year.lunar_new_year(2027, 8))

    def test_time_zone_moves_the_day(self):
        # The 2027 new moon is a few minutes before midnight in China and after it in Korea.
        self.assertEqual((2027, 2, 7), lunar_new_year.lunar_new_year(2027, 9))
        # In 2030 it falls between midnight in Vietnam and in China.
        self.assertEqual((2030, 2, 2), lunar_new_year.lunar_new_year(2030, 7))
        self.assertEqual((2030, 2, 3), lunar_new_year.lunar_new_year(2030, 8))

    def test_committed_kotlin_table_is_current(self):
        self.assertEqual(0, lunar_new_year.main(["lunar_new_year.py", "check"]))


if __name__ == "__main__":
    unittest.main()
