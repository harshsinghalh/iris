"""Read AndroidJUnitRunner raw status bundles. Refuse partial, skipped or repeated runs."""
import json
from pathlib import Path
import re
import sys


def check(ok, message):
    if not ok:
        raise ValueError(message)


def parse(log, expected):
    lines = log.splitlines()
    check(lines.count("INSTRUMENTATION_CODE: -1") == 1, "Missing final Android result")
    codes = [int(s.split(": ", 1)[1]) for s in lines if s.startswith("INSTRUMENTATION_STATUS_CODE: ")]
    check(codes.count(0) == expected and codes.count(1) == expected and min(codes) >= 0,
          "Instrumentation failed, skipped tests or produced incomplete results")
    check(not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|Error in", log),
          "Instrumentation reported an error")
    check(len(re.findall(rf"^OK \({expected} tests?\)\s*$", log, re.MULTILINE)) == 1,
          "AndroidJUnitRunner count does not match")
    return [json.loads(s.split("iris=", 1)[1]) for s in lines
            if s.startswith("INSTRUMENTATION_STATUS: iris=")]


def measurements(inference, navigation):
    reports = {}
    for row in [*parse(inference, 2), *parse(navigation, 1)]:
        scenario = row.pop("scenario")
        check(scenario not in reports, f"Repeated measurement {scenario}")
        check(all(type(value) is int for value in row.values()), "Invalid measurement")
        reports[scenario] = row
    check(set(reports) == {"eviction", "rewrites", "traversal"}, "Missing device evidence")
    idle = reports["eviction"]
    check(299000 <= idle["idleMs"] < 330000 and idle["loadedKiB"] > idle["unloadedKiB"] > 0,
          "Idle deadline or RSS drop missing")
    soak = reports["rewrites"]
    check(soak["cycles"] == 1000 and soak["driftKiB"] < 10240 and soak["descriptorGrowth"] <= 0,
          "Incomplete soak, memory growth or descriptor leak")
    walk = reports["traversal"]
    check(walk["frames"] > 0 and 0 <= walk["jank"] <= walk["frames"] and
          walk["frozen"] == 0 and walk["violations"] == 0, "Traversal failed")
    return reports


if __name__ == "__main__":
    directory = Path(sys.argv[1])
    print(json.dumps(measurements((directory / "inference.log").read_text(),
                                  (directory / "traversal.log").read_text()), indent=2))
