#!/usr/bin/env python3
"""
Splits the managed-device test classes between parallel CI emulators (owner OK 2026-12-08,
docs/specs/2026-12-08-faster-pr-checks.md).

One emulator ran every device test one after another, about 24 minutes. CI now runs the same tests
on a few emulators at once. Each class goes to the emulator with the least work so far, heaviest
class first, using the class's seconds from tools/device_test_times.json (a class not listed there
counts 5 seconds a test). Hash sharding was tried on paper first: one emulator got 45% of the time.

No test can be left out: every shard but the last runs the classes it was given, and the last
shard runs every class the others did not take (`notClass`), so a class this scan misses still runs.

  plan  --shards N --index I    prints `class=a,b` or `notClass=a,b` for
                                -Pandroid.testInstrumentationRunnerArguments.<key>=<value>
  times RESULT_DIR...           prints fresh class timings (JSON) from JUnit XML results, to
                                refresh tools/device_test_times.json when shards drift apart
"""

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCES = ROOT / "app/src/androidTest"
TIMES = ROOT / "tools/device_test_times.json"
SECONDS_PER_UNKNOWN_TEST = 5.0
PACKAGE = re.compile(r"^package\s+([A-Za-z_][\w.]*)", re.MULTILINE)
# Top-level classes only (nested helpers are indented); abstract classes hold no runnable tests.
CLASS = re.compile(r"^(?:(?:public|internal|open|abstract)\s+)*class\s+([A-Za-z_]\w*)", re.MULTILINE)
TEST = re.compile(r"^\s*@Test\b", re.MULTILINE)


def test_classes(sources=SOURCES):
    """{fully qualified class: number of @Test methods} for every source file with tests."""
    found = {}
    for path in sorted(Path(sources).rglob("*.kt")) + sorted(Path(sources).rglob("*.java")):
        text = path.read_text(encoding="utf-8")
        tests = len(TEST.findall(text))
        package = PACKAGE.search(text)
        names = [m for m in CLASS.finditer(text) if "abstract" not in m.group(0).split()]
        if not tests or not package or len(names) != 1:
            # Not sure which class owns the tests: leave it to the last shard's notClass.
            continue
        found[f"{package.group(1)}.{names[0].group(1)}"] = tests
    return found


def assign(classes, times, shards):
    """Longest job first onto the least loaded shard; the same inputs always give the same plan."""
    weight = {name: float(times.get(name, count * SECONDS_PER_UNKNOWN_TEST)) for name, count in classes.items()}
    loads = [0.0] * shards
    bins = [[] for _ in range(shards)]
    for name in sorted(weight, key=lambda item: (-weight[item], item)):
        target = min(range(shards), key=lambda index: (loads[index], index))
        loads[target] += weight[name]
        bins[target].append(name)
    return bins, loads


def plan(shards, index, sources=SOURCES, times_file=TIMES):
    if shards < 1 or not 0 <= index < shards:
        raise ValueError(f"Shard {index} of {shards} does not exist")
    if shards == 1:
        return ""
    classes = test_classes(sources)
    if len(classes) < shards:
        raise ValueError(f"Only {len(classes)} test classes for {shards} shards")
    times = json.loads(Path(times_file).read_text(encoding="utf-8")) if Path(times_file).exists() else {}
    bins, _ = assign(classes, times, shards)
    if index < shards - 1:
        return "class=" + ",".join(sorted(bins[index]))
    taken = sorted(name for shard in bins[:-1] for name in shard)
    return "notClass=" + ",".join(taken)


def measured_times(result_dirs):
    seconds = {}
    for result_dir in result_dirs:
        for xml_file in sorted(Path(result_dir).rglob("*.xml")):
            try:
                root = ET.parse(xml_file).getroot()
            except ET.ParseError:
                continue
            for case in root.iter("testcase"):
                name = case.get("classname", "")
                if name.startswith("com.") or name.startswith("org."):
                    seconds[name] = seconds.get(name, 0.0) + float(case.get("time") or 0)
    return {name: round(value) for name, value in sorted(seconds.items())}


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    plan_parser = commands.add_parser("plan")
    plan_parser.add_argument("--shards", type=int, required=True)
    plan_parser.add_argument("--index", type=int, required=True, help="0-based")
    times_parser = commands.add_parser("times")
    times_parser.add_argument("result_dirs", nargs="+")
    args = parser.parse_args(argv)
    if args.command == "plan":
        print(plan(args.shards, args.index))
    else:
        print(json.dumps(measured_times(args.result_dirs), indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
