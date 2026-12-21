"""Collect fresh plain-text rule outputs from AndroidX BaselineProfileRule."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1]
dest = root / "android/app/src/main/baselineProfiles"
rules = re.compile(r"^[HSP]*L[^;]+;(?:->.*)?$")
tests = ("startup", "writing", "lists")


def collect(directory):
    generated = {}
    for kind, required in (("baseline", tests), ("startup", ("startup",))):
        combined = set()
        for scenario in required:
            paths = [p for p in directory.rglob(f"*{kind}-prof*.txt")
                     if f"ProfileGenerator_{scenario}" in p.name]
            if not paths:
                raise ValueError(f"No {kind} rules for {scenario}")
            entries = {s.strip() for p in paths for s in p.read_text().splitlines()
                       if s.strip() and not s.startswith("#")}
            if not all(rules.match(s) for s in entries):
                raise ValueError(f"Invalid {kind} rule syntax in {scenario}")
            if not any("Lapp/iris/" in line for line in entries):
                raise ValueError(f"No Iris code in {kind} rules for {scenario}")
            combined.update(entries)
        generated[kind] = sorted(combined)
    return generated


if __name__ == "__main__":
    for profile, lines in collect(Path(sys.argv[1])).items():
        dest.mkdir(parents=True, exist_ok=True)
        path = dest / f"{profile}-prof.txt"
        path.write_text("\n".join(lines) + "\n")
        print(profile, len(lines), "rules")
