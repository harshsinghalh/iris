"""Require JUnit evidence from both app variants, each tested library and the UI suite."""
from pathlib import Path
from xml.etree import ElementTree as ET


def results(directory: Path):
    files = sorted(directory.glob("TEST-*.xml"))
    if not files:
        raise SystemExit(f"No JUnit reports in {directory}")
    for path in files:
        suite = ET.parse(path).getroot()
        cases = suite.findall("testcase")
        assert cases and len(cases) == int(suite.get("tests")), path
        for key in ("skipped", "errors", "failures"):
            if int(suite.get(key, 0)):
                raise SystemExit(f"{suite.get('name')} reported {key}")
        for case in cases:
            if any(case.find(tag) is not None for tag in ("skipped", "error", "failure")):
                raise SystemExit(f"Test did not pass in {path}")
            yield (suite.get("name"), case.get("name"))


def main():
    roots = []
    for kind in ("core", "feature"):
        for module in sorted(Path(kind).glob("*/src/test")):
            if any(module.rglob("*.kt")) or any(module.rglob("*.java")):
                roots.append(module.parents[1] / "build/test-results/testDebugUnitTest")
    if not roots:
        raise SystemExit("No test source sets found")
    shared = [case for root in roots for case in results(root)]
    variants = [
        list(results(Path(f"app/build/test-results/test{flavor}DebugUnitTest")))
        for flavor in ("Foss", "Standard")
    ]
    if sorted(variants[0]) != sorted(variants[1]):
        raise SystemExit("App variants ran different tests")
    count = len(shared) + sum(map(len, variants))
    distinct = len(set(shared + variants[0] + variants[1]))
    print(f"Verified {count} test executions across {distinct} distinct tests. No skips.")


if __name__ == "__main__":
    main()
