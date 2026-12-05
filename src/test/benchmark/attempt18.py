"""Run from the experimental checkout on Windows after mvn clean test."""
import csv
import ctypes
from ctypes import wintypes
from datetime import datetime, timezone
import hashlib
import itertools
import json
import os
from pathlib import Path
import platform
import statistics
import subprocess
import sys
import time
import winreg


class MemoryCounters(ctypes.Structure):
    _fields_ = [("size", wintypes.DWORD), ("faults", wintypes.DWORD)] + [
        (name, ctypes.c_size_t) for name in
        ("peak", "working", "peakPaged", "paged", "peakNonPaged", "nonPaged", "pageFile", "peakPageFile")]


def peak_bytes(process):
    counters = MemoryCounters()
    counters.size = ctypes.sizeof(counters)
    if not ctypes.windll.psapi.GetProcessMemoryInfo(wintypes.HANDLE(process._handle),
                                                     ctypes.byref(counters), counters.size):
        return 0
    return counters.peak


def save_json(path, obj):
    path.write_text(json.dumps(obj, indent=2), encoding="utf-8")


def save_csv(path, rows):
    with path.open("x", newline="", encoding="utf-8") as out:
        writer = csv.DictWriter(out, fieldnames=rows[0])
        writer.writeheader()
        writer.writerows(rows)


base = Path("benchmarks/results/optimization-18")
run = base / ("measure-" + datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S-%f"))
run.mkdir(parents=True, exist_ok=False)
fixtures = Path("src/test/resources/attempt18")
cases = ("witness", "single", "stock", "route")
modes = ("GREEDY", "EXHAUSTIVE", "BOUND")
options = ["-Xms64m", "-Xmx512m", "-XX:+UseG1GC", "-XX:ActiveProcessorCount=4"]
with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"HARDWARE\DESCRIPTION\System\CentralProcessor\0") as cpu:
    cpu_name = winreg.QueryValueEx(cpu, "ProcessorNameString")[0].strip()
save_json(run / "environment.json", dict(cpu=cpu_name, os=platform.platform(), python=sys.version,
          java=subprocess.check_output(["java", "--version"], text=True), options=options,
          commit=subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
          sha256={c: hashlib.sha256((fixtures / (c + ".scenario")).read_bytes()).hexdigest() for c in cases},
          solver_threads=1, warmups=3, rounds=6, timeout_seconds=60))
observations = []
for index, order in enumerate(itertools.permutations(modes), 1):
    for case in cases:
        for mode in order:
            folder = run / f"{index}-{case}-{mode}"
            folder.mkdir()
            cmd = ["java", *options, "-cp", os.pathsep.join(["target/classes", "target/test-classes"]),
                   "io.chronosnexus.scenario.SchedulingExperiment", str(fixtures / (case + ".scenario")), mode]
            save_json(folder / "command.json", cmd)
            with (folder / "stdout.txt").open("w") as out, (folder / "stderr.txt").open("w") as err:
                start = time.monotonic()
                peak = 0
                with subprocess.Popen(cmd, stdout=out, stderr=err) as proc:
                    while proc.poll() is None:
                        peak = max(peak, peak_bytes(proc))
                        if time.monotonic() - start > 60:
                            proc.kill()
                            proc.wait()
                            raise TimeoutError(folder)
                        time.sleep(0.005)
                    peak = max(peak, peak_bytes(proc))
                    if proc.returncode or not peak:
                        raise RuntimeError(folder)
            row = dict(case=case, mode=mode, trial=index, peakMiB=peak / 1048576)
            row.update(line.split("=", 1) for line in (folder / "stdout.txt").read_text().splitlines())
            save_json(folder / "measurement.json", row)
            observations.append(row)
save_csv(run / "raw.csv", observations)
summary = []
for case in cases:
    for mode in modes:
        rows = [r for r in observations if r["case"] == case and r["mode"] == mode]
        stable = {k: v for k, v in rows[0].items() if k not in ("trial", "peakMiB", "solverNanos", "totalNanos")}
        assert all(all(r[k] == v for k, v in stable.items()) for r in rows)
        for key, label, scale in [("solverNanos", "solverMs", 1e6), ("totalNanos", "totalMs", 1e6),
                                  ("peakMiB", "peakMiB", 1)]:
            values = [float(r[key]) / scale for r in rows]
            for suffix, metric in [("Median", statistics.median), ("Min", min), ("Max", max)]:
                stable[label + suffix] = metric(values)
        summary.append(stable)
    full, bound = summary[-2:]
    assert full["proven"] == bound["proven"] == "true" and full["completed"] == bound["completed"]
save_csv(run / "summary.csv", summary)
print(run)
