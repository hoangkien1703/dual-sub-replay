from pathlib import Path
import json
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import device_test_shards as shards

TEST_CLASS = """package com.example.{package}

import org.junit.Test

{modifier}class {name} {{
{tests}
    private class Helper {{
        @Test fun notTopLevel() = Unit
    }}
}}
"""


class DeviceTestShardTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.sources = Path(self.folder.name, "androidTest")
        self.times = Path(self.folder.name, "times.json")

    def add(self, name, tests, package="ui", modifier=""):
        path = self.sources / "java" / package / f"{name}.kt"
        path.parent.mkdir(parents=True, exist_ok=True)
        body = "\n".join(f"    @Test\n    fun test{index}() = Unit" for index in range(tests))
        path.write_text(TEST_CLASS.format(package=package, modifier=modifier, name=name, tests=body), encoding="utf-8")

    def plans(self, count):
        return [shards.plan(count, index, self.sources, self.times) for index in range(count)]

    def test_scan_finds_top_level_test_classes_only(self):
        self.add("PageTest", 2)
        self.add("RepositoryTest", 1, package="data")
        self.add("BaseTest", 1, modifier="abstract ")
        (self.sources / "java" / "ui" / "Helpers.kt").write_text("package com.example.ui\nfun help() = Unit\n")
        self.assertEqual(shards.test_classes(self.sources),
                         {"com.example.ui.PageTest": 3, "com.example.data.RepositoryTest": 2})

    def test_every_class_runs_in_exactly_one_shard(self):
        for index in range(7):
            self.add(f"Class{index}Test", index + 1)
        classes = set(shards.test_classes(self.sources))
        for count in (2, 3, 4):
            with self.subTest(shards=count):
                plans = self.plans(count)
                given = [set(plan.removeprefix("class=").split(",")) for plan in plans[:-1]]
                self.assertTrue(all(plan.startswith("class=") for plan in plans[:-1]))
                self.assertTrue(plans[-1].startswith("notClass="))
                excluded = set(plans[-1].removeprefix("notClass=").split(","))
                self.assertEqual(excluded, set().union(*given))
                self.assertEqual(sum(len(item) for item in given), len(excluded))  # no class in two shards
                self.assertTrue(excluded < classes)  # the last shard keeps some classes of its own

    def test_measured_times_balance_the_shards(self):
        for name in ("SlowTest", "MediumTest", "QuickTest", "TinyTest"):
            self.add(name, 1)
        self.times.write_text(json.dumps({"com.example.ui.SlowTest": 200, "com.example.ui.MediumTest": 120,
                                          "com.example.ui.QuickTest": 70, "com.example.ui.TinyTest": 10}))
        first, last = self.plans(2)
        self.assertEqual(first, "class=com.example.ui.SlowTest")
        self.assertEqual(last, "notClass=com.example.ui.SlowTest")

    def test_one_shard_runs_everything_and_bad_input_fails(self):
        self.add("OnlyTest", 1)
        self.assertEqual(shards.plan(1, 0, self.sources, self.times), "")
        with self.assertRaises(ValueError):
            shards.plan(2, 0, self.sources, self.times)  # more shards than classes
        with self.assertRaises(ValueError):
            shards.plan(3, 3, self.sources, self.times)

    def test_the_real_suite_splits_into_three_even_shards(self):
        classes = shards.test_classes()
        self.assertGreater(len(classes), 30)
        times = json.loads(shards.TIMES.read_text(encoding="utf-8"))
        _, loads = shards.assign(classes, times, 3)
        self.assertLess(max(loads) - min(loads), 0.1 * sum(loads))

    def test_times_are_read_from_junit_results(self):
        result = Path(self.folder.name, "results", "TEST-pixel2Api36.xml")
        result.parent.mkdir()
        result.write_text("""<testsuite>
          <testcase classname="com.example.ui.PageTest" name="a" time="1.6" />
          <testcase classname="com.example.ui.PageTest" name="b" time="2.0" />
          <testcase classname="android-test" name="testRunFailed" time="0" />
        </testsuite>""", encoding="utf-8")
        self.assertEqual(shards.measured_times([result.parent]), {"com.example.ui.PageTest": 4})


if __name__ == "__main__":
    unittest.main()
