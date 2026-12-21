"""Require JUnit evidence from both app variants, each tested library and the UI suite."""
from pathlib import Path
import re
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


def verified_cases(directory):
    cases = list(results(directory))
    root = directory.parents[2] / "src/test"
    # Android libraries use JUnit 4, Jupiter or both. A missing engine must fail the gate.
    declared = set()
    for source in root.rglob("*.kt"):
        code = source.read_text()
        package = re.search(r"^package ([\w.]+)", code, re.M)
        methods = re.findall(r"@Test\s+(?:@[^\n]*\n\s+)*fun\s+(\w+)", code)
        if methods:
            owner = f"{package[1]}.{source.stem}"
            declared.update((owner, method) for method in methods)
    observed = {(owner, method.removesuffix("()")) for owner, method in cases}
    if declared - observed:
        raise SystemExit(f"Test methods missing from reports: {sorted(declared - observed)}")
    if len(observed) != len(cases):
        raise SystemExit(f"Duplicate test executions in {directory}")
    return cases


def main():
    roots = []
    for kind in ("core", "feature"):
        for module in sorted(Path(kind).glob("*/src/test")):
            if any(module.rglob("*.kt")) or any(module.rglob("*.java")):
                roots.append(module.parents[1] / "build/test-results/testDebugUnitTest")
    if not roots:
        raise SystemExit("No test source sets found")
    shared = [case for root in roots for case in verified_cases(root)]
    variants = [
        verified_cases(Path(f"app/build/test-results/test{flavor}DebugUnitTest"))
        for flavor in ("Foss", "Standard")
    ]
    if sorted(variants[0]) != sorted(variants[1]):
        raise SystemExit("App variants ran different tests")
    count = len(shared) + sum(map(len, variants))
    distinct = len(set(shared + variants[0] + variants[1]))
    print(f"Verified {count} test executions across {distinct} distinct tests. No skips.")


if __name__ == "__main__":
    main()
