"""TEMPORARY, perf-lab branch only: each CI emulator runs one benchmark class. Never merged."""
import sys
a = sys.argv
i = int(a[a.index("--index") + 1])
P = "com.kienhoang.dualsubreplay.benchmarktests."
names = ["AppBaselineProfile", "LabTrace", "LabShipped"]
if i >= len(names):
    sys.exit("lab: this emulator is not needed")
print("class=" + P + names[i])
