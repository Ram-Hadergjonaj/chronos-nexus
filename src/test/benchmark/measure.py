"""Run each replicate in a fresh JVM and preserve outputs even for timeouts."""
import ctypes
from ctypes import wintypes
import hashlib
import json
from pathlib import Path
import os
import platform
import subprocess
import sys
import time

class MemoryCounters(ctypes.Structure):
    _fields_ = [("cb", wintypes.DWORD), ("faults", wintypes.DWORD)] + [
        (name, ctypes.c_size_t) for name in ("peak", "working", "peakPaged", "paged", "peakNonPaged",
                                             "nonPaged", "pageFile", "peakPageFile")]


def peak_working_set(process):
    counters = MemoryCounters()
    counters.cb = ctypes.sizeof(counters)
    ok = ctypes.windll.psapi.GetProcessMemoryInfo(wintypes.HANDLE(process._handle),
                                                  ctypes.byref(counters), counters.cb)
    return counters.peak if ok else 0


datasets, results = map(Path, sys.argv[1:3])
mode = sys.argv[3].upper() if len(sys.argv) > 3 else "LOCAL"
if mode not in ("LOCAL", "FULL"):
    raise ValueError("Expected LOCAL or FULL")
results.mkdir(parents=True, exist_ok=False)
sizes = ("small", "medium", "large", "extreme")
sha = {s: hashlib.file_digest((datasets / (s + ".scenario")).open("rb"), "sha256").hexdigest()
       for s in sizes}
options = ["-Xms64m", "-Xmx2g", "-XX:+UseG1GC", "-XX:ActiveProcessorCount=4"]
metadata = dict(sha256=sha, seed=17, mode=mode, cpu=platform.processor(), os=platform.platform(),
                commit=subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
                java=subprocess.run(["java", "-version"], capture_output=True, text=True).stderr,
                python=sys.version, options=options, timeout_seconds=120, warmup_small_runs=3)
(results / "environment.json").write_text(json.dumps(metadata, indent=2))
for size in sizes:
    for trial in range(1, 4):
        name = f"{size}-{trial}"
        cmd = ["java", *options, "-cp", os.pathsep.join(["target/classes", "target/test-classes"]),
               "io.chronosnexus.scenario.BaselineBenchmark", str(datasets / "small.scenario"),
               str(datasets / (size + ".scenario")), mode]
        with (results / (name + ".csv")).open("x") as out, (results / (name + ".err")).open("x") as err:
            started = time.monotonic()
            peak = 0
            with subprocess.Popen(cmd, stdout=out, stderr=err) as process:
                while process.poll() is None and time.monotonic() - started < 120:
                    if os.name == "nt":
                        peak = max(peak, peak_working_set(process))
                    time.sleep(0.02)
                status = process.poll()
                if status is None:
                    process.kill()
                    process.wait()
                    status = "timeout"
        (results / (name + ".json")).write_text(json.dumps(dict(status=status, peak_working_set_bytes=peak,
                                                                wall_seconds=time.monotonic()-started)))
        print(name, status, flush=True)
