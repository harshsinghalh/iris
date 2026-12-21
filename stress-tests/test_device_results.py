import json
import unittest
from device_results import measurements


def report(*records):
    lines = []
    for item in records:
        lines.extend(["INSTRUMENTATION_STATUS_CODE: 1",
                      "INSTRUMENTATION_STATUS: iris=" + json.dumps(item),
                      "INSTRUMENTATION_STATUS_CODE: 2", "INSTRUMENTATION_STATUS_CODE: 0"])
    return "\n".join(lines + [f"OK ({len(records)} tests)", "INSTRUMENTATION_CODE: -1"])


class DeviceGate(unittest.TestCase):
    def setUp(self):
        self.idle = dict(scenario="eviction", idleMs=300002, loadedKiB=410000, unloadedKiB=73000)
        self.soak = dict(scenario="rewrites", cycles=1000, driftKiB=80, descriptorGrowth=0)
        self.walk = dict(scenario="traversal", frames=130, jank=1, frozen=0, violations=0)

    def test_accepts_complete_measurements(self):
        data = measurements(report(self.idle, self.soak), report(self.walk))
        self.assertEqual(data["rewrites"]["cycles"], 1000)

    def test_rejects_missing_results_and_skips(self):
        good = report(self.idle, self.soak)
        for broken in ("", good + good, good.replace("CODE: 0", "CODE: -3"),
                       good.replace("iris=", "other="), good.replace("2 tests", "1 test")):
            self.assertRaises(ValueError, measurements, broken, report(self.walk))

    def test_strict_device_bounds(self):
        for item, key, value in [(self.idle, "idleMs", 2000), (self.idle, "unloadedKiB", 410000),
                                 (self.soak, "cycles", 999), (self.soak, "driftKiB", 10240),
                                 (self.soak, "descriptorGrowth", 1), (self.walk, "violations", 1),
                                 (self.walk, "frames", 0), (self.walk, "frozen", 1)]:
            with self.subTest(key=key):
                previous = item[key]
                item[key] = value
                self.assertRaises(ValueError, measurements, report(self.idle, self.soak),
                                  report(self.walk))
                item[key] = previous


if __name__ == "__main__":
    unittest.main()
