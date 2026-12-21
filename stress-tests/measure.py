"""Validate AndroidX Benchmark JSON without discarding slow iterations."""
import json
import math
from pathlib import Path
import sys

ITERATIONS = 10
STARTUP_MS = 350.0
P95_MS = 6.5
P99_MS = 8.33
FROZEN_MS = 700.0
SCENARIOS = ("coldStart", "streamingRewrite", "wordsFling", "appsFling")


def require(value, message):
    if not value:
        raise ValueError(message)


def number(value):
    require(type(value) in (float, int) and math.isfinite(value) and value >= 0,
            f"Invalid timing {value!r}")
    return value


def percentile(values, p):
    return sorted(values)[math.ceil(len(values) * p / 100) - 1]


def check(records):
    results = {}
    for row in records:
        name = row["name"]
        require(name in SCENARIOS and name not in results, f"Unexpected or repeated scenario {name}")
        if name == "coldStart":
            times = {}
            for stage in ("Initial", "Full"):
                metric = f"timeTo{stage}DisplayMs"
                samples = [number(x) for x in row["metrics"].get(metric, {}).get("runs", [])]
                require(len(samples) == ITERATIONS, f"Incomplete {metric} data")
                require(0 < min(samples) and max(samples) < STARTUP_MS,
                        f"{metric} reached {max(samples)} ms")
                times[stage] = samples
            require(all(visible <= ready for visible, ready in zip(times["Initial"], times["Full"])),
                    "Full display reported before initial display")
            results[name] = {"worstTTIDms": max(times["Initial"]), "worstTTFDms": max(times["Full"]),
                             "samples": ITERATIONS}
        else:
            runs = row["sampledMetrics"]["frameDurationCpuMs"]["runs"]
            require(len(runs) == ITERATIONS and all(runs), f"{name} missing iterations")
            values = [number(x) for run in runs for x in run]
            require(len(values) >= 100 and max(values) > 0, f"{name} insufficient frame data")
            p95 = percentile(values, 95)
            p99 = percentile(values, 99)
            require(max(values) < FROZEN_MS, f"{name} frozen frame")
            require(p95 < P95_MS and p99 < P99_MS, f"{name} failed with P95 {p95} and P99 {p99} ms")
            results[name] = {"frames": len(values), "p95ms": p95, "p99ms": p99, "maxMs": max(values)}
    require(set(results) == set(SCENARIOS), "Incomplete performance test set")
    return results


if __name__ == "__main__":
    files = list(Path(sys.argv[1]).rglob("*benchmarkData.json"))
    require(len(files) == 1, "One fresh AndroidX benchmark report is required")
    report = json.loads(files[0].read_text())
    print(json.dumps(check(report["benchmarks"]), indent=2))
